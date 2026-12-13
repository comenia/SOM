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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class PlatformStoreStatus(val store: PlatformStoreEntity, val state: LoadState)

data class StoreDetailUi(
    val store: StoreEntity? = null,
    val platformStores: List<PlatformStoreStatus> = emptyList(),
    /** platform_store.id → 정렬된 항목 */
    val menus: Map<Long, List<PlatformItemEntity>> = emptyMap(),
    val options: Map<Long, List<PlatformItemEntity>> = emptyMap(),
    val allStores: List<StoreEntity> = emptyList(),
)

/** 정렬: 품절 → 숨김 → 판매중, 같은 상태 안에서는 플랫폼 화면 순서 */
private val statusOrder = compareBy<PlatformItemEntity>(
    { if (it.soldOut) 0 else if (it.hidden) 1 else 2 },
    { it.sortOrder },
)

class StoreDetailViewModel(
    private val storeId: Long,
    stores: StoreRepository,
    db: AppDatabase,
    private val sync: SyncService,
) : ViewModel() {

    val ui: StateFlow<StoreDetailUi> = combine(
        stores.observe(storeId),
        db.platformStoreDao().observeForStore(storeId),
        db.platformItemDao().observeForStore(storeId),
        sync.loadStates,
        stores.observeStores(),
    ) { store, platformStores, items, states, all ->
        val byStore = items.groupBy { it.platformStoreId }
        StoreDetailUi(
            store = store,
            platformStores = platformStores.map { PlatformStoreStatus(it, states[it.id] ?: LoadState.Idle) },
            menus = byStore.mapValues { (_, list) -> list.filter { it.kind == ItemKind.MENU }.sortedWith(statusOrder) },
            options = byStore.mapValues { (_, list) -> list.filter { it.kind == ItemKind.OPTION }.sortedWith(statusOrder) },
            allStores = all,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StoreDetailUi())

    fun refresh() = sync.refreshStore(storeId)

    fun moveToStore(platformStoreId: Long, targetStoreId: Long) = sync.moveToStore(platformStoreId, targetStoreId)
}
