package io.github.comenia.som.data

import io.github.comenia.som.data.db.StoreDao
import io.github.comenia.som.data.db.StoreEntity
import kotlinx.coroutines.flow.Flow

class StoreRepository(private val dao: StoreDao) {
    fun observeStores(): Flow<List<StoreEntity>> = dao.observeAll()

    suspend fun add(name: String) =
        dao.insert(StoreEntity(name = name, createdAt = System.currentTimeMillis()))

    suspend fun rename(id: Long, name: String) = dao.rename(id, name)

    suspend fun delete(id: Long) = dao.delete(id)
}
