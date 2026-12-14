package io.github.comenia.som.data

import androidx.room.withTransaction
import io.github.comenia.som.data.db.AppDatabase
import io.github.comenia.som.data.db.StoreDao
import io.github.comenia.som.data.db.StoreEntity
import kotlinx.coroutines.flow.Flow

class StoreRepository(private val db: AppDatabase) {
    private val dao: StoreDao = db.storeDao()
    fun observeStores(): Flow<List<StoreEntity>> = dao.observeAll()

    suspend fun add(name: String) =
        dao.insert(StoreEntity(name = name, createdAt = System.currentTimeMillis()))

    suspend fun rename(id: Long, name: String) = dao.rename(id, name)

    suspend fun setHidden(id: Long, hidden: Boolean) = dao.setHidden(id, hidden)

    /** 통합 매장을 지운다. 연결돼 있던 플랫폼 매장은 연결만 풀린다. */
    suspend fun delete(id: Long) = db.withTransaction {
        db.platformStoreDao().unlinkStore(id)
        dao.delete(id)
    }

    fun observe(id: Long) = dao.observe(id)
}
