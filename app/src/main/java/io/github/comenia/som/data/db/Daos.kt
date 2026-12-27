package io.github.comenia.som.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import io.github.comenia.som.data.Platform
import kotlinx.coroutines.flow.Flow

/** 목록 화면용: 암호화된 비밀번호는 읽지 않는다. */
data class AccountSummary(
    val id: Long,
    val platform: Platform,
    val alias: String,
    val loginId: String,
)

/** 첫 화면 매장 카드용: 플랫폼 매장별 품목·품절·숨김 개수 */
data class StorePlatformCount(
    val storeId: Long,
    val platform: Platform,
    val soldOut: Int,
    val hidden: Int,
    val total: Int,
)

@Dao
interface PlatformAccountDao {
    @Query("SELECT id, platform, alias, login_id AS loginId FROM platform_account ORDER BY platform, created_at")
    fun observeSummaries(): Flow<List<AccountSummary>>

    @Query("SELECT * FROM platform_account WHERE id = :id")
    suspend fun get(id: Long): PlatformAccountEntity?

    @Query("SELECT id FROM platform_account WHERE platform = :platform")
    suspend fun idsForPlatform(platform: Platform): List<Long>

    @Query("SELECT COUNT(*) FROM platform_account WHERE platform = :platform AND id != :exceptId")
    suspend fun countForPlatform(platform: Platform, exceptId: Long): Int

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

    @Query("SELECT * FROM store ORDER BY name COLLATE NOCASE")
    suspend fun getAll(): List<StoreEntity>

    @Query("SELECT * FROM store WHERE id = :id")
    fun observe(id: Long): Flow<StoreEntity?>

    @Insert
    suspend fun insert(entity: StoreEntity): Long

    @Query("UPDATE store SET name = :name WHERE id = :id")
    suspend fun rename(id: Long, name: String)

    @Query("UPDATE store SET hidden = :hidden WHERE id = :id")
    suspend fun setHidden(id: Long, hidden: Boolean)

    @Query("DELETE FROM store WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface PlatformStoreDao {
    @Query(
        "SELECT ps.store_id AS storeId, ps.platform AS platform, " +
            "COALESCE(SUM(pi.sold_out), 0) AS soldOut, COALESCE(SUM(pi.hidden), 0) AS hidden, COUNT(pi.id) AS total " +
            "FROM platform_store ps LEFT JOIN platform_item pi ON pi.platform_store_id = ps.id " +
            "WHERE ps.store_id IS NOT NULL GROUP BY ps.id",
    )
    fun observeStoreCounts(): Flow<List<StorePlatformCount>>

    @Query("SELECT * FROM platform_store")
    suspend fun getAll(): List<PlatformStoreEntity>

    @Query("SELECT * FROM platform_store WHERE account_id = :accountId")
    suspend fun forAccount(accountId: Long): List<PlatformStoreEntity>

    @Query("SELECT * FROM platform_store WHERE store_id = :storeId ORDER BY platform")
    fun observeForStore(storeId: Long): Flow<List<PlatformStoreEntity>>

    @Query("SELECT * FROM platform_store WHERE store_id = :storeId ORDER BY platform")
    suspend fun forStore(storeId: Long): List<PlatformStoreEntity>

    @Query("SELECT * FROM platform_store ORDER BY platform, name")
    fun observeAll(): Flow<List<PlatformStoreEntity>>

    @Insert
    suspend fun insert(entity: PlatformStoreEntity): Long

    @Query("UPDATE platform_store SET name = :name, extra = :extra WHERE id = :id")
    suspend fun updateInfo(id: Long, name: String, extra: String)

    @Query("UPDATE platform_store SET store_id = :storeId WHERE id = :id")
    suspend fun link(id: Long, storeId: Long?)

    @Query("UPDATE platform_store SET items_loaded_at = :time WHERE id = :id")
    suspend fun setItemsLoadedAt(id: Long, time: Long)

    @Query("UPDATE platform_store SET store_id = NULL WHERE store_id = :storeId")
    suspend fun unlinkStore(storeId: Long)

    @Query("DELETE FROM platform_store WHERE id IN (:ids)")
    suspend fun deleteIds(ids: List<Long>)

    @Query("DELETE FROM platform_store WHERE account_id = :accountId")
    suspend fun deleteForAccount(accountId: Long)
}

@Dao
interface PlatformItemDao {
    @Query(
        "SELECT * FROM platform_item WHERE platform_store_id IN " +
            "(SELECT id FROM platform_store WHERE store_id = :storeId)",
    )
    fun observeForStore(storeId: Long): Flow<List<PlatformItemEntity>>

    @Query("SELECT * FROM platform_item WHERE platform_store_id = :platformStoreId")
    suspend fun forPlatformStore(platformStoreId: Long): List<PlatformItemEntity>

    @Insert
    suspend fun insertAll(items: List<PlatformItemEntity>)

    @Query("DELETE FROM platform_item WHERE platform_store_id = :platformStoreId")
    suspend fun deleteForPlatformStore(platformStoreId: Long)

    @Query("DELETE FROM platform_item WHERE platform_store_id IN (SELECT id FROM platform_store WHERE account_id = :accountId)")
    suspend fun deleteForAccount(accountId: Long)

    @Query("DELETE FROM platform_item WHERE platform_store_id IN (:platformStoreIds)")
    suspend fun deleteForPlatformStores(platformStoreIds: List<Long>)

    /** 한 매장의 항목을 통째로 교체한다. */
    @Transaction
    suspend fun replace(platformStoreId: Long, items: List<PlatformItemEntity>) {
        deleteForPlatformStore(platformStoreId)
        insertAll(items)
    }
}

@Dao
interface ItemLinkDao {
    @Query("SELECT * FROM item_link")
    suspend fun getAll(): List<ItemLinkEntity>

    @Query(
        "SELECT * FROM item_link WHERE platform_store_id IN " +
            "(SELECT id FROM platform_store WHERE store_id = :storeId)",
    )
    fun observeForStore(storeId: Long): Flow<List<ItemLinkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(links: List<ItemLinkEntity>)

    @Query("DELETE FROM item_link WHERE platform_store_id IN (SELECT id FROM platform_store WHERE account_id = :accountId)")
    suspend fun deleteForAccount(accountId: Long)

    @Query("DELETE FROM item_link WHERE platform_store_id IN (:platformStoreIds)")
    suspend fun deleteForPlatformStores(platformStoreIds: List<Long>)
}
