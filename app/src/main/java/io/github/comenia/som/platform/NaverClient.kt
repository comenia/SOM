package io.github.comenia.som.platform

import io.github.comenia.som.data.ItemKind
import io.github.comenia.som.data.Platform
import io.github.comenia.som.data.db.PlatformItemEntity
import io.github.comenia.som.web.WebRequestException
import io.github.comenia.som.web.WebSession
import org.json.JSONArray
import org.json.JSONObject

/**
 * 네이버 스마트플레이스 (주문 메뉴 관리). 자세한 분석: docs/platforms/naver.md
 *
 * - 매장 목록: new.smartplace.naver.com 페이지에서 같은 출처 API 로 읽는다.
 * - 메뉴: partner.booking.naver.com 의 매장 메뉴 화면을 열고, 그 페이지에 든 csrfToken 을 붙여
 *   api-partner.booking.naver.com 을 호출한다.
 * - 옵션은 메뉴마다 따로 있고 하나씩 숨길 수도 없어서 지원하지 않는다 (불러오지도 않음).
 */
object NaverClient : PlatformClient {
    override val platform = Platform.NAVER
    override val homeUrl = "https://new.smartplace.naver.com/"
    override val renderDelayMs = 3_000L
    private const val SMARTPLACE_HOST = "new.smartplace.naver.com"
    private const val PARTNER_HOST = "partner.booking.naver.com"
    private const val API = "https://api-partner.booking.naver.com"

    /** 네이버 예약/주문의 음식점(주문) 업종 */
    private const val RESTAURANT_TYPE = 6

    @Volatile private var problem: String? = null
    override val lastCheckProblem: String? get() = problem

    /**
     * 네이버는 자동 입력·키 입력 모두 2차 확인 후 로그인이 거절되어,
     * 아이디만 넣고(로그인 상태 유지 켬) 비밀번호는 사장님이 PC 화면에서 직접 입력한다.
     */
    override val autoFillPassword = false

    /** 휴대폰 화면(new-m.smartplace)으로 가면 API 가 달라서 PC 화면으로 연다 */
    override suspend fun prepare(session: WebSession) = session.useDesktopMode()

    /** 로그인 후 스마트플레이스로 돌아오는 네이버 로그인 주소 */
    private val loginUrl = "https://nid.naver.com/nidlogin.login?mode=form&url=" + android.net.Uri.encode(homeUrl)

    private suspend fun liveHost(session: WebSession): String =
        session.evaluate("location.host").trim('"').ifEmpty { session.currentHost }

    private suspend fun livePath(session: WebSession): String =
        session.evaluate("location.pathname").trim('"')

    /** 로그인 화면에 있다가 나온 뒤 아직 로그인 확인이 안 됨 */
    @Volatile private var afterLogin = false
    /** 로그인 직후 첫 확인 실패 시각 (0 = 아직 실패 없음) */
    @Volatile private var afterLoginFailSince = 0L

    /** 로그인 직후 이 시간 안에는 확인이 실패해도 로그인 화면을 다시 열지 않는다 (네이버가 넘어가는 중일 수 있음) */
    private const val AFTER_LOGIN_GRACE_MS = 10_000L

    override suspend fun isLoginPage(session: WebSession): Boolean =
        liveHost(session).let { it == "nid.naver.com" || it.endsWith(".nid.naver.com") }
            .also { if (it) { afterLogin = true; afterLoginFailSince = 0L } }

    // ───────── 로그인 확인 · 매장 목록 (스마트플레이스) ─────────

    private suspend fun businesses(session: WebSession): JSONArray {
        prepare(session)
        if (liveHost(session) != SMARTPLACE_HOST) {
            runCatching { session.load(homeUrl) }
            runCatching { session.waitUntilSettled(timeoutMs = 20_000) }
            if (isLoginPage(session)) throw NotLoggedInException()
        }
        val result = session.request(
            "GET",
            "https://$SMARTPLACE_HOST/api/refined-businesses",
            mapOf("Accept" to "application/json, text/plain, */*", "from-system" to "smartplace"),
        )
        if (result.status == 401 || result.status == 403) {
            problem = "매장 목록 응답 ${result.status}"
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
            throw NotLoggedInException()
        }
    }

    override suspend fun isLoggedIn(session: WebSession): Boolean {
        prepare(session)
        return try {
            when (liveHost(session)) {
                PARTNER_HOST -> csrf(session).isNotEmpty()
                // 휴대폰 화면 등 다른 스마트플레이스 화면이면 PC 화면에서 다시 확인한다
                else -> if (isLoginPage(session)) false else businesses(session).let { true }
            }.also { if (it) { problem = null; afterLogin = false } }
        } catch (e: NotLoggedInException) {
            // 로그인 안 된 스마트플레이스 첫 화면은 로그인 화면으로 보내지 않으므로 직접 연다.
            // 단, 방금 로그인했다면 첫 실패부터 10초 동안은 다시 확인만 한다.
            if (isLoginPage(session)) return false
            if (afterLogin) {
                val now = System.currentTimeMillis()
                if (afterLoginFailSince == 0L) afterLoginFailSince = now
                if (now - afterLoginFailSince < AFTER_LOGIN_GRACE_MS) {
                    problem = "로그인 직후 다시 확인 중 (${problem ?: "응답 대기"})".takeIf { problem?.startsWith("로그인 직후") != true } ?: problem
                    return false
                }
                afterLogin = false
            }
            runCatching { session.load(loginUrl) }
            runCatching { session.waitUntilSettled(timeoutMs = 15_000) }
            false
        } catch (e: Exception) {
            if (problem == null) problem = e.message
            false
        }
    }

    override suspend fun fetchStores(session: WebSession): List<RemoteStore> {
        val list = businesses(session)
        val stores = ArrayList<RemoteStore>()
        val seen = HashSet<String>()
        for (i in 0 until list.length()) {
            val place = list.getJSONObject(i)
            val bookings = place.optJSONArray("bookingBusinesses") ?: continue
            for (b in 0 until bookings.length()) {
                val booking = bookings.getJSONObject(b)
                if (booking.optInt("businessTypeId") != RESTAURANT_TYPE) continue
                val id = booking.str("bookingBusinessId").ifEmpty { booking.str("businessId") }
                if (id.isEmpty() || !seen.add(id)) continue
                val name = booking.str("serviceName").ifEmpty { booking.str("name") }
                stores += RemoteStore(externalId = id, name = name)
            }
        }
        return stores
    }

    // ───────── 메뉴 (파트너 사이트) ─────────

    /** 매장 메뉴 화면을 열어 둔다 (쿠키·csrfToken 이 그 페이지 기준). */
    private suspend fun openPartner(session: WebSession, businessId: String) {
        prepare(session)
        if (liveHost(session) == PARTNER_HOST && livePath(session).startsWith("/bizes/$businessId/")) return
        runCatching { session.load("https://$PARTNER_HOST/bizes/$businessId/options/groups") }
        runCatching { session.waitUntilSettled(timeoutMs = 20_000) }
        if (isLoginPage(session)) throw NotLoggedInException()
        if (liveHost(session) != PARTNER_HOST) {
            problem = "네이버 주문 관리 화면을 열지 못함 (${liveHost(session)})"
            throw NotLoggedInException()
        }
    }

    /** 파트너 페이지에 들어 있는 csrfToken. 없으면 페이지 HTML 을 다시 받아 찾는다. */
    private suspend fun csrf(session: WebSession): String {
        val fromPage = session.evaluate(
            "(function(){try{var q=(window.__QUERY_CACHE__||{}).queries||[];" +
                "for(var i=0;i<q.length;i++){var d=q[i].state&&q[i].state.data;if(d&&d.csrfToken)return d.csrfToken;}" +
                "}catch(e){}return '';})()",
        ).trim('"')
        if (fromPage.isNotEmpty() && fromPage != "null") return fromPage
        val html = session.request("GET", session.evaluate("location.href").trim('"'))
        val token = Regex("\"csrfToken\":\"([^\"]+)\"").find(html.body)?.groupValues?.get(1).orEmpty()
        if (token.isEmpty()) {
            problem = "로그인 토큰(csrfToken) 없음"
            throw NotLoggedInException()
        }
        return token
    }

    private suspend fun headers(session: WebSession) = mapOf(
        "Content-Type" to "application/json; charset=UTF-8",
        "X-Booking-Naver-Role" to "OWNER",
        "X-Csrf-Token" to csrf(session),
    )

    override suspend fun fetchItems(session: WebSession, externalStoreId: String, extra: String): List<RemoteItem> {
        openPartner(session, externalStoreId)
        val result = session.request(
            "GET",
            "$API/v3.1/businesses/$externalStoreId/option-categories?projections=option,language-resource&lang=ko",
            mapOf("Content-Type" to "application/json; charset=UTF-8", "X-Booking-Naver-Role" to "OWNER"),
        )
        if (result.status == 401 || result.status == 403) throw NotLoggedInException()
        if (!result.ok) throw WebRequestException("메뉴 목록 실패 (응답 코드 ${result.status})")
        val categories = try {
            JSONArray(result.body)
        } catch (e: Exception) {
            throw WebRequestException("메뉴 목록 형식이 바뀌었어요.")
        }
        val items = ArrayList<RemoteItem>()
        val seen = HashSet<String>()
        var order = 0
        for (c in 0 until categories.length()) {
            val category = categories.getJSONObject(c)
            if (category.optBoolean("isDeleted", false)) continue
            val options = category.optJSONArray("options") ?: continue
            for (o in 0 until options.length()) {
                val menu = options.getJSONObject(o)
                if (menu.optBoolean("isDeleted", false)) continue
                val id = menu.str("optionId")
                if (id.isEmpty() || !seen.add(id)) continue
                val brandHidden = !menu.optBoolean("isBrandImp", true)
                val brandSoldOut = menu.optBoolean("isBrandSoldOut", false) || menu.optBoolean("isBrandTodaySoldOut", false)
                val price = menu.optInt("price", 0).takeIf { it > 0 } ?: menu.optInt("brandPrice", 0)
                items += RemoteItem(
                    kind = ItemKind.MENU,
                    externalId = id,
                    name = menu.str("name"),
                    groupName = category.str("name"),
                    price = price,
                    soldOut = menu.optBoolean("isTodaySoldOut", false) || menu.optBoolean("isSoldOut", false) || brandSoldOut,
                    hidden = !menu.optBoolean("isImp", true) || brandHidden,
                    // 본사(브랜드)가 숨기거나 품절해 둔 메뉴는 매장에서 바꿀 수 없다
                    locked = brandHidden || brandSoldOut,
                    sortOrder = order++,
                )
                menuFlags["$externalStoreId:$id"] =
                    MenuFlags(menu.optBoolean("isTodaySoldOut", false), menu.optBoolean("isSoldOut", false))
                // 브랜드 번호는 처리할 때 주소에 필요하다
                menu.optLong("brandId", 0).takeIf { it > 0 }?.let { brandIds[externalStoreId] = it }
            }
        }
        return items
    }

    /** 매장 → 브랜드 번호 (프랜차이즈 매장의 메뉴 변경 주소에 들어간다) */
    private val brandIds = java.util.concurrent.ConcurrentHashMap<String, Long>()

    override suspend fun change(
        session: WebSession,
        ctx: ChangeContext,
        item: PlatformItemEntity,
        action: ItemAction,
    ): ChangeOutcome {
        if (item.kind == ItemKind.OPTION) return ChangeOutcome.Skipped("네이버는 옵션 품절·숨김 기능이 없어요")
        val business = ctx.storeExternalId
        openPartner(session, business)
        // 처리 시작 때 한 번 최신 상태를 읽는다 (품절/오늘품절 중 어느 것이 걸렸는지, 브랜드 번호)
        if (ctx.cache["naverFresh"] == null) {
            fetchItems(session, business, ctx.extra)
            ctx.cache["naverFresh"] = true
        }
        val brand = brandIds[business]
        val base = if (brand != null) "$API/v3.1/brands/$brand/businesses/$business" else "$API/v3.1/businesses/$business"
        val url = "$base/options/${item.externalId}"
        val flags = menuFlags["$business:${item.externalId}"]
        val bodies = when (action) {
            ItemAction.SOLD_OUT -> listOf(JSONObject().put("isTodaySoldOut", true))
            // 네이버: '품절'을 걸면 품절+오늘품절이 같이 켜지고 '품절'로 풀어야 한다.
            // '오늘품절'만 걸렸으면 오늘품절로 푼다.
            ItemAction.RESTOCK ->
                if (flags?.soldOut == true) listOf(JSONObject().put("isSoldOut", false))
                else listOf(JSONObject().put("isTodaySoldOut", false))
            ItemAction.HIDE -> listOf(JSONObject().put("isImp", false))
            ItemAction.SHOW -> listOf(JSONObject().put("isImp", true))
        }
        for (body in bodies) {
            val result = session.request("PATCH", url, headers(session), body.toString())
            if (result.status == 401) throw NotLoggedInException()
            if (result.ok) continue
            val detail = "응답 ${result.status} ${result.body.take(120)}".trim()
            if (result.status in 400..499) {
                val reason = runCatching { JSONObject(result.body) }.getOrNull()
                    ?.let { it.str("message").ifEmpty { it.str("errorMessage") } }
                return ChangeOutcome.Rejected(reason?.ifEmpty { null }?.let { "$it ($detail)" } ?: "네이버가 거절했어요 ($detail)")
            }
            throw WebRequestException("${action.label} 처리 실패 ($detail)")
        }
        return ChangeOutcome.Done
    }

    private data class MenuFlags(val todaySoldOut: Boolean, val soldOut: Boolean)

    /** "매장:메뉴" → 마지막으로 읽은 품절 상태 */
    private val menuFlags = java.util.concurrent.ConcurrentHashMap<String, MenuFlags>()
}
