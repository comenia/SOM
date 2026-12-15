package io.github.comenia.som.ui.storedetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.comenia.som.data.ItemKind
import io.github.comenia.som.data.StoreRepository
import io.github.comenia.som.data.db.AppDatabase
import io.github.comenia.som.data.db.ItemLinkEntity
import io.github.comenia.som.data.db.PlatformItemEntity
import io.github.comenia.som.data.db.PlatformStoreEntity
import io.github.comenia.som.data.db.StoreEntity
import io.github.comenia.som.sync.LoadState
import io.github.comenia.som.sync.SyncService
import io.github.comenia.som.sync.ProcessRun
import io.github.comenia.som.sync.ProcessService
import io.github.comenia.som.platform.ItemAction
import kotlinx.coroutines.flow.map
import io.github.comenia.som.util.Hangul
import io.github.comenia.som.util.ItemGrouper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class PlatformStoreStatus(val store: PlatformStoreEntity, val state: LoadState)

/** 한 플랫폼 매장에서 이 품목의 상태 */
enum class ItemState(val label: String) {
    MISSING("없음"), SOLD_OUT("품절"), SOLD_OUT_HIDDEN("품절·숨김"), PARTLY_SOLD_OUT("일부품절"), HIDDEN("숨김"), PARTLY_HIDDEN("일부숨김"), ON_SALE("판매중")
}

/** 여러 플랫폼의 같은 품목을 하나로 묶은 것 */
data class UnifiedItem(
    val key: String,
    val kind: ItemKind,
    val name: String,
    val groupName: String,
    val price: Int,
    val entries: List<PlatformItemEntity>,
    /** 손으로 묶은 품목 */
    val manual: Boolean = false,
) {
    val platformStoreIds: Set<Long> = entries.map { it.platformStoreId }.toSet()

    val anySoldOut = entries.any { it.soldOut }
    val anyHidden = entries.any { it.hidden }
    /** 정렬 순서: 품절 → 숨김 → 판매중 */
    val rank = if (anySoldOut) 0 else if (anyHidden) 1 else 2

    /** 한 플랫폼에서라도 품절과 숨김이 같이 걸린 품목 */
    val anySoldOutAndHidden = entries.any { it.soldOut && it.hidden }

    fun stateOn(platformStoreId: Long): ItemState {
        val mine = entries.filter { it.platformStoreId == platformStoreId }
        return when {
            mine.isEmpty() -> ItemState.MISSING
            // 품절이면서 숨김도 걸린 경우 (둘 다 따로 설정되는 플랫폼)
            mine.all { it.soldOut } && mine.any { it.hidden } -> ItemState.SOLD_OUT_HIDDEN
            mine.all { it.soldOut } -> ItemState.SOLD_OUT
            mine.any { it.soldOut } -> ItemState.PARTLY_SOLD_OUT
            mine.all { it.hidden } -> ItemState.HIDDEN
            // 같은 플랫폼의 여러 옵션 그룹에 같은 옵션이 있고 일부만 숨겨진 경우
            mine.any { it.hidden } -> ItemState.PARTLY_HIDDEN
            else -> ItemState.ON_SALE
        }
    }
}

enum class SelectMode { ACTION, MERGE }

enum class ItemFilter(val label: String) {
    ALL("전체"), SOLD_OUT("품절"), HIDDEN("숨김"), ON_SALE("판매중"), PARTIAL("일부 플랫폼만")
}

data class StoreDetailUi(
    val store: StoreEntity? = null,
    val platformStores: List<PlatformStoreStatus> = emptyList(),
    val menus: List<UnifiedItem> = emptyList(),
    val options: List<UnifiedItem> = emptyList(),
    val menuTotal: Int = 0,
    val optionTotal: Int = 0,
    /** 필터 칩에 보일 개수 (검색·필터 적용 전) */
    val menuCounts: Map<ItemFilter, Int> = emptyMap(),
    val optionCounts: Map<ItemFilter, Int> = emptyMap(),
    val allStores: List<StoreEntity> = emptyList(),
)

private data class Grouped(val menus: List<UnifiedItem>, val options: List<UnifiedItem>)

private data class LinkId(val platformStoreId: Long, val kind: ItemKind, val externalId: String)

private fun PlatformItemEntity.linkId() = LinkId(platformStoreId, kind, externalId)

private fun unify(
    items: List<PlatformItemEntity>,
    kind: ItemKind,
    platformOrder: Map<Long, Int>,
    links: Map<LinkId, String>,
): List<UnifiedItem> {
    val ofKind = items.filter { it.kind == kind }
        .sortedWith(compareBy({ platformOrder[it.platformStoreId] ?: Int.MAX_VALUE }, { it.sortOrder }))
    // 손으로 정한 묶음이 먼저, 나머지는 자동으로 묶는다
    val (linked, free) = ofKind.partition { it.linkId() in links }
    val manualGroups = linked.groupBy { links.getValue(it.linkId()) }.values
        .map { it to (it.map { e -> e.platformStoreId }.distinct().size > 1) }
    val autoGroups = ItemGrouper.group(free, { it.name }, { it.platformStoreId }).map { it to false }
    return (manualGroups + autoGroups).map { (list, manual) ->
        val first = list.first()
        UnifiedItem(
            key = "${kind.name}:${first.platformStoreId}:${first.externalId}",
            kind = kind,
            name = first.name,
            groupName = first.groupName,
            price = first.price,
            entries = list,
            manual = manual,
        )
    }.sortedWith(compareBy({ it.rank }, { platformOrder[it.entries.first().platformStoreId] }, { it.entries.first().sortOrder }))
}

class StoreDetailViewModel(
    private val storeId: Long,
    stores: StoreRepository,
    db: AppDatabase,
    private val sync: SyncService,
    private val processor: ProcessService,
) : ViewModel() {

    /** 이 매장의 처리 진행/결과 */
    val process: StateFlow<ProcessRun?> = processor.run
        .map { run -> run?.takeIf { it.storeId == storeId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)


    val query = MutableStateFlow("")
    val filter = MutableStateFlow(ItemFilter.ALL)

    private val platformStoresFlow = db.platformStoreDao().observeForStore(storeId)

    private val linkDao = db.itemLinkDao()

    /** 선택 모드에서 고른 품목의 key */
    val selection = MutableStateFlow<Set<String>>(emptySet())

    /** 선택 모드 종류: 짧게 누르면 처리(품절/숨김), 묶음 창의 [다른 품목과 묶기]는 묶기 */
    val selectMode = MutableStateFlow(SelectMode.ACTION)

    /** 화면 아래에 잠깐 보여 줄 안내 */
    val message = MutableStateFlow<String?>(null)

    private val grouped: StateFlow<Grouped> = combine(
        platformStoresFlow,
        db.platformItemDao().observeForStore(storeId),
        linkDao.observeForStore(storeId),
    ) { ps, items, links ->
        // 플랫폼 순서: 배민 → 쿠팡이츠 → 요기요 → 땡겨요 → 네이버
        val order = ps.sortedBy { it.platform.ordinal }.mapIndexed { i, s -> s.id to i }.toMap()
        val linkMap = links.associate { LinkId(it.platformStoreId, it.kind, it.externalId) to it.groupKey }
        Grouped(unify(items, ItemKind.MENU, order, linkMap), unify(items, ItemKind.OPTION, order, linkMap))
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Grouped(emptyList(), emptyList()))

    val ui: StateFlow<StoreDetailUi> = combine(
        combine(stores.observe(storeId), platformStoresFlow, sync.loadStates, stores.observeStores()) { a, b, c, d -> Quad(a, b, c, d) },
        grouped,
        query,
        filter,
    ) { (store, platformStores, states, all), g, q, f ->
        val menuLinked = platformStores.size
        val optionLinked = platformStores.count { it.platform.hasOptions }
        fun matches(item: UnifiedItem, filter: ItemFilter) = when (filter) {
            ItemFilter.ALL -> true
            ItemFilter.SOLD_OUT -> item.anySoldOut
            ItemFilter.HIDDEN -> item.anyHidden
            ItemFilter.ON_SALE -> !item.anySoldOut && !item.anyHidden
            ItemFilter.PARTIAL -> item.platformStoreIds.size < if (item.kind == ItemKind.OPTION) optionLinked else menuLinked
        }
        fun select(list: List<UnifiedItem>) = list.filter { Hangul.matches(it.name, q) && matches(it, f) }
        fun counts(list: List<UnifiedItem>) = ItemFilter.entries.associateWith { filter -> list.count { matches(it, filter) } }
        StoreDetailUi(
            store = store,
            platformStores = platformStores.sortedBy { it.platform.ordinal }
                .map { PlatformStoreStatus(it, states[it.id] ?: LoadState.Idle) },
            menus = select(g.menus),
            options = select(g.options),
            menuTotal = g.menus.size,
            optionTotal = g.options.size,
            menuCounts = counts(g.menus),
            optionCounts = counts(g.options),
            allStores = all,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StoreDetailUi())

    fun refresh() = sync.refreshStore(storeId)

    /** 이 매장에서 [accountId] 계정의 플랫폼 매장만 다시 불러온다 (다시 연결 후) */
    fun refreshAccount(accountId: Long) = sync.refreshStore(storeId, onlyAccountId = accountId)

    fun toggleSelect(item: UnifiedItem) {
        if (selection.value.isEmpty()) selectMode.value = SelectMode.ACTION
        selection.update { if (item.key in it) it - item.key else it + item.key }
    }

    /** [item] 을 고른 상태로 묶기 모드를 시작한다. */
    fun startMerge(item: UnifiedItem) {
        selectMode.value = SelectMode.MERGE
        selection.value = setOf(item.key)
    }

    fun selectAll(items: List<UnifiedItem>) {
        selection.value = items.map { it.key }.toSet()
    }

    fun clearSelection() {
        selection.value = emptySet()
    }

    private fun find(keys: Set<String>): List<UnifiedItem> {
        val g = grouped.value
        return (g.menus + g.options).filter { it.key in keys }
    }

    /** 고른 품목들을 한 품목으로 묶는다. 같은 플랫폼 항목이 둘 이상이면 묶지 않는다. */
    fun mergeSelected() {
        val chosen = find(selection.value)
        if (chosen.size < 2) {
            message.value = "묶을 품목을 2개 이상 골라 주세요."
            return
        }
        val seen = mutableSetOf<Long>()
        for (item in chosen) {
            if (item.platformStoreIds.any { it in seen }) {
                message.value = "같은 플랫폼의 품목은 하나만 묶을 수 있어요."
                return
            }
            seen += item.platformStoreIds
        }
        val key = UUID.randomUUID().toString()
        viewModelScope.launch {
            linkDao.upsertAll(chosen.flatMap { it.entries }.map { it.toLink(key) })
            selection.value = emptySet()
            message.value = "${chosen.size}개를 한 품목으로 묶었어요."
        }
    }

    /** 고른 품목들에 [action] 을 할 때 플랫폼별 항목 수 (확인 창 표시용) */
    fun planFor(keys: Set<String>): Map<Long, Int> =
        find(keys).flatMap { it.entries }.groupingBy { it.platformStoreId }.eachCount()

    /** 고른 품목들을 모든 플랫폼에서 처리한다. */
    fun runAction(action: ItemAction) {
        val entries = find(selection.value).flatMap { it.entries }
        if (entries.isEmpty()) return
        if (processor.isRunning) {
            message.value = "이전 처리가 아직 진행 중이에요."
            return
        }
        if (processor.start(storeId, action, entries)) selection.value = emptySet()
    }

    fun dismissProcess() = processor.dismiss()

    /** 처리 결과에서 실패한 항목만 다시 처리 */
    fun retryFailed() = processor.retryFailed()

    /** 품목에서 한 플랫폼 항목을 뺀다. 뺀 항목은 앞으로 자동으로도 묶이지 않는다. */
    fun detach(item: UnifiedItem, platformStoreId: Long) {
        val removed = item.entries.filter { it.platformStoreId == platformStoreId }
        if (removed.isEmpty() || removed.size == item.entries.size) return
        viewModelScope.launch {
            val key = "solo:" + UUID.randomUUID()
            linkDao.upsertAll(removed.map { it.toLink(key) })
            message.value = "'${removed.first().name}' 을(를) 따로 떼었어요."
        }
    }

    fun moveToStore(platformStoreId: Long, targetStoreId: Long) = sync.moveToStore(platformStoreId, targetStoreId)

    fun splitToNewStore(platformStoreId: Long) = sync.splitToNewStore(platformStoreId)
}

private fun PlatformItemEntity.toLink(key: String) = ItemLinkEntity(platformStoreId, kind, externalId, key)

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
