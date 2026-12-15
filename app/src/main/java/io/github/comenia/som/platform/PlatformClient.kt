package io.github.comenia.som.platform

import io.github.comenia.som.data.ItemKind
import io.github.comenia.som.data.Platform
import io.github.comenia.som.data.db.PlatformItemEntity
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

/** 품목에 할 일 */
enum class ItemAction(val label: String) {
    SOLD_OUT("품절"), RESTOCK("품절해제"), HIDE("숨김"), SHOW("숨김해제");

    /** 처리 후 기대하는 상태인지 */
    fun isReflected(soldOut: Boolean, hidden: Boolean): Boolean = when (this) {
        SOLD_OUT -> soldOut
        RESTOCK -> !soldOut
        HIDE -> hidden
        SHOW -> !hidden
    }
}

/** 항목 하나를 바꾼 결과 */
sealed interface ChangeOutcome {
    /** 처리함 */
    data object Done : ChangeOutcome

    /** 할 필요가 없어 건너뜀 (이미 그 상태 등) */
    data class Skipped(val reason: String) : ChangeOutcome

    /** 플랫폼이 거절함 (다시 시도해도 같은 결과라 재시도하지 않음) */
    data class Rejected(val reason: String) : ChangeOutcome
}

/** 한 번의 처리 동안 플랫폼 매장 하나에서 같이 쓰는 정보 (조회 결과 캐시 등) */
class ChangeContext(val storeExternalId: String, val extra: String) {
    val cache = HashMap<String, Any>()
}

/** 플랫폼별 사장님 사이트 연동. */
interface PlatformClient {
    val platform: Platform

    /** 로그인 후 머무르는 사장님 사이트 첫 화면 */
    val homeUrl: String

    /**
     * 로그인 화면에서 비밀번호까지 자동으로 넣을지. 네이버처럼 자동 입력한 비밀번호를 틀렸다고 하는 사이트는
     * 아이디만 넣고 비밀번호는 사장님이 직접 입력한다.
     */
    val autoFillPassword: Boolean get() = true

    /**
     * 값을 한 번에 채우지 않고 키보드로 한 글자씩 친 것처럼 입력할지.
     * 네이버처럼 키 입력 기록으로 자동 입력을 가려내는 사이트용.
     */
    val typeLogin: Boolean get() = false

    /**
     * 로그인 직후 나오는 건너뛸 수 있는 안내 화면(본인인증 권유 등)에서 누를 버튼 글자.
     * 로그인을 기다리는 동안 이 글자의 버튼이 보이면 자동으로 누른다.
     */
    val skipButtonTexts: List<String> get() = emptyList()

    /** 첫 화면을 열기 전에 웹뷰를 준비한다 (예: 네이버는 PC 화면 모드) */
    suspend fun prepare(session: WebSession) {}

    /** 지금 페이지가 로그인 화면인지 */
    suspend fun isLoginPage(session: WebSession): Boolean

    /** 페이지 로딩 후 화면이 그려질 때까지 더 기다릴 시간 (스크립트로 화면을 그리는 사이트) */
    val renderDelayMs: Long get() = 0

    /** 현재 웹뷰가 로그인된 상태인지 (사장님 사이트 화면에 있을 때 호출) */
    suspend fun isLoggedIn(session: WebSession): Boolean

    /** 마지막 로그인 확인이 실패한 이유 (연결 화면에 진단용으로 표시) */
    val lastCheckProblem: String? get() = null

    suspend fun fetchStores(session: WebSession): List<RemoteStore>

    suspend fun fetchItems(session: WebSession, externalStoreId: String, extra: String): List<RemoteItem>

    /**
     * 항목 하나의 상태를 바꾼다. 통신 오류는 예외로 던진다 (실패로 남김, 결과 창에서 다시 시도).
     * 이미 그 상태인지는 호출 전에 확인하므로, 여기서는 플랫폼마다 다른 사정만 처리한다.
     */
    suspend fun change(session: WebSession, ctx: ChangeContext, item: PlatformItemEntity, action: ItemAction): ChangeOutcome

    /** 처리 후 사장님에게 알려 줄 말 (예: 오늘만 품절이 안 되는 플랫폼의 "수동 해제 필요") */
    fun noteFor(kind: ItemKind, action: ItemAction): String? = null

    companion object {
        fun of(platform: Platform): PlatformClient? = when (platform) {
            Platform.BAEMIN -> BaeminClient
            Platform.COUPANG_EATS -> CoupangEatsClient
            Platform.YOGIYO -> YogiyoClient
            Platform.DDANGYO -> DdangyoClient
            Platform.NAVER -> NaverClient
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
