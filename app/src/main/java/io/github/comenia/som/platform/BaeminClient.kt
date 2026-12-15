package io.github.comenia.som.platform

import android.net.Uri
import io.github.comenia.som.data.ItemKind
import io.github.comenia.som.data.Platform
import io.github.comenia.som.web.WebRequestException
import io.github.comenia.som.web.WebSession
import io.github.comenia.som.data.db.PlatformItemEntity
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

/**
 * 배달의민족 (배민셀프서비스). 자세한 분석: docs/platforms/baemin.md
 *
 * self.baemin.com 페이지 안에서 XHR 을 보내면 페이지 스크립트가 서명 헤더(x-e-request)를 붙여 준다.
 * service-channel 헤더는 직접 붙여야 한다. PC 화면은 SELF_SERVICE_PC, 모바일 화면은 SELF_SERVICE_MOBILE 을
 * 쓰므로 둘 다 시도해 보고 통하는 값을 기억한다.
 */
object BaeminClient : PlatformClient {
    override val platform = Platform.BAEMIN
    override val homeUrl = "https://self.baemin.com/"
    private const val API = "https://self-api.baemin.com"
    private val channels = listOf("SELF_SERVICE_PC", "SELF_SERVICE_MOBILE")
    @Volatile private var channel = channels.first()
    private val headers: Map<String, String> get() = mapOf("service-channel" to channel)

    @Volatile private var problem: String? = null
    override val lastCheckProblem: String? get() = problem

    override suspend fun isLoginPage(session: WebSession): Boolean =
        Uri.parse(session.currentUrl).host == "biz-member.baemin.com"

    /** 로그인 후 biz-member 의 본인인증 안내 화면 → "다음에 할게요" */
    override val skipButtonTexts = listOf("다음에 할게요")

    /** 로그인 정보 확인. 403 이면 다른 service-channel 값으로 한 번 더 시도한다. */
    private suspend fun ownerNumber(session: WebSession): String {
        val order = listOf(channel) + channels.filter { it != channel }
        var last: io.github.comenia.som.web.HttpResult? = null
        for (c in order) {
            val result = session.request("GET", "$API/v1/session/profile", mapOf("service-channel" to c))
            last = result
            if (result.ok) {
                channel = c
                return result.json("로그인 정보 확인").str("shopOwnerNumber").ifEmpty {
                    problem = "로그인 정보에 사장님 번호가 없음"
                    throw NotLoggedInException()
                }
            }
            if (result.status != 403) break
        }
        problem = "로그인 정보 확인 응답 ${last?.status} ${last?.body?.take(80).orEmpty()}"
        return last!!.json("로그인 정보 확인").str("shopOwnerNumber").ifEmpty { throw NotLoggedInException() }
    }

    override suspend fun isLoggedIn(session: WebSession): Boolean {
        if (session.currentHost != "self.baemin.com") {
            problem = "배민셀프서비스 화면이 아님 (${session.currentHost})"
            return false
        }
        return try {
            ownerNumber(session).isNotEmpty().also { if (it) problem = null }
        } catch (e: Exception) {
            if (problem == null) problem = e.message
            false
        }
    }

    override suspend fun fetchStores(session: WebSession): List<RemoteStore> {
        val owner = ownerNumber(session)
        val json = session.request("GET", "$API/v1/menu-sys/core/v1/shop-owners/$owner/shops", headers)
            .json("매장 목록")
        val shops = json.optJSONObject("data")?.optJSONArray("shops")
            ?: throw WebRequestException("매장 목록 형식이 바뀌었어요.")
        return (0 until shops.length()).map { i ->
            val shop = shops.getJSONObject(i)
            RemoteStore(
                externalId = shop.str("shopId"),
                name = shop.str("shopName"),
                extra = shop.str("useMenupanId"),
            )
        }
    }

    override suspend fun fetchItems(session: WebSession, externalStoreId: String, extra: String): List<RemoteItem> {
        val shopId = externalStoreId
        val items = ArrayList<RemoteItem>()

        // 메뉴
        val menuJson = session.request(
            "GET", "$API/v1/menu-sys/smartmenu/v3/shops/$shopId/menupans/$extra/new", headers,
        ).json("메뉴 목록")
        val data = menuJson.optJSONObject("data") ?: throw WebRequestException("메뉴 목록 형식이 바뀌었어요.")
        val soldOutIds = HashSet<String>()
        data.optJSONArray("menuSoldOuts")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                if (o.optBoolean("isSoldOut")) soldOutIds += o.str("menuId")
            }
        }
        val groups = data.optJSONArray("menuGroups") ?: throw WebRequestException("메뉴 목록 형식이 바뀌었어요.")
        val seen = HashSet<String>()
        var order = 0
        for (g in 0 until groups.length()) {
            val group = groups.getJSONObject(g)
            val menus = group.optJSONArray("menus") ?: continue
            for (m in 0 until menus.length()) {
                val entry = menus.getJSONObject(m)
                val menu = entry.optJSONObject("menu") ?: continue
                val id = menu.str("menuId")
                if (id.isEmpty() || !seen.add(id)) continue
                val price = entry.optJSONObject("menuPriceInfo")?.optJSONArray("menuPriceInfos")
                    ?.optJSONObject(0)?.optInt("menuPrice") ?: 0
                items += RemoteItem(
                    kind = ItemKind.MENU,
                    externalId = id,
                    name = menu.str("menuName"),
                    groupName = group.str("menuGroupName"),
                    price = price,
                    soldOut = id in soldOutIds,
                    hidden = !menu.optBoolean("displayYn", true),
                    locked = menu.optBoolean("restrictDisplayYn", false),
                    sortOrder = order++,
                )
            }
        }

        // 옵션
        val optionJson = session.request(
            "GET", "$API/v1/menu-sys/smartmenu/v2/shops/$shopId/option-groups", headers,
        ).json("옵션 목록")
        val optionGroups = optionJson.optJSONObject("data")?.optJSONArray("optionGroups")
            ?: throw WebRequestException("옵션 목록 형식이 바뀌었어요.")
        val seenOptions = HashSet<String>()
        order = 0
        for (g in 0 until optionGroups.length()) {
            val group = optionGroups.getJSONObject(g)
            val options = group.optJSONArray("options") ?: continue
            for (o in 0 until options.length()) {
                val option = options.getJSONObject(o)
                val id = option.str("id")
                if (id.isEmpty() || !seenOptions.add(id)) continue
                items += RemoteItem(
                    kind = ItemKind.OPTION,
                    externalId = id,
                    name = option.str("name"),
                    groupName = group.str("name"),
                    price = option.optInt("price"),
                    soldOut = !option.isNull("restockedAt"),
                    hidden = !option.optBoolean("displayYn", true),
                    locked = false,
                    sortOrder = order++,
                )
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
        val target = if (item.kind == ItemKind.MENU) "menus" else "options"
        val op = when (action) {
            ItemAction.SOLD_OUT -> "soldout-on"
            ItemAction.RESTOCK -> "soldout-off"
            ItemAction.HIDE -> "display-off"
            ItemAction.SHOW -> "display-on"
        }
        // 옵션 품절은 재입고 날짜(다음날)를 줘야 "오늘만 품절"이 된다. 메뉴는 자동으로 다음날 10시 해제.
        val query = if (item.kind == ItemKind.OPTION && action == ItemAction.SOLD_OUT) {
            "?restockedAt=" + LocalDate.now(ZoneId.of("Asia/Seoul")).plusDays(1)
        } else {
            ""
        }
        val id = item.externalId.toLongOrNull()?.toString() ?: JSONObject.quote(item.externalId)
        val url = "$API/v1/menu-sys/smartmenu/v3/shops/${ctx.storeExternalId}/$target/$op$query"
        val json = session.request("PUT", url, headers + ("Content-Type" to "application/json"), "[$id]")
            .json("${action.label} 처리")
        val data = json.optJSONObject("data") ?: throw WebRequestException("${action.label} 처리 응답 형식이 바뀌었어요.")
        data.optJSONArray("fail")?.takeIf { it.length() > 0 }?.let { fail ->
            val first = fail.optJSONObject(0)
            val reason = first?.str("reasonMessage")?.ifEmpty { first.str("reason") }.orEmpty()
            return ChangeOutcome.Rejected(reason.ifEmpty { "배민이 처리를 거절했어요." })
        }
        if ((data.optJSONArray("ignore")?.length() ?: 0) > 0) return ChangeOutcome.Skipped("이미 처리되어 있음")
        return ChangeOutcome.Done
    }
}
