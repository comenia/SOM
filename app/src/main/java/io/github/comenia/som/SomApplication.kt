package io.github.comenia.som

import android.app.Application
import io.github.comenia.som.data.AccountRepository
import io.github.comenia.som.data.StoreRepository
import io.github.comenia.som.data.db.AppDatabase

/** 앱 전체에서 하나씩만 쓰는 객체를 보관한다. */
class SomApplication : Application() {
    val database by lazy { AppDatabase.create(this) }
    val accountRepository by lazy { AccountRepository(database.platformAccountDao()) }
    val storeRepository by lazy { StoreRepository(database.storeDao()) }
}
