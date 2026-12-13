package io.github.comenia.som.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import io.github.comenia.som.data.Platform
import kotlinx.coroutines.flow.Flow

/** 목록 화면용: 암호화된 비밀번호는 읽지 않는다. */
data class AccountSummary(
    val id: Long,
    val platform: Platform,
    val alias: String,
    val loginId: String,
)

@Dao
interface PlatformAccountDao {
    @Query("SELECT id, platform, alias, login_id AS loginId FROM platform_account ORDER BY platform, created_at")
    fun observeSummaries(): Flow<List<AccountSummary>>

    @Query("SELECT * FROM platform_account WHERE id = :id")
    suspend fun get(id: Long): PlatformAccountEntity?

    @Query("SELECT COUNT(*) FROM platform_account WHERE platform = :platform AND login_id = :loginId AND id != :exceptId")
    suspend fun countDuplicates(platform: Platform, loginId: String, exceptId: Long): Int

    @Insert
    suspend fun insert(entity: PlatformAccountEntity): Long

    @Query("UPDATE platform_account SET platform = :platform, alias = :alias, login_id = :loginId WHERE id = :id")
    suspend fun updateInfo(id: Long, platform: Platform, alias: String, loginId: String)

    @Query("UPDATE platform_account SET encrypted_password = :encryptedPassword WHERE id = :id")
    suspend fun updatePassword(id: Long, encryptedPassword: ByteArray)

    @Query("DELETE FROM platform_account WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface StoreDao {
    @Query("SELECT * FROM store ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<StoreEntity>>

    @Insert
    suspend fun insert(entity: StoreEntity): Long

    @Query("UPDATE store SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("DELETE FROM store WHERE id = :id")
    suspend fun delete(id: Long)
}
