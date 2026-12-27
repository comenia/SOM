package io.github.comenia.som.sync

import io.github.comenia.som.data.AccountRepository
import io.github.comenia.som.data.Platform
import io.github.comenia.som.data.db.AppDatabase
import io.github.comenia.som.data.db.PlatformItemEntity
import io.github.comenia.som.data.db.PlatformStoreEntity
import io.github.comenia.som.data.db.StoreEntity
import io.github.comenia.som.platform.NotLoggedInException
import io.github.comenia.som.platform.PlatformClient
import io.github.comenia.som.util.NameMatcher
import io.github.comenia.som.web.LoginScripts
import io.github.comenia.som.web.WebSession
import io.github.comenia.som.web.WebSessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/** 플랫폼 매장 하나의 불러오기 상태 */
sealed interface LoadState {
    data object Idle : LoadState
    data object Loading : LoadState
    /** 오늘 이미 불러와서 로그인만 확인하는 중 */
    data object Checking : LoadState
    /** 오늘 이미 불러왔고 로그인도 확인됨 (메뉴는 저장된 것을 보여 줌) */
    data object LoggedIn : LoadState
    data class Done(val menuCount: Int, val optionCount: Int) : LoadState
    data class Failed(val message: String, val needsLogin: Boolean) : LoadState
}

/** 연결(로그인 + 매장 불러오기) 결과 */
sealed interface ConnectResult {
    data class Success(val storeCount: Int, val newlyLinked: Int, val createdStores: Int) : ConnectResult
    data class Failed(val message: String) : ConnectResult
}

/**
 * 플랫폼 로그인 확인, 매장 불러오기/연결, 메뉴·옵션 불러오기를 담당한다.
 * 화면이 바뀌어도 작업이 이어지도록 앱 전체 범위에서 돈다.
 */
class SyncService(
    private val db: AppDatabase,
    private val accounts: AccountRepository,
    private val sessions: WebSessionManager,
    private val backup: io.github.comenia.som.data.BackupManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    /** platform_store.id → 상태 */
    private val _loadStates = MutableStateFlow<Map<Long, LoadState>>(emptyMap())
    val loadStates: StateFlow<Map<Long, LoadState>> = _loadStates

    private var launchRefreshDone = false

    /** 연결 중 진행 상황 (연결 화면에 표시) */
    private val _connectDetail = MutableStateFlow("")
    val connectDetail: StateFlow<String> = _connectDetail

    suspend fun session(accountId: Long): WebSession = sessions.get(accountId)

    suspend fun platformOf(accountId: Long): Platform? = db.platformAccountDao().get(accountId)?.platform

    /**
     * 사장님 사이트 첫 화면을 열고 로그인 상태를 확인한다.
     * 로그인 화면이면 저장된 아이디/비밀번호로 자동 입력·제출을 시도한다.
     * @param waitForUserMs 자동 로그인이 안 될 때 사장님이 직접 로그인하기를 기다리는 시간
     * @return 로그인 성공 여부
     */
    /** 계정별 마지막 로그인 실패 이유 (실패 문구에 붙여 보여준다) */
    private val loginProblems = java.util.concurrent.ConcurrentHashMap<Long, String>()

    /** "로그인이 필요해요 …" 실패 문구. 마지막 로그인 실패 이유가 있으면 끝에 붙인다. */
    fun loginNeededMessage(accountId: Long): String =
        "로그인이 필요해요. 계정 관리에서 '연결'을 눌러 주세요." +
            (loginProblems[accountId]?.let { " ($it)" } ?: "")

    suspend fun ensureLoggedIn(accountId: Long, waitForUserMs: Long): Boolean {
        val ok = ensureLoggedInInner(accountId, waitForUserMs)
        if (ok) loginProblems.remove(accountId)
        return ok
    }

    private suspend fun ensureLoggedInInner(accountId: Long, waitForUserMs: Long): Boolean {
        val account = db.platformAccountDao().get(accountId) ?: return false
        val client = PlatformClient.of(account.platform) ?: return false
        val session = sessions.get(accountId)

        _connectDetail.value = "사장님 사이트 여는 중"
        client.prepare(session)
        runCatching { session.load(client.homeUrl) }
        if (client.renderDelayMs > 0) delay(client.renderDelayMs)
        _connectDetail.value = "로그인 상태 확인 중"
        if (client.isLoggedIn(session)) return true

        // 자동 로그인 버튼을 누른 시각. 누른 뒤 10초 동안은 기다릴 시간이 없어도(앱 시작 시) 다시 확인한다
        var autoSubmittedAt = 0L
        if (client.isLoginPage(session)) {
            if (client.typeLogin && typeLogin(session, account.loginId, accounts.decryptPassword(accountId).orEmpty())) {
                // 키 입력으로 처리함
                autoSubmittedAt = System.currentTimeMillis()
            } else if (client.autoFillPassword) {
                _connectDetail.value = "아이디·비밀번호 자동 입력"
                val password = accounts.decryptPassword(accountId).orEmpty()
                session.evaluate(LoginScripts.fillAndSubmit(account.loginId, password))
                autoSubmittedAt = System.currentTimeMillis()
            } else {
                _connectDetail.value = "아이디 자동 입력 — 비밀번호는 직접 입력해 주세요"
                session.evaluate(LoginScripts.fillIdForNewForm(account.loginId))
            }
            // 로그인 후 이동이 끝날 때까지 잠시 기다린다
            delay(3_000)
            runCatching { session.waitUntilSettled(timeoutMs = 20_000) }
        }

        // 자동 로그인 결과 확인, 안 되면 사장님이 화면에서 직접 처리할 때까지 기다린다
        val deadline = System.currentTimeMillis() + waitForUserMs
        var tries = 0
        var skips = 0
        // 안내 화면("다음에 할게요")을 누른 시각. 누른 뒤 10초 동안은 기다릴 시간이 없어도(앱 시작 시) 다시 확인한다
        var skippedAt = 0L
        var wasOnLoginPage = false
        while (true) {
            tries++
            if (!client.isLoginPage(session)) {
                // 로그인 화면에서 막 벗어났으면 사이트가 다른 화면으로 넘어가는 게 끝날 때까지 기다린다
                if (wasOnLoginPage) {
                    wasOnLoginPage = false
                    _connectDetail.value = "로그인 후 화면 이동 기다리는 중"
                    delay(1_500)
                    runCatching { session.waitUntilSettled(timeoutMs = 15_000) }
                }
                // 로그인 후 다른 화면(공지 등)에 있을 수 있으니 첫 화면으로 다시 간다
                if (session.currentHost != android.net.Uri.parse(client.homeUrl).host) {
                    client.prepare(session)
                    runCatching { session.load(client.homeUrl) }
                }
                if (client.isLoggedIn(session)) return true
                _connectDetail.value = "로그인 확인 ${tries}회째: ${client.lastCheckProblem ?: "확인 중"}"
            } else if (client.skipButtonTexts.isNotEmpty() && skips < 3 &&
                session.evaluate(LoginScripts.clickText(client.skipButtonTexts)).trim('"') == "CLICKED"
            ) {
                skips++
                skippedAt = System.currentTimeMillis()
                _connectDetail.value = "안내 화면 건너뜀 (${client.skipButtonTexts.first()})"
                delay(2_000)
                runCatching { session.waitUntilSettled(timeoutMs = 15_000) }
                continue
            } else {
                wasOnLoginPage = true
                // 비밀번호를 직접 입력하는 플랫폼: 로그인 창이 다시 뜨면 아이디·로그인 상태 유지를 다시 채운다
                if (!client.autoFillPassword && !client.typeLogin &&
                    session.evaluate(LoginScripts.fillIdForNewForm(account.loginId)).trim('"') == "NEW"
                ) {
                    _connectDetail.value = "로그인 창이 다시 떠서 아이디를 다시 넣었어요 — 비밀번호를 입력해 주세요"
                } else if (!_connectDetail.value.startsWith("로그인 창이 다시")) {
                    _connectDetail.value = "로그인 화면에서 기다리는 중"
                }
            }
            val now = System.currentTimeMillis()
            if (now >= deadline && now - maxOf(skippedAt, autoSubmittedAt) >= AFTER_AUTO_GRACE_MS) {
                loginProblems[accountId] = when {
                    wasOnLoginPage -> "로그인 화면에서 멈춤"
                    else -> client.lastCheckProblem ?: "로그인 확인 실패"
                }
                return false
            }
            delay(2_000)
        }
    }

    /**
     * 아이디·비밀번호를 키보드로 한 글자씩 쳐서 넣고 로그인 버튼을 누른다.
     * 웹뷰가 화면에 없거나 키로 칠 수 없는 글자가 있으면 false (일반 자동 입력으로 넘어감).
     */
    private suspend fun typeLogin(session: WebSession, loginId: String, password: String): Boolean {
        if (session.evaluate(LoginScripts.prepareTyping()).trim('"') != "OK") return false
        _connectDetail.value = "아이디 입력 중"
        session.evaluate(LoginScripts.focusField("id"))
        delay(300)
        if (!session.typeText(loginId)) return false
        if (session.evaluate(LoginScripts.focusField("id")).trim('"').toIntOrNull() != loginId.length) return false
        _connectDetail.value = "비밀번호 입력 중"
        session.evaluate(LoginScripts.focusField("pw"))
        delay(300)
        if (!session.typeText(password)) return false
        if (session.evaluate(LoginScripts.focusField("pw")).trim('"').toIntOrNull() != password.length) return false
        delay(400)
        _connectDetail.value = "로그인 버튼 누름"
        session.evaluate(LoginScripts.submit())
        return true
    }

    /** 로그인 후 플랫폼 매장 목록을 불러와 저장하고, 통합 매장에 자동 연결한다. */
    suspend fun connect(accountId: Long, waitForUserMs: Long): ConnectResult =
        sessions.lock(accountId).withLock {
            try {
                if (!ensureLoggedIn(accountId, waitForUserMs)) {
                    return ConnectResult.Failed("로그인하지 못했어요. 화면에서 직접 로그인해 주세요.")
                }
                val account = db.platformAccountDao().get(accountId)
                    ?: return ConnectResult.Failed("계정을 찾을 수 없어요.")
                val client = PlatformClient.of(account.platform)
                    ?: return ConnectResult.Failed("아직 지원하지 않는 플랫폼이에요.")
                _connectDetail.value = "매장 목록 불러오는 중"
                val remote = withRetry { client.fetchStores(sessions.get(accountId)) }
                saveStores(accountId, account.platform, remote).also { markLoggedIn(accountId) }
            } catch (e: TimeoutCancellationException) {
                ConnectResult.Failed("응답이 없어요. 인터넷 연결을 확인해 주세요.")
            } catch (e: Exception) {
                ConnectResult.Failed(e.message ?: "알 수 없는 오류")
            }
        }

    private suspend fun saveStores(
        accountId: Long,
        platform: Platform,
        remote: List<io.github.comenia.som.platform.RemoteStore>,
    ): ConnectResult {
        val dao = db.platformStoreDao()
        val existing = dao.forAccount(accountId).associateBy { it.externalId }
        val remoteIds = remote.map { it.externalId }.toSet()

        // 플랫폼에서 사라진 매장 정리
        val gone = existing.values.filter { it.externalId !in remoteIds }.map { it.id }
        if (gone.isNotEmpty()) {
            db.platformItemDao().deleteForPlatformStores(gone)
            db.itemLinkDao().deleteForPlatformStores(gone)
            dao.deleteIds(gone)
        }

        var linked = 0
        var created = 0
        for (store in remote) {
            val old = existing[store.externalId]
            val id = if (old == null) {
                dao.insert(
                    PlatformStoreEntity(
                        accountId = accountId,
                        platform = platform,
                        externalId = store.externalId,
                        name = store.name,
                        extra = store.extra,
                        storeId = null,
                        itemsLoadedAt = null,
                    ),
                )
            } else {
                dao.updateInfo(old.id, store.name, store.extra)
                old.id
            }
            if (old?.storeId == null) {
                // 백업에서 가져온 연결이 있으면 그대로, 없으면 이름이 비슷한 통합 매장에 연결, 그것도 없으면 새로 만든다.
                // 같은 플랫폼 매장이 이미 연결된 통합 매장은 후보에서 뺀다 (한 아이디에 매장이 여러 개일 때 섞이지 않게).
                val taken = dao.getAll()
                    .filter { it.platform == platform && it.id != id && it.storeId != null }
                    .mapNotNull { it.storeId }
                    .toSet()
                val stores = db.storeDao().getAll().filter { it.id !in taken }
                val fromBackup = backup.pendingStoreFor(platform, store.externalId)
                val match = fromBackup?.let { name -> stores.firstOrNull { it.name == name } }
                    ?: NameMatcher.best(fromBackup ?: store.name, stores) { it.name }
                val storeId = match?.id ?: db.storeDao().insert(
                    StoreEntity(name = fromBackup ?: store.name, createdAt = System.currentTimeMillis()),
                ).also { created++ }
                dao.link(id, storeId)
                linked++
            }
        }
        // 백업에서 가져온 품목 묶음 등 대기 중인 내용 적용
        runCatching { backup.applyPending() }
        return ConnectResult.Success(remote.size, linked, created)
    }

    /** 통합 매장에 연결된 모든 플랫폼 매장의 메뉴·옵션을 불러온다 (버튼/앱 실행 시). */
    fun refreshStore(storeId: Long, onlyAccountId: Long? = null) {
        scope.launch {
            var platformStores = db.platformStoreDao().forStore(storeId)
                .filter { onlyAccountId == null || it.accountId == onlyAccountId }
            if (onlyAccountId != null) {
                // 다시 연결 후: 오늘(오전 7시 이후) 이미 불러온 매장은 다시 불러오지 않고 로그인만 확인한다
                val since = dailyLoadThreshold(System.currentTimeMillis())
                val (due, fresh) = platformStores.partition { (it.itemsLoadedAt ?: 0L) < since }
                if (fresh.isNotEmpty()) launch { checkLogin(onlyAccountId, fresh) }
                platformStores = due
            }
            // 플랫폼끼리는 동시에 진행
            platformStores.forEach { ps -> launch { refreshPlatformStore(ps) } }
        }
    }

    /**
     * 앱 실행 후 1회.
     * - 오늘(오전 7시 기준) 아직 안 불러온 플랫폼 매장: 메뉴·옵션을 전부 불러온다.
     * - 이미 불러온 매장: 메뉴는 저장된 것을 쓰고 로그인 상태만 확인한다.
     * 숨긴 매장은 둘 다 하지 않는다. 새로고침 버튼은 시간과 상관없이 전부 불러온다.
     */
    fun refreshAllOnLaunch() {
        if (launchRefreshDone) return
        launchRefreshDone = true
        scope.launch {
            runCatching { accounts.deleteRemovedPlatforms() }
            val visible = db.storeDao().getAll().filter { !it.hidden }.map { it.id }.toSet()
            val all = db.platformStoreDao().getAll().filter { it.storeId in visible }
            val since = dailyLoadThreshold(System.currentTimeMillis())
            val (due, fresh) = all.partition { (it.itemsLoadedAt ?: 0L) < since }
            due.forEach { ps -> launch { refreshPlatformStore(ps) } }
            // 로그인 확인은 계정마다 한 번 (같은 계정의 매장은 결과를 같이 쓴다)
            fresh.groupBy { it.accountId }.forEach { (accountId, stores) ->
                launch { checkLogin(accountId, stores) }
            }
        }
    }

    /** 메뉴는 안 불러오고 로그인 상태만 확인해 연결 상태 점을 갱신한다. */
    private suspend fun checkLogin(accountId: Long, stores: List<PlatformStoreEntity>) {
        val client = PlatformClient.of(stores.first().platform) ?: return
        stores.forEach { setState(it.id, LoadState.Checking) }
        val ok = sessions.lock(accountId).withLock {
            try {
                val session = sessions.get(accountId)
                client.isLoggedIn(session) || ensureLoggedIn(accountId, waitForUserMs = 0)
            } catch (e: Exception) {
                loginProblems[accountId] = e.message ?: "로그인 확인 중 오류"
                false
            }
        }
        val state = if (ok) {
            LoadState.LoggedIn
        } else {
            LoadState.Failed(loginNeededMessage(accountId), needsLogin = true)
        }
        stores.forEach { setState(it.id, state) }
    }

    /** 플랫폼 매장 하나의 메뉴·옵션을 다시 불러와 저장한다 (처리 후 확인에도 사용). */
    suspend fun refreshPlatformStore(ps: PlatformStoreEntity): LoadState {
        val client = PlatformClient.of(ps.platform) ?: return LoadState.Failed("아직 지원하지 않는 플랫폼이에요.", needsLogin = false)
        setState(ps.id, LoadState.Loading)
        val state = sessions.lock(ps.accountId).withLock {
            try {
                val session = sessions.get(ps.accountId)
                if (!client.isLoggedIn(session) && !ensureLoggedIn(ps.accountId, waitForUserMs = 0)) {
                    throw NotLoggedInException()
                }
                val items = withRetry { client.fetchItems(session, ps.externalId, ps.extra) }
                db.platformItemDao().replace(
                    ps.id,
                    items.map {
                        PlatformItemEntity(
                            platformStoreId = ps.id,
                            kind = it.kind,
                            externalId = it.externalId,
                            name = it.name,
                            groupName = it.groupName,
                            price = it.price,
                            soldOut = it.soldOut,
                            hidden = it.hidden,
                            locked = it.locked,
                            sortOrder = it.sortOrder,
                        )
                    },
                )
                db.platformStoreDao().setItemsLoadedAt(ps.id, System.currentTimeMillis())
                LoadState.Done(
                    menuCount = items.count { it.kind == io.github.comenia.som.data.ItemKind.MENU },
                    optionCount = items.count { it.kind == io.github.comenia.som.data.ItemKind.OPTION },
                )
            } catch (e: NotLoggedInException) {
                LoadState.Failed(loginNeededMessage(ps.accountId), needsLogin = true)
            } catch (e: TimeoutCancellationException) {
                LoadState.Failed("응답이 없어요. 인터넷 연결을 확인해 주세요.", needsLogin = false)
            } catch (e: Exception) {
                LoadState.Failed(e.message ?: "알 수 없는 오류", needsLogin = false)
            }
        }
        setState(ps.id, state)
        return state
    }

    private companion object {
        /** 자동 로그인·안내 화면 건너뛰기 뒤 화면이 넘어가길 기다리며 다시 확인하는 시간 */
        const val AFTER_AUTO_GRACE_MS = 10_000L
    }

    /** 연결(로그인)에 성공하면 그 계정 매장들의 "로그인 필요" 표시를 지운다 (계정 관리·매장 화면 함께). */
    private suspend fun markLoggedIn(accountId: Long) {
        db.platformStoreDao().forAccount(accountId).forEach {
            if (_loadStates.value[it.id] !is LoadState.Done) setState(it.id, LoadState.LoggedIn)
        }
    }

    private fun setState(platformStoreId: Long, state: LoadState) {
        _loadStates.update { it + (platformStoreId to state) }
    }

    /** 실패하면 3초 뒤 한 번 더 시도한다. 로그인 문제는 다시 시도하지 않는다. */
    private suspend fun <T> withRetry(block: suspend () -> T): T =
        try {
            block()
        } catch (e: NotLoggedInException) {
            throw e
        } catch (e: Exception) {
            delay(3_000)
            block()
        }

    /**
     * 통합 매장 연결 변경. 옮길 매장에 같은 플랫폼 매장이 이미 있으면 서로 자리를 바꾼다
     * (한 통합 매장에 같은 플랫폼 매장이 둘이 되지 않게).
     */
    fun moveToStore(platformStoreId: Long, storeId: Long) {
        scope.launch {
            val dao = db.platformStoreDao()
            val all = dao.getAll()
            val moving = all.firstOrNull { it.id == platformStoreId } ?: return@launch
            if (moving.storeId == storeId) return@launch
            all.filter { it.storeId == storeId && it.platform == moving.platform && it.id != moving.id }
                .forEach { dao.link(it.id, moving.storeId) }
            dao.link(platformStoreId, storeId)
        }
    }

    /** 플랫폼 매장을 지금 통합 매장에서 떼어 같은 이름의 새 통합 매장으로 옮긴다. */
    fun splitToNewStore(platformStoreId: Long) {
        scope.launch {
            val ps = db.platformStoreDao().getAll().firstOrNull { it.id == platformStoreId } ?: return@launch
            val storeId = db.storeDao().insert(StoreEntity(name = ps.name, createdAt = System.currentTimeMillis()))
            db.platformStoreDao().link(platformStoreId, storeId)
            refreshStore(storeId)
        }
    }
}

/** 하루 1번 자동 불러오기 기준 시각: 오늘 오전 7시 (지금이 7시 전이면 어제 오전 7시) */
fun dailyLoadThreshold(now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): Long {
    val time = java.time.Instant.ofEpochMilli(now).atZone(zone)
    var at = time.toLocalDate().atTime(7, 0).atZone(zone)
    if (time.isBefore(at)) at = at.minusDays(1)
    return at.toInstant().toEpochMilli()
}
