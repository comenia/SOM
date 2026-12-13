package io.github.comenia.som.ui.connect

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.comenia.som.sync.ConnectResult
import io.github.comenia.som.sync.SyncService
import io.github.comenia.som.web.WebSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

sealed interface ConnectUiState {
    data object Working : ConnectUiState
    data class Done(val result: ConnectResult) : ConnectUiState
}

class ConnectViewModel(
    private val sync: SyncService,
    private val accountId: Long,
) : ViewModel() {

    private val _state = MutableStateFlow<ConnectUiState>(ConnectUiState.Working)
    val state: StateFlow<ConnectUiState> = _state

    private val _session = MutableStateFlow<WebSession?>(null)
    val session: StateFlow<WebSession?> = _session

    private val _title = MutableStateFlow("플랫폼")
    val title: StateFlow<String> = _title

    val detail: StateFlow<String> = sync.connectDetail

    init {
        start()
    }

    fun start() {
        _state.value = ConnectUiState.Working
        viewModelScope.launch {
            sync.platformOf(accountId)?.let { _title.value = it.displayName }
            _session.value = sync.session(accountId)
            // 자동 로그인이 안 되면 사장님이 화면에서 직접 로그인할 때까지 최대 5분 기다린다
            val result = sync.connect(accountId, waitForUserMs = 5 * 60_000)
            _state.value = ConnectUiState.Done(result)
        }
    }
}
