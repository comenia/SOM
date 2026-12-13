package io.github.comenia.som.data

import io.github.comenia.som.data.db.AccountSummary
import io.github.comenia.som.data.db.PlatformAccountDao
import io.github.comenia.som.data.db.PlatformAccountEntity
import io.github.comenia.som.security.CredentialCipher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** 편집 화면에 보여줄 계정 정보. 비밀번호는 화면으로 다시 꺼내지 않는다. */
data class AccountForm(
    val platform: Platform,
    val alias: String,
    val loginId: String,
)

class DuplicateAccountException : Exception("같은 플랫폼에 같은 아이디가 이미 등록되어 있어요.")

class AccountRepository(private val dao: PlatformAccountDao) {

    fun observeAccounts(): Flow<List<AccountSummary>> = dao.observeSummaries()

    suspend fun getForm(id: Long): AccountForm? =
        dao.get(id)?.let { AccountForm(it.platform, it.alias, it.loginId) }

    /** 새 계정 저장. */
    suspend fun add(platform: Platform, alias: String, loginId: String, password: String) =
        withContext(Dispatchers.IO) {
            if (dao.countDuplicates(platform, loginId, exceptId = -1) > 0) throw DuplicateAccountException()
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
            if (dao.countDuplicates(platform, loginId, exceptId = id) > 0) throw DuplicateAccountException()
            dao.updateInfo(id, platform, alias, loginId)
            if (newPassword.isNotEmpty()) {
                dao.updatePassword(id, CredentialCipher.encrypt(newPassword))
            }
        }

    suspend fun delete(id: Long) = dao.delete(id)

    /** 자동 로그인할 때만 사용한다 (이후 단계). */
    suspend fun decryptPassword(id: Long): String? = withContext(Dispatchers.IO) {
        dao.get(id)?.let { CredentialCipher.decrypt(it.encryptedPassword) }
    }
}
