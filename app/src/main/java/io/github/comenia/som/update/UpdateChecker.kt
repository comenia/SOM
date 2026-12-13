package io.github.comenia.som.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(val version: String, val pageUrl: String, val apkUrl: String?, val notes: String)

/** GitHub Releases 에서 새 버전이 있는지 확인한다. */
object UpdateChecker {
    private const val LATEST = "https://api.github.com/repos/comenia/SOM/releases/latest"

    /** 최신 Release. 확인 실패 시 null. */
    suspend fun latest(): ReleaseInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val conn = URL(LATEST).openConnection() as HttpURLConnection
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            try {
                if (conn.responseCode != 200) return@runCatching null
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val assets = json.optJSONArray("assets")
                var apk: String? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        if (a.optString("name").endsWith(".apk")) apk = a.optString("browser_download_url")
                    }
                }
                ReleaseInfo(
                    version = json.optString("tag_name").removePrefix("v"),
                    pageUrl = json.optString("html_url"),
                    apkUrl = apk,
                    notes = json.optString("body"),
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    /** [candidate] 가 [current] 보다 새 버전인지 (예: 0.10.0 > 0.9.0) */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = candidate.split('.', '-').map { it.toIntOrNull() ?: 0 }
        val b = current.split('.', '-').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
