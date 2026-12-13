package io.github.comenia.som.ui.storedetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.comenia.som.data.ItemKind
import io.github.comenia.som.data.StoreRepository
import io.github.comenia.som.data.db.AppDatabase
import io.github.comenia.som.data.db.PlatformItemEntity
import io.github.comenia.som.data.db.PlatformStoreEntity
import io.github.comenia.som.data.db.StoreEntity
import io.github.comenia.som.sync.LoadState
import io.github.comenia.som.sync.SyncService
import io.github.comenia.som.util.Hangul
import io.github.comenia.som.util.ItemGrouper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class PlatformStoreStatus(val store: PlatformStoreEntity, val state: LoadState)

/** 한 플랫폼 매장에서 이 품목의 상태 */
enum class ItemState(val label: String) {
    MISSING("없음"), SOLD_OUT("품절"), PARTLY_SOLD_OUT("일부품절"), HIDDEN("숨김"), ON_SALE("판매중")
}

/** 여러 플랫폼의 같은 품목을 하나로 묶은 것 */
data class UnifiedItem(
    val key: String,
    val kind: ItemKind,
    val name: String,
    val groupName: String,
    val price: Int,
    val entries: List<PlatformItemEntity>,
) {
    val anySoldOut = entries.any { it.soldOut }
    val anyHidden = entries.any { it.hidden }
    /** 정렬 순서: 품절 → 숨김 → 판매중 */
    val rank = if (anySoldOut) 0 else if (anyHidden) 1 else 2

    fun stateOn(platformStoreId: Long): ItemState {
        val mine = entries.filter { it.platformStoreId == platformStoreId }
        return when {
            mine.isEmpty() -> ItemState.MISSING
            mine.all { it.soldOut } -> ItemState.SOLD_OUT
            mine.any { it.soldOut } -> ItemState.PARTLY_SOLD_OUT
            mine.all { it.hidden } -> ItemState.HIDDEN
            else -> ItemState.ON_SALE
        }
    }
}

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
    val allStores: List<StoreEntity> = emptyList(),
)

private data class Grouped(val menus: List<UnifiedItem>, val options: List<UnifiedItem>)

private fun unify(items: List<PlatformItemEntity>, kind: ItemKind, platformOrder: Map<Long, Int>): List<UnifiedItem> {
    val ofKind = items.filter { it.kind == kind }
        .sortedWith(compareBy({ platformOrder[it.platformStoreId] ?: Int.MAX_VALUE }, { it.sortOrder }))
    return ItemGrouper.group(ofKind, { it.name }, { it.platformStoreId }).map { list ->
        val first = list.first()
        UnifiedItem(
            key = "${kind.name}:${first.id}",
            kind = kind,
            name = first.name,
            groupName = first.groupName,
            price = first.price,
            entries = list,
        )
    }.sortedWith(compareBy({ it.rank }, { platformOrder[it.entries.first().platformStoreId] }, { it.entries.first().sortOrder }))
}

class StoreDetailViewModel(
    private val storeId: Long,
    stores: StoreRepository,
    db: AppDatabase,
    private val sync: SyncService,
) : ViewModel() {

    val query = MutableStateFlow("")
    val filter = MutableStateFlow(ItemFilter.ALL)

    private val platformStoresFlow = db.platformStoreDao().observeForStore(storeId)

    private val grouped = combine(platformStoresFlow, db.platformItemDao().observeForStore(storeId)) { ps, items ->
        // 플랫폼 순서: 배민 → 쿠팡이츠 → 요기요 → 땡겨요 → 네이버
        val order = ps.sortedBy { it.platform.ordinal }.mapIndexed { i, s -> s.id to i }.toMap()
        Grouped(unify(items, ItemKind.MENU, order), unify(items, ItemKind.OPTION, order))
    }.flowOn(Dispatchers.Default)

    val ui: StateFlow<StoreDetailUi> = combine(
        combine(stores.observe(storeId), platformStoresFlow, sync.loadStates, stores.observeStores()) { a, b, c, d -> Quad(a, b, c, d) },
        grouped,
        query,
        filter,
    ) { (store, platformStores, states, all), g, q, f ->
        val linkedCount = platformStores.size
        fun select(list: List<UnifiedItem>) = list.filter { item ->
            Hangul.matches(item.name, q) && when (f) {
                ItemFilter.ALL -> true
                ItemFilter.SOLD_OUT -> item.anySoldOut
                ItemFilter.HIDDEN -> item.anyHidden
                ItemFilter.ON_SALE -> !item.anySoldOut && !item.anyHidden
                ItemFilter.PARTIAL -> item.entries.map { it.platformStoreId }.distinct().size < linkedCount
            }
        }
        StoreDetailUi(
            store = store,
            platformStores = platformStores.sortedBy { it.platform.ordinal }
                .map { PlatformStoreStatus(it, states[it.id] ?: LoadState.Idle) },
            menus = select(g.menus),
            options = select(g.options),
            menuTotal = g.menus.size,
            optionTotal = g.options.size,
            allStores = all,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StoreDetailUi())

    fun refresh() = sync.refreshStore(storeId)

    fun moveToStore(platformStoreId: Long, targetStoreId: Long) = sync.moveToStore(platformStoreId, targetStoreId)
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
