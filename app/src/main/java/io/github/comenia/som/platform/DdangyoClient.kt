package io.github.comenia.som.platform

import io.github.comenia.som.data.ItemKind
import io.github.comenia.som.data.Platform
import io.github.comenia.som.web.WebRequestException
import io.github.comenia.som.web.WebSession
import org.json.JSONArray
import org.json.JSONObject

/**
 * 땡겨요 (사장님 사이트). 자세한 분석: docs/platforms/ddangyo.md
 *
 * 로그인·관리 화면이 같은 주소(boss.ddangyo.com/)라서 화면 내용으로 로그인 여부를 판단한다.
 * 로그인에 보안문자가 있어 아이디/비밀번호만 자동 입력하고, 보안문자는 사장님이 직접 입력한다.
 */
object DdangyoClient : PlatformClient {
    override val platform = Platform.DDANGYO
    override val homeUrl = "https://boss.ddangyo.com/"
    override val renderDelayMs = 3_000L
    private const val BASE = "https://boss.ddangyo.com/o2o/shop"
    private val headers = mapOf("Content-Type" to "application/json; charset=\"UTF-8\"")

    override suspend fun isLoginPage(session: WebSession): Boolean =
        session.currentHost == "boss.ddangyo.com" && session.evaluate(
            "(function(){var p=[].slice.call(document.querySelectorAll('input[type=password]'));" +
                "return p.some(function(e){return !!(e.offsetWidth||e.offsetHeight||e.getClientRects().length);});})()",
        ) == "true"

    private suspend fun post(session: WebSession, path: String, body: String, what: String): JSONObject {
        val json = session.request("POST", "$BASE/$path", headers, body).json(what)
        val error = json.optJSONObject("dma_error")
        if (error != null && error.str("resultCode").let { it.isNotEmpty() && it != "000" }) {
            throw WebRequestException("$what 실패: ${error.str("resultMsg").ifEmpty { error.str("resultCode") }}")
        }
        return json
    }

    private data class Boss(val storeNo: String, val bizRegNo: String, val sotid: String, val loginId: String)

    private suspend fun boss(session: WebSession): Boss {
        val result = post(session, "cm/requestBossInfo", "", "로그인 정보 확인").optJSONObject("dma_result")
            ?: throw NotLoggedInException()
        val storeNo = result.str("rpsnt_patsto_no").ifEmpty { throw NotLoggedInException() }
        return Boss(storeNo, result.str("biz_reg_no"), result.str("sotid").ifEmpty { "0000" }, result.str("patsto_mbr_id"))
    }

    override suspend fun isLoggedIn(session: WebSession): Boolean {
        if (session.currentHost != "boss.ddangyo.com") return false
        return try {
            boss(session)
            true
        } catch (e: Exception) {
            false
        }
    }

    override suspend fun fetchStores(session: WebSession): List<RemoteStore> {
        val boss = boss(session)
        val body = JSONObject().put(
            "dma_para",
            JSONObject()
                .put("patsto_no", boss.storeNo)
                .put("biz_reg_no", boss.bizRegNo)
                .put("sotid", boss.sotid)
                .put("bizr_no", "")
                .put("mbr_id", ""),
        ).toString()
        val shops = post(session, "sh/requestQryShopInfo", body, "매장 목록").optJSONArray("dlt_shopInfo") ?: JSONArray()
        val stores = (0 until shops.length()).map { i ->
            val shop = shops.getJSONObject(i)
            // extra: 처리할 때 필요한 로그인 아이디(fin_chg_id)
            RemoteStore(externalId = shop.str("patsto_no"), name = shop.str("patsto_nm"), extra = boss.loginId)
        }.filter { it.externalId.isNotEmpty() }
        return stores.ifEmpty { listOf(RemoteStore(boss.storeNo, "땡겨요 매장 ${boss.storeNo}", boss.loginId)) }
    }

    private fun price(text: String): Int = text.filter { it.isDigit() }.toIntOrNull() ?: 0

    override suspend fun fetchItems(session: WebSession, externalStoreId: String, extra: String): List<RemoteItem> =
        run {
            val items = ArrayList<RemoteItem>()

            val menuBody = JSONObject().put(
                "dma_para",
                JSONObject()
                    .put("patsto_no", externalStoreId)
                    .put("menu_grp_id", "")
                    .put("menu_search", "")
                    .put("group_div_cd", 0)
                    .put("pos_div_cd", ""),
            ).toString()
            val menus = post(session, "me/requestChgMenuSoldOut", menuBody, "메뉴 목록").optJSONArray("dlt_menuSoldOut")
                ?: throw WebRequestException("메뉴 목록 형식이 바뀌었어요.")
            val seen = HashSet<String>()
            var order = 0
            for (i in 0 until menus.length()) {
                val m = menus.getJSONObject(i)
                val id = m.str("menu_id")
                if (id.isEmpty() || !seen.add(id)) continue
                items += RemoteItem(
                    kind = ItemKind.MENU,
                    externalId = id,
                    name = m.str("menu_nm"),
                    groupName = m.str("menu_grp_nm"),
                    price = price(m.str("menu_unitprc")),
                    soldOut = m.str("sldot_yn") == "1",
                    hidden = m.str("hide_yn") == "1",
                    locked = false,
                    sortOrder = order++,
                )
            }

            val optionBody = JSONObject().put(
                "dma_para",
                JSONObject()
                    .put("patsto_no", externalStoreId)
                    .put("optn_grp_id", "")
                    .put("optn_search", "")
                    .put("group_div_cd", 0)
                    .put("optn_grp_nm", "")
                    .put("ncsr_yn", "")
                    .put("min_optn_choice_cnt", "")
                    .put("max_optn_choice_cnt", "")
                    .put("all_optn_choice_cnt", ""),
            ).toString()
            val options = post(session, "me/requestChgSoldOutOpt", optionBody, "옵션 목록").optJSONArray("dlt_menuOption")
                ?: throw WebRequestException("옵션 목록 형식이 바뀌었어요.")
            val seenOptions = HashSet<String>()
            order = 0
            for (i in 0 until options.length()) {
                val o = options.getJSONObject(i)
                val id = o.str("optn_id")
                if (id.isEmpty() || !seenOptions.add(id)) continue
                items += RemoteItem(
                    kind = ItemKind.OPTION,
                    externalId = id,
                    name = o.str("optn_nm").trim(),
                    groupName = o.str("optn_grp_nm"),
                    price = price(o.str("optn_unitprc")),
                    soldOut = o.str("sldot_yn") == "1",
                    hidden = o.str("hide_yn") == "1",
                    locked = false,
                    sortOrder = order++,
                )
            }
            items
        }
}
