package io.github.comenia.som.platform

import io.github.comenia.som.data.ItemKind
import io.github.comenia.som.data.Platform
import io.github.comenia.som.data.db.PlatformItemEntity
import io.github.comenia.som.web.WebRequestException
import io.github.comenia.som.web.WebSession
import org.json.JSONArray
import org.json.JSONObject

/**
 * 요기요 (사장님 사이트). 자세한 분석: docs/platforms/yogiyo.md
 *
 * ceo.yogiyo.co.kr 페이지 안에서 ceo-api.yogiyo.co.kr 로 쿠키를 실어(withCredentials) 호출한다.
 * 상태값은 하나: 판매중 / 하루품절(다음날 오전 5시 자동 해제) / 숨김(장기)
 */
object YogiyoClient : PlatformClient {
    override val platform = Platform.YOGIYO
    override val homeUrl = "https://ceo.yogiyo.co.kr/self-service-home/"
    override val renderDelayMs = 3_000L
    private const val API = "https://ceo-api.yogiyo.co.kr"
    private const val CATALOG = "$API/proxy/catalogyo/legacy"
    private const val PAGE_SIZE = 50
    private const val MAX_PAGES = 100
    private val jsonHeaders = mapOf("Content-Type" to "application/json")

    @Volatile private var problem: String? = null
    override val lastCheckProblem: String? get() = problem

    /** 화면 안에서 바뀌는 주소(SPA)는 웹뷰가 알려 주지 않으므로 페이지에서 직접 읽는다. */
    private suspend fun liveHost(session: WebSession): String =
        session.evaluate("location.host").trim('"').ifEmpty { session.currentHost }

    override suspend fun isLoginPage(session: WebSession): Boolean {
        if (!liveHost(session).endsWith("yogiyo.co.kr")) return false
        val passwordShown = session.evaluate(
            "(function(){var p=[].slice.call(document.querySelectorAll('input[type=password]'));" +
                "return p.some(function(e){return !!(e.offsetWidth||e.offsetHeight||e.getClientRects().length);});})()",
        ) == "true"
        if (!passwordShown) return false
        // 비밀번호 칸이 남아 있어도 이미 로그인됐으면 로그인 화면이 아니다
        return runCatching { vendors(session) }.isFailure
    }

    /**
     * 요기요 API 는 쿠키가 아니라 Bearer 토큰으로 인증한다. 사이트가 로그인 후 토큰을
     * 쿠키(EXT_ACCESS_TOKEN, .yogiyo.co.kr) 또는 localStorage 에 두므로 매번 페이지에서 읽어 붙인다.
     */
    private suspend fun auth(session: WebSession, extra: Map<String, String> = emptyMap()): Map<String, String> {
        val raw = session.evaluate(
            "(function(){var m=document.cookie.match(/(?:^|; )EXT_ACCESS_TOKEN=([^;]*)/);" +
                "var t=m?decodeURIComponent(m[1]):(localStorage.getItem('EXT_ACCESS_TOKEN')||'');return t;})()",
        )
        val token = raw.trim().removeSurrounding("\"").replace("\\\"", "")
        if (token.isEmpty() || token == "null") {
            problem = "로그인 토큰 없음"
            throw NotLoggedInException()
        }
        return extra + ("Authorization" to "Bearer $token")
    }

    private suspend fun vendors(session: WebSession): JSONArray {
        val result = session.request("GET", "$API/vendor/?is_contracted=1", auth(session))
        if (result.status == 401 || result.status == 403) {
            problem = "로그인 정보 확인 응답 ${result.status}"
            throw NotLoggedInException()
        }
        if (!result.ok) {
            problem = "매장 목록 응답 ${result.status}"
            throw WebRequestException("매장 목록 실패 (응답 코드 ${result.status})")
        }
        return try {
            JSONArray(result.body)
        } catch (e: Exception) {
            problem = "매장 목록 형식 오류"
            throw WebRequestException("매장 목록 형식이 바뀌었어요.")
        }
    }

    override suspend fun isLoggedIn(session: WebSession): Boolean {
        val host = liveHost(session)
        if (host != "ceo.yogiyo.co.kr") {
            problem = "요기요 사장님 화면이 아님 ($host)"
            return false
        }
        return try {
            vendors(session)
            problem = null
            true
        } catch (e: Exception) {
            if (problem == null) problem = e.message
            false
        }
    }

    override suspend fun fetchStores(session: WebSession): List<RemoteStore> {
        val list = vendors(session)
        return (0 until list.length()).map { i ->
            val vendor = list.getJSONObject(i)
            // extra: 모든 요청에 같이 보내야 하는 사업자번호
            RemoteStore(externalId = vendor.str("id"), name = vendor.str("name"), extra = vendor.str("company_number"))
        }.filter { it.externalId.isNotEmpty() }
    }

    /** cursor 로 다음 페이지를 이어 받는다. 빈 페이지가 오면 끝. */
    private suspend fun pages(session: WebSession, baseUrl: String, what: String, each: (JSONArray) -> Unit) {
        var cursor: String? = null
        val seenCursors = HashSet<String>()
        repeat(MAX_PAGES) {
            val url = baseUrl + (cursor?.let { "&cursor=" + android.net.Uri.encode(it) } ?: "")
            val json = session.request("GET", url, auth(session)).json(what)
            val data = json.optJSONArray("data") ?: throw WebRequestException("$what 형식이 바뀌었어요.")
            if (data.length() == 0) return
            each(data)
            val next = json.optJSONObject("page")?.str("cursor").orEmpty()
            if (next.isEmpty() || !seenCursors.add(next)) return
            cursor = next
        }
    }

    private fun JSONObject.untilLongterm() = str("invisible_until").startsWith("9999")

    override suspend fun fetchItems(session: WebSession, externalStoreId: String, extra: String): List<RemoteItem> {
        val cn = android.net.Uri.encode(extra)
        val items = ArrayList<RemoteItem>()

        val seenMenus = HashSet<String>()
        var order = 0
        pages(session, "$CATALOG/menu/$externalStoreId/invisible-list/?company_number=$cn&size=$PAGE_SIZE", "메뉴 목록") { data ->
            for (c in 0 until data.length()) {
                val category = data.getJSONObject(c)
                val products = category.optJSONArray("products") ?: continue
                for (p in 0 until products.length()) {
                    val product = products.getJSONObject(p)
                    val id = product.str("product_id")
                    if (id.isEmpty() || !seenMenus.add(id)) continue
                    val invisible = product.optBoolean("invisible", false)
                    val hidden = product.optBoolean("longterm_invisible", false) || (invisible && product.untilLongterm())
                    val soldOut = !hidden && (product.optBoolean("oneday_invisible", false) || invisible)
                    items += RemoteItem(
                        kind = ItemKind.MENU,
                        externalId = id,
                        name = product.str("name"),
                        groupName = category.str("product_category_name"),
                        price = product.optDouble("price", 0.0).toInt(),
                        soldOut = soldOut,
                        hidden = hidden,
                        locked = false,
                        sortOrder = order++,
                    )
                }
            }
        }

        val seenOptions = HashSet<String>()
        order = 0
        pages(session, "$CATALOG/options/$externalStoreId/?company_number=$cn&size=$PAGE_SIZE", "옵션 목록") { data ->
            for (g in 0 until data.length()) {
                val section = data.getJSONObject(g)
                val options = section.optJSONArray("options") ?: continue
                for (o in 0 until options.length()) {
                    val option = options.getJSONObject(o)
                    val id = option.str("option_id")
                    if (id.isEmpty() || !seenOptions.add(id)) continue
                    val invisible = option.optBoolean("invisible", false)
                    val hidden = invisible && option.untilLongterm()
                    items += RemoteItem(
                        kind = ItemKind.OPTION,
                        externalId = id,
                        name = option.str("name"),
                        groupName = section.str("name"),
                        price = option.optDouble("price", 0.0).toInt(),
                        soldOut = invisible && !hidden,
                        hidden = hidden,
                        locked = false,
                        sortOrder = order++,
                    )
                }
            }
        }
        return items
    }

    override suspend fun change(
        session: WebSession,
        ctx: ChangeContext,
        item: PlatformItemEntity,
        action: ItemAction,
    ): ChangeOutcome {
        // 요기요는 품절과 숨김이 하나의 상태값이라, 숨긴 항목을 품절로 바꾸면 숨김이 풀린다.
        if (action == ItemAction.SOLD_OUT && item.hidden) {
            return ChangeOutcome.Skipped("숨김 상태라 품절 처리 안 함 (요기요는 숨김과 품절을 같이 못 함)")
        }
        val vendor = ctx.storeExternalId
        val cn = ctx.extra
        return if (item.kind == ItemKind.MENU) {
            val body = JSONObject().put("company_number", cn)
            when (action) {
                ItemAction.SOLD_OUT -> body.put("invisible", true)
                ItemAction.HIDE -> body.put("longterm_invisible", true)
                ItemAction.RESTOCK, ItemAction.SHOW -> Unit // 사업자번호만 보내면 판매중
            }
            val json = session.request(
                "POST", "$CATALOG/menu/$vendor/${item.externalId}/", auth(session, jsonHeaders), body.toString(),
            ).json("${action.label} 처리")
            if (json.optString("success") != "true") {
                ChangeOutcome.Rejected(json.str("message").ifEmpty { "요기요가 처리를 거절했어요." })
            } else {
                ChangeOutcome.Done
            }
        } else {
            val body = JSONObject()
                .put("oneday_invisible", if (action == ItemAction.SOLD_OUT) "on" else "")
                .put("longterm_invisible", if (action == ItemAction.HIDE) "on" else "")
                .put("company_number", cn)
            val json = session.request(
                "PUT",
                "$CATALOG/ajax/flavors/ingredient/$vendor/${item.externalId}/invisible/",
                auth(session, jsonHeaders),
                body.toString(),
            ).json("${action.label} 처리")
            val expected = action == ItemAction.SOLD_OUT || action == ItemAction.HIDE
            if (json.has("invisible") && json.optBoolean("invisible") != expected) {
                ChangeOutcome.Rejected("요기요가 처리를 거절했어요.")
            } else {
                ChangeOutcome.Done
            }
        }
    }
}
