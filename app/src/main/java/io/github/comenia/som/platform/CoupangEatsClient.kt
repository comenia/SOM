package io.github.comenia.som.platform

import android.net.Uri
import io.github.comenia.som.data.ItemKind
import io.github.comenia.som.data.Platform
import io.github.comenia.som.web.WebRequestException
import io.github.comenia.som.web.WebSession
import org.json.JSONArray
import org.json.JSONObject
import io.github.comenia.som.data.db.PlatformItemEntity

/**
 * 쿠팡이츠 (사장님 포털). 자세한 분석: docs/platforms/coupangeats.md
 *
 * store.coupangeats.com 페이지 안에서 같은 출처 XHR 로 호출한다.
 * 상태값은 하나: ON_SALE(판매중) / SOLD_OUT_TODAY(오늘 품절) / NOT_EXPOSE(숨김)
 */
object CoupangEatsClient : PlatformClient {
    override val platform = Platform.COUPANG_EATS
    override val homeUrl = "https://store.coupangeats.com/merchant/management"
    private const val BASE = "https://store.coupangeats.com"
    private val headers = mapOf("X-Requested-With" to "XMLHttpRequest")

    override suspend fun isLoginPage(session: WebSession): Boolean =
        Uri.parse(session.currentUrl).path.orEmpty().contains("/merchant/login")

    override suspend fun isLoggedIn(session: WebSession): Boolean {
        if (session.currentHost != "store.coupangeats.com" || isLoginPage(session)) return false
        return try {
            val result = session.request("GET", "$BASE/api/v1/merchant/whoami", headers)
            result.ok && result.body.trimStart().startsWith("{")
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun fetchStores(session: WebSession): List<RemoteStore> {
        val json = session.request(
            "GET", "$BASE/api/v1/merchant/web/stores/list-by-pagination?pageSize=2000&pageNum=0", headers,
        ).json("매장 목록")
        val stores = json.optJSONObject("data")?.optJSONArray("data")
            ?: throw WebRequestException("매장 목록 형식이 바뀌었어요.")
        return (0 until stores.length()).map { i ->
            val store = stores.getJSONObject(i)
            RemoteStore(externalId = store.str("id"), name = store.str("name"))
        }
    }

    private fun JSONObject.statusSoldOut() = str("displayStatus") == "SOLD_OUT_TODAY"
    private fun JSONObject.statusHidden() = str("displayStatus") == "NOT_EXPOSE"

    override suspend fun fetchItems(session: WebSession, externalStoreId: String, extra: String): List<RemoteItem> {
        val items = ArrayList<RemoteItem>()

        val menuJson = session.request(
            "GET", "$BASE/api/v1/merchant/web/stores/$externalStoreId/all-menu-dishes", headers,
        ).json("메뉴 목록")
        val menus = menuJson.optJSONObject("data")?.optJSONArray("menus")
            ?: throw WebRequestException("메뉴 목록 형식이 바뀌었어요.")
        val seen = HashSet<String>()
        var order = 0
        for (m in 0 until menus.length()) {
            val menu = menus.getJSONObject(m)
            val dishes = menu.optJSONArray("dishes") ?: continue
            for (d in 0 until dishes.length()) {
                val dish = dishes.getJSONObject(d)
                val id = dish.str("dishId")
                if (id.isEmpty() || !seen.add(id)) continue
                items += RemoteItem(
                    kind = ItemKind.MENU,
                    externalId = id,
                    name = dish.str("dishName"),
                    groupName = menu.str("menuName"),
                    price = dish.optDouble("salePrice", 0.0).toInt(),
                    soldOut = dish.statusSoldOut(),
                    hidden = dish.statusHidden(),
                    locked = dish.optBoolean("forceNotExpose", false),
                    sortOrder = order++,
                )
            }
        }

        val optionJson = session.request(
            "GET", "$BASE/api/v1/merchant/web/stores/$externalStoreId/all-options?fetchDish=true", headers,
        ).json("옵션 목록")
        val groups = optionJson.optJSONArray("data") ?: throw WebRequestException("옵션 목록 형식이 바뀌었어요.")
        val seenOptions = HashSet<String>()
        order = 0
        for (g in 0 until groups.length()) {
            val group = groups.getJSONObject(g)
            val options = group.optJSONArray("optionItems") ?: continue
            for (o in 0 until options.length()) {
                val option = options.getJSONObject(o)
                val id = option.str("optionItemId")
                if (id.isEmpty() || !seenOptions.add(id)) continue
                items += RemoteItem(
                    kind = ItemKind.OPTION,
                    externalId = id,
                    name = option.str("optionItemName"),
                    groupName = group.str("optionName"),
                    price = option.optDouble("salePrice", 0.0).toInt(),
                    soldOut = option.statusSoldOut(),
                    hidden = option.statusHidden(),
                    locked = option.optBoolean("forceNotExpose", false),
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
        // 쿠팡은 품절과 숨김이 하나의 상태값이라, 다른 상태를 건드리지 않도록 조심한다.
        val status = when (action) {
            ItemAction.SOLD_OUT -> {
                if (item.hidden) return ChangeOutcome.Skipped("숨김 상태라 품절 처리 안 함 (쿠팡은 숨김과 품절을 같이 못 함)")
                "SOLD_OUT_TODAY"
            }
            ItemAction.RESTOCK -> "ON_SALE"
            ItemAction.HIDE -> "NOT_EXPOSE"
            ItemAction.SHOW -> "ON_SALE"
        }
        val (path, idKey) = if (item.kind == ItemKind.MENU) "dishes" to "dishId" else "option-items" to "optionItemId"
        val id: Any = item.externalId.toLongOrNull() ?: item.externalId
        val body = JSONArray().put(JSONObject().put(idKey, id).put("displayStatus", status)).toString()
        val json = session.request(
            "POST",
            "$BASE/api/v1/merchant/web/catalog/stores/${ctx.storeExternalId}/$path/update-status",
            headers + ("Content-Type" to "application/json"),
            body,
        ).json("${action.label} 처리")
        if (json.str("code") != "SUCCESS") {
            val error = json.optJSONObject("error")
            val reason = error?.str("message")?.ifEmpty { null } ?: json.str("error").ifEmpty { json.str("code") }
            return ChangeOutcome.Rejected(reason.ifEmpty { "쿠팡이츠가 처리를 거절했어요." })
        }
        return ChangeOutcome.Done
    }
}
