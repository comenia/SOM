package io.github.comenia.som.sync

import io.github.comenia.som.data.ItemKind
import io.github.comenia.som.data.Platform
import io.github.comenia.som.data.db.AppDatabase
import io.github.comenia.som.data.db.PlatformItemEntity
import io.github.comenia.som.platform.ChangeContext
import io.github.comenia.som.platform.ChangeOutcome
import io.github.comenia.som.platform.ItemAction
import io.github.comenia.som.platform.NotLoggedInException
import io.github.comenia.som.platform.PlatformClient
import io.github.comenia.som.web.WebSessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

enum class EntryStatus(val label: String) {
    WAITING("대기"), RUNNING("처리 중"), DONE("완료"), SKIPPED("건너뜀"), FAILED("실패")
}

/** 처리할 플랫폼 항목 하나와 그 결과 */
data class ProcessEntry(
    val platformStoreId: Long,
    val platform: Platform,
    val kind: ItemKind,
    val externalId: String,
    val name: String,
    val status: EntryStatus = EntryStatus.WAITING,
    val message: String? = null,
    val note: String? = null,
) {
    val key get() = "$platformStoreId:$kind:$externalId"
}

/** 한 번의 처리 (버튼 한 번) */
data class ProcessRun(
    val storeId: Long,
    val action: ItemAction,
    val entries: List<ProcessEntry>,
    val finished: Boolean = false,
    /** 처리 후 다시 불러와 확인하는 중 */
    val verifying: Boolean = false,
) {
    val doneCount get() = entries.count { it.status == EntryStatus.DONE }
    val skippedCount get() = entries.count { it.status == EntryStatus.SKIPPED }
    val failedCount get() = entries.count { it.status == EntryStatus.FAILED }
    val finishedCount get() = doneCount + skippedCount + failedCount
}

/**
 * 품절/품절해제/숨김/숨김해제 처리.
 * - 플랫폼끼리는 동시에, 한 플랫폼 안에서는 1건씩 1~2초 간격으로 처리한다.
 * - 실패하면 다시 시도하지 않고 실패로 남긴다 (결과 창의 "실패한 항목 다시 시도"로 다시 처리).
 * - 끝나면 메뉴·옵션을 다시 불러와 실제로 바뀌었는지 확인한다.
 */
class ProcessService(
    private val context: android.content.Context,
    private val db: AppDatabase,
    private val sessions: WebSessionManager,
    private val sync: SyncService,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _run = MutableStateFlow<ProcessRun?>(null)
    val run: StateFlow<ProcessRun?> = _run

    val isRunning: Boolean get() = _run.value?.finished == false

    /** 처리를 시작한다. 이미 처리 중이면 false. */
    fun start(storeId: Long, action: ItemAction, items: List<PlatformItemEntity>): Boolean {
        if (isRunning || items.isEmpty()) return false
        scope.launch {
            val platformStores = db.platformStoreDao().forStore(storeId).associateBy { it.id }
            val entries = items
                .filter { it.platformStoreId in platformStores }
                .map { item ->
                    ProcessEntry(
                        platformStoreId = item.platformStoreId,
                        platform = platformStores.getValue(item.platformStoreId).platform,
                        kind = item.kind,
                        externalId = item.externalId,
                        name = item.name,
                    )
                }
            _run.value = ProcessRun(storeId, action, entries)
            // 앱이 뒤로 가도 멈추지 않게 알림과 함께 도는 서비스를 띄운다
            runCatching { ProcessForegroundService.start(context) }
            coroutineScope {
                items.groupBy { it.platformStoreId }.forEach { (psId, list) ->
                    val ps = platformStores[psId] ?: return@forEach
                    launch { processPlatformStore(ps, action, list) }
                }
            }
            _run.update { it?.copy(finished = true, verifying = false) }
        }
        return true
    }

    /** 끝난 처리에서 실패한 항목만 같은 동작으로 다시 처리한다. 다시 처리할 게 없으면 false. */
    fun retryFailed(): Boolean {
        val run = _run.value ?: return false
        if (!run.finished) return false
        val failed = run.entries.filter { it.status == EntryStatus.FAILED }
        if (failed.isEmpty()) return false
        scope.launch {
            val items = failed.groupBy { it.platformStoreId }.flatMap { (psId, list) ->
                // 확인용으로 다시 불러온 최신 상태로 처리한다 (이미 바뀌었으면 건너뜀)
                val current = db.platformItemDao().forPlatformStore(psId).associateBy { "${it.kind}:${it.externalId}" }
                list.mapNotNull { current["${it.kind}:${it.externalId}"] }
            }
            _run.value = null
            start(run.storeId, run.action, items)
        }
        return true
    }

    /** 결과 창을 닫는다. */
    fun dismiss() {
        if (!isRunning) _run.value = null
    }

    private fun update(item: PlatformItemEntity, block: (ProcessEntry) -> ProcessEntry) {
        val key = "${item.platformStoreId}:${item.kind}:${item.externalId}"
        _run.update { run -> run?.copy(entries = run.entries.map { if (it.key == key) block(it) else it }) }
    }

    private fun setResult(item: PlatformItemEntity, status: EntryStatus, message: String?, note: String? = null) =
        update(item) { it.copy(status = status, message = message, note = note) }

    private suspend fun processPlatformStore(
        ps: io.github.comenia.som.data.db.PlatformStoreEntity,
        action: ItemAction,
        items: List<PlatformItemEntity>,
    ) {
        val client = PlatformClient.of(ps.platform)
        if (client == null) {
            items.forEach { setResult(it, EntryStatus.FAILED, "아직 지원하지 않는 플랫폼이에요.") }
            return
        }
        val changed = ArrayList<PlatformItemEntity>()
        sessions.lock(ps.accountId).withLock {
            val session = sessions.get(ps.accountId)
            val loggedIn = try {
                client.isLoggedIn(session) || sync.ensureLoggedIn(ps.accountId, waitForUserMs = 0)
            } catch (e: Exception) {
                false
            }
            if (!loggedIn) {
                val message = sync.loginNeededMessage(ps.accountId)
                items.forEach { setResult(it, EntryStatus.FAILED, message) }
                return
            }
            val ctx = ChangeContext(ps.externalId, ps.extra)
            var first = true
            for (item in items) {
                // 이미 그 상태면 건너뛴다 (플랫폼에 요청하지 않음)
                precheck(item, action)?.let { reason ->
                    setResult(item, EntryStatus.SKIPPED, reason)
                    continue
                }
                if (!first) delay(Random.nextLong(1_000, 2_001))
                first = false
                update(item) { it.copy(status = EntryStatus.RUNNING) }
                val outcome = try {
                    client.change(session, ctx, item, action)
                } catch (e: NotLoggedInException) {
                    // 로그인이 풀리면 나머지도 실패로 남긴다
                    items.filter { it === item || isWaiting(it) }
                        .forEach { setResult(it, EntryStatus.FAILED, "로그인이 풀렸어요. 계정 관리에서 '연결'을 눌러 주세요.") }
                    break
                } catch (e: TimeoutCancellationException) {
                    ChangeOutcome.Rejected("응답이 없어요")
                } catch (e: Exception) {
                    ChangeOutcome.Rejected(e.message ?: "알 수 없는 오류")
                }
                when (outcome) {
                    ChangeOutcome.Done -> {
                        setResult(item, EntryStatus.DONE, null, client.noteFor(item.kind, action))
                        changed += item
                    }
                    is ChangeOutcome.Skipped -> setResult(item, EntryStatus.SKIPPED, outcome.reason)
                    is ChangeOutcome.Rejected -> setResult(item, EntryStatus.FAILED, outcome.reason)
                }
            }
        }
        if (changed.isEmpty()) return

        // 다시 불러와서 실제로 바뀌었는지 확인
        _run.update { it?.copy(verifying = true) }
        val state = sync.refreshPlatformStore(ps)
        if (state !is LoadState.Done) {
            changed.forEach { item ->
                update(item) { it.copy(message = "처리했지만 확인용 다시 불러오기에 실패했어요. 새로고침으로 확인해 주세요.") }
            }
            return
        }
        val fresh = db.platformItemDao().forPlatformStore(ps.id)
            .associateBy { "${it.kind}:${it.externalId}" }
        for (item in changed) {
            val now = fresh["${item.kind}:${item.externalId}"]
            if (now == null) {
                update(item) { it.copy(message = "다시 불러온 목록에서 찾지 못했어요.") }
            } else if (!action.isReflected(now.soldOut, now.hidden)) {
                update(item) {
                    it.copy(status = EntryStatus.FAILED, message = "처리 요청은 성공했지만 다시 확인해 보니 바뀌지 않았어요.")
                }
            }
        }
    }

    private fun isWaiting(item: PlatformItemEntity): Boolean {
        val key = "${item.platformStoreId}:${item.kind}:${item.externalId}"
        return _run.value?.entries?.firstOrNull { it.key == key }?.status == EntryStatus.WAITING
    }

    /** 이미 원하는 상태이거나 바꿀 수 없는 항목이면 그 이유 */
    private fun precheck(item: PlatformItemEntity, action: ItemAction): String? = when {
        item.locked -> "본사/운영 측에서 막아 둔 항목이라 바꿀 수 없어요."
        action.isReflected(item.soldOut, item.hidden) -> when (action) {
            ItemAction.SOLD_OUT -> "이미 품절"
            ItemAction.RESTOCK -> "품절 상태가 아님"
            ItemAction.HIDE -> "이미 숨김"
            ItemAction.SHOW -> "숨김 상태가 아님"
        }
        else -> null
    }
}
