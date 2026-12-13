package io.github.comenia.som.web

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 계정별 웹뷰를 앱이 살아있는 동안 하나씩 유지한다. */
class WebSessionManager(private val appContext: Context) {
    private val sessions = HashMap<Long, WebSession>()
    private val locks = HashMap<Long, Mutex>()

    suspend fun get(accountId: Long): WebSession = withContext(Dispatchers.Main) {
        sessions.getOrPut(accountId) { WebSession(appContext) }
    }

    /** 같은 계정에 대한 작업(로그인, 불러오기)이 동시에 돌지 않게 한다. */
    fun lock(accountId: Long): Mutex = synchronized(locks) { locks.getOrPut(accountId) { Mutex() } }

    suspend fun remove(accountId: Long) = withContext(Dispatchers.Main) {
        sessions.remove(accountId)?.let {
            it.detachFromParent()
            it.webView.destroy()
        }
    }
}
