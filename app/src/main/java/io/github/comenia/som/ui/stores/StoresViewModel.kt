package io.github.comenia.som.ui.stores

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.comenia.som.BuildConfig
import io.github.comenia.som.data.BackupManager
import io.github.comenia.som.data.StoreRepository
import io.github.comenia.som.data.db.StoreEntity
import io.github.comenia.som.data.db.AppDatabase
import io.github.comenia.som.data.db.StorePlatformCount
import kotlinx.coroutines.flow.map
import io.github.comenia.som.update.ReleaseInfo
import io.github.comenia.som.update.UpdateChecker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StoresViewModel(
    private val repository: StoreRepository,
    private val backup: BackupManager,
    db: AppDatabase,
) : ViewModel() {

    val stores: StateFlow<List<StoreEntity>> = repository.observeStores()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 매장 id → 플랫폼별 개수 (배민 → 쿠팡 → … 순) */
    val counts: StateFlow<Map<Long, List<StorePlatformCount>>> = db.platformStoreDao().observeStoreCounts()
        .map { list -> list.sortedBy { it.platform.ordinal }.groupBy { it.storeId } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** 화면 아래에 잠깐 보여 줄 안내 */
    val message = MutableStateFlow<String?>(null)

    /** 새 버전 안내 (null 이면 안 보임) */
    val update = MutableStateFlow<ReleaseInfo?>(null)

    fun add(name: String) = viewModelScope.launch { repository.add(name.trim()) }

    fun rename(id: Long, name: String) = viewModelScope.launch { repository.rename(id, name.trim()) }

    fun setHidden(id: Long, hidden: Boolean) = viewModelScope.launch {
        repository.setHidden(id, hidden)
        message.value = if (hidden) "매장을 숨겼어요. 목록 맨 아래 '숨긴 매장 보기'에서 다시 꺼낼 수 있어요." else "매장을 다시 보이게 했어요."
    }

    fun delete(id: Long) = viewModelScope.launch { repository.delete(id) }

    fun exportBackup(resolver: ContentResolver, uri: Uri) = viewModelScope.launch {
        message.value = try {
            resolver.openOutputStream(uri, "wt")!!.use { backup.export(it, BuildConfig.VERSION_NAME) }
            "백업 파일을 저장했어요. (로그인 정보는 들어 있지 않아요)"
        } catch (e: Exception) {
            "백업 저장 실패: ${e.message}"
        }
    }

    fun importBackup(resolver: ContentResolver, uri: Uri) = viewModelScope.launch {
        message.value = try {
            val r = resolver.openInputStream(uri)!!.use { backup.import(it) }
            buildString {
                append("백업을 가져왔어요. 매장 ${r.stores}개 추가, 플랫폼 매장 ${r.applied}개 적용")
                if (r.pending > 0) append(". 나머지 ${r.pending}개는 그 플랫폼 계정을 등록하고 '연결'하면 자동 적용돼요")
            }
        } catch (e: Exception) {
            "백업 가져오기 실패: ${e.message}"
        }
    }

    /** 새 버전 확인. [manual] 이면 결과를 항상 알려 준다. */
    fun checkUpdate(manual: Boolean) = viewModelScope.launch {
        val latest = UpdateChecker.latest()
        when {
            latest == null -> if (manual) message.value = "업데이트 확인에 실패했어요. 인터넷 연결을 확인해 주세요."
            UpdateChecker.isNewer(latest.version, BuildConfig.VERSION_NAME) -> update.value = latest
            manual -> message.value = "최신 버전이에요. (${BuildConfig.VERSION_NAME})"
        }
    }

    private var autoChecked = false

    /** 앱을 열 때 한 번 */
    fun checkUpdateOnce() {
        if (autoChecked) return
        autoChecked = true
        checkUpdate(manual = false)
    }
}
