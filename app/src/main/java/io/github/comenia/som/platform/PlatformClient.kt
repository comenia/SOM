package io.github.comenia.som.platform

import io.github.comenia.som.data.ItemKind
import io.github.comenia.som.data.Platform
import io.github.comenia.som.web.HttpResult
import io.github.comenia.som.web.WebRequestException
import io.github.comenia.som.web.WebSession
import org.json.JSONObject

data class RemoteStore(val externalId: String, val name: String, val extra: String = "")

data class RemoteItem(
    val kind: ItemKind,
    val externalId: String,
    val name: String,
    val groupName: String,
    val price: Int,
    val soldOut: Boolean,
    val hidden: Boolean,
    val locked: Boolean,
    val sortOrder: Int,
)

class NotLoggedInException : Exception("로그인이 필요해요.")

/** 플랫폼별 사장님 사이트 연동. */
interface PlatformClient {
    val platform: Platform

    /** 로그인 후 머무르는 사장님 사이트 첫 화면 */
    val homeUrl: String

    /** 지금 페이지가 로그인 화면인지 */
    fun isLoginPage(url: String): Boolean

    /** 현재 웹뷰가 로그인된 상태인지 (사장님 사이트 화면에 있을 때 호출) */
    suspend fun isLoggedIn(session: WebSession): Boolean

    suspend fun fetchStores(session: WebSession): List<RemoteStore>

    suspend fun fetchItems(session: WebSession, externalStoreId: String, extra: String): List<RemoteItem>

    companion object {
        fun of(platform: Platform): PlatformClient? = when (platform) {
            Platform.BAEMIN -> BaeminClient
            Platform.COUPANG_EATS -> CoupangEatsClient
            else -> null
        }
    }
}

/** 응답이 성공이 아니면 예외, 성공이면 JSON 으로 변환 */
internal fun HttpResult.json(what: String): JSONObject {
    if (status == 401 || status == 403) throw NotLoggedInException()
    if (!ok) throw WebRequestException("$what 실패 (응답 코드 $status)")
    return try {
        JSONObject(body)
    } catch (e: Exception) {
        throw WebRequestException("$what 실패 (응답 형식 오류)")
    }
}

internal fun JSONObject.str(key: String): String = if (isNull(key)) "" else optString(key)
