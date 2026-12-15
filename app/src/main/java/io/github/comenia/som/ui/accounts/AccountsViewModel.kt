package io.github.comenia.som.ui.accounts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.comenia.som.data.AccountForm
import io.github.comenia.som.data.AccountRepository
import io.github.comenia.som.data.DuplicateAccountException
import io.github.comenia.som.data.Platform
import io.github.comenia.som.data.db.AccountSummary
import io.github.comenia.som.sync.LoadState
import io.github.comenia.som.sync.SyncService
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 계정 관리 화면의 로그인 상태 (매장 화면의 로그인 확인 결과와 같은 값) */
enum class AccountStatus { CHECKING, NEEDS_LOGIN, OK }

class AccountsViewModel(
    private val repository: AccountRepository,
    sync: SyncService,
) : ViewModel() {

    /** 계정 id → 로그인 상태. 아직 확인한 적 없는 계정은 없음(연결된 매장 수로 표시). */
    val statuses: StateFlow<Map<Long, AccountStatus>> =
        combine(repository.observePlatformStores(), sync.loadStates) { stores, states ->
            stores.groupBy { it.accountId }.mapNotNull { (accountId, list) ->
                val s = list.mapNotNull { states[it.id] }
                val status = when {
                    s.any { it is LoadState.Failed && it.needsLogin } -> AccountStatus.NEEDS_LOGIN
                    s.any { it == LoadState.Loading || it == LoadState.Checking } -> AccountStatus.CHECKING
                    s.any { it == LoadState.LoggedIn || it is LoadState.Done } -> AccountStatus.OK
                    else -> null
                }
                status?.let { accountId to it }
            }.toMap()
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())


    val accounts: StateFlow<List<AccountSummary>> = repository.observeAccounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 계정 id → 연결된 플랫폼 매장 수 */
    val storeCounts: StateFlow<Map<Long, Int>> = repository.observeStoreCounts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    suspend fun load(id: Long): AccountForm? = repository.getForm(id)

    /**
     * 저장. 성공하면 null, 실패하면 사용자에게 보여줄 메시지를 [onDone] 으로 넘긴다.
     * [id] 가 null 이면 새 계정.
     */
    fun save(
        id: Long?,
        platform: Platform,
        alias: String,
        loginId: String,
        password: String,
        onDone: (error: String?) -> Unit,
    ) {
        val trimmedId = loginId.trim()
        val error = when {
            trimmedId.isEmpty() -> "아이디를 입력해 주세요."
            id == null && password.isEmpty() -> "비밀번호를 입력해 주세요."
            else -> null
        }
        if (error != null) {
            onDone(error)
            return
        }
        viewModelScope.launch {
            try {
                if (id == null) {
                    repository.add(platform, alias.trim(), trimmedId, password)
                } else {
                    repository.update(id, platform, alias.trim(), trimmedId, password)
                }
                onDone(null)
            } catch (e: DuplicateAccountException) {
                onDone(e.message)
            } catch (e: Exception) {
                onDone("저장하지 못했어요: ${e.message}")
            }
        }
    }

    fun delete(id: Long) = viewModelScope.launch { repository.delete(id) }
}
