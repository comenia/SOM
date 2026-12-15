package io.github.comenia.som

import android.app.Application
import io.github.comenia.som.data.AccountRepository
import io.github.comenia.som.data.BackupManager
import io.github.comenia.som.data.StoreRepository
import io.github.comenia.som.data.db.AppDatabase
import io.github.comenia.som.sync.ProcessService
import io.github.comenia.som.sync.SyncService
import io.github.comenia.som.web.WebSessionManager

/** 앱 전체에서 하나씩만 쓰는 객체를 보관한다. */
class SomApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        io.github.comenia.som.data.LoginPrefs.init(this)
    }

    val database by lazy { AppDatabase.create(this) }
    val accountRepository by lazy { AccountRepository(database) }
    val storeRepository by lazy { StoreRepository(database) }
    val webSessions by lazy { WebSessionManager(this) }
    val backupManager by lazy { BackupManager(this, database) }
    val syncService by lazy { SyncService(database, accountRepository, webSessions, backupManager) }
    val processService by lazy { ProcessService(this, database, webSessions, syncService) }
}
