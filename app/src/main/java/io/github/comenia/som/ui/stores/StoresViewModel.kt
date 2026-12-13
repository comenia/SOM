package io.github.comenia.som.ui.stores

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.comenia.som.data.StoreRepository
import io.github.comenia.som.data.db.StoreEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StoresViewModel(private val repository: StoreRepository) : ViewModel() {

    val stores: StateFlow<List<StoreEntity>> = repository.observeStores()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun add(name: String) = viewModelScope.launch { repository.add(name.trim()) }

    fun rename(id: Long, name: String) = viewModelScope.launch { repository.rename(id, name.trim()) }

    fun delete(id: Long) = viewModelScope.launch { repository.delete(id) }
}
