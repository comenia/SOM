package io.github.comenia.som.data

import androidx.room.withTransaction
import io.github.comenia.som.data.db.AccountSummary
import io.github.comenia.som.data.db.AppDatabase
import io.github.comenia.som.data.db.PlatformAccountDao
import io.github.comenia.som.data.db.PlatformAccountEntity
import io.github.comenia.som.security.CredentialCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map

/** 편집 화면에 보여줄 계정 정보. 비밀번호는 화면으로 다시 꺼내지 않는다. */
data class AccountForm(
    val platform: Platform,
    val alias: String,
    val loginId: String,
)

/**
 * 웹뷰 쿠키는 앱 전체가 함께 쓰므로 같은 플랫폼에 두 계정이 동시에 로그인할 수 없다.
 * 그래서 플랫폼마다 계정은 하나만 등록한다 (한 계정에 묶인 여러 매장은 모두 지원).
 */
class DuplicateAccountException : Exception("이 플랫폼은 이미 계정이 등록되어 있어요. 플랫폼마다 계정은 하나만 등록할 수 있어요.")

class AccountRepository(private val db: AppDatabase) {
    private val dao: PlatformAccountDao = db.platformAccountDao()

    fun observeAccounts(): Flow<List<AccountSummary>> = dao.observeSummaries()

    suspend fun getForm(id: Long): AccountForm? =
        dao.get(id)?.let { AccountForm(it.platform, it.alias, it.loginId) }

    /** 새 계정 저장. */
    suspend fun add(platform: Platform, alias: String, loginId: String, password: String) =
        withContext(Dispatchers.IO) {
            if (dao.countForPlatform(platform, exceptId = -1) > 0) throw DuplicateAccountException()
            dao.insert(
                PlatformAccountEntity(
                    platform = platform,
                    alias = alias,
                    loginId = loginId,
                    encryptedPassword = CredentialCipher.encrypt(password),
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }

    /** 기존 계정 수정. [newPassword] 가 비어 있으면 비밀번호는 그대로 둔다. */
    suspend fun update(id: Long, platform: Platform, alias: String, loginId: String, newPassword: String) =
        withContext(Dispatchers.IO) {
            if (dao.countForPlatform(platform, exceptId = id) > 0) throw DuplicateAccountException()
            dao.updateInfo(id, platform, alias, loginId)
            if (newPassword.isNotEmpty()) {
                dao.updatePassword(id, CredentialCipher.encrypt(newPassword))
            }
        }

    /** 계정과 그 계정에서 불러온 매장·메뉴를 모두 지운다. */
    /** 앱에서 뺀 플랫폼의 계정과 그 매장·메뉴를 지운다. */
    suspend fun deleteRemovedPlatforms() {
        Platform.entries.filter { it.removed }.forEach { p ->
            dao.idsForPlatform(p).forEach { delete(it) }
        }
    }

    suspend fun delete(id: Long) = db.withTransaction {
        db.platformItemDao().deleteForAccount(id)
        db.itemLinkDao().deleteForAccount(id)
        db.platformStoreDao().deleteForAccount(id)
        dao.delete(id)
    }

    /** 자동 로그인할 때만 사용한다 (이후 단계). */
    suspend fun decryptPassword(id: Long): String? = withContext(Dispatchers.IO) {
        dao.get(id)?.let { CredentialCipher.decrypt(it.encryptedPassword) }
    }

    /** 모든 플랫폼 매장 (계정별 로그인 상태 표시용) */
    fun observePlatformStores() = db.platformStoreDao().observeAll()

    /** 계정 id → 연결된 플랫폼 매장 수 */
    fun observeStoreCounts(): kotlinx.coroutines.flow.Flow<Map<Long, Int>> =
        db.platformStoreDao().observeAll().map { list -> list.groupingBy { it.accountId }.eachCount() }
}
