package io.github.comenia.som.web

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** 웹뷰 안에서 보낸 요청의 결과. status 0 = 네트워크 오류, -1 = 스크립트 오류 */
data class HttpResult(val status: Int, val body: String) {
    val ok: Boolean get() = status in 200..299
}

class WebRequestException(message: String) : Exception(message)

/**
 * 플랫폼 계정 하나에 대응하는 웹뷰.
 *
 * 사장님 사이트를 실제 브라우저처럼 띄워 두고(로그인 쿠키, 보안 스크립트 유지),
 * 그 페이지 안에서 XHR 로 사이트 API 를 호출한다.
 * 모든 WebView 조작은 메인 스레드에서 한다.
 */
@SuppressLint("SetJavaScriptEnabled")
class WebSession(context: Context) {

    val webView: WebView = WebView(context)

    private val pending = ConcurrentHashMap<String, CompletableDeferred<HttpResult>>()
    @Volatile private var lastPageFinishedAt = 0L
    @Volatile private var loading = false
    /** 웹뷰 기본(휴대폰) 사용자 에이전트 */
    private val defaultUserAgent: String

    /** 현재 페이지 주소 (메인 스레드에서 갱신) */
    @Volatile var currentUrl: String = ""
        private set

    init {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }
        webView.addJavascriptInterface(Bridge(), BRIDGE_NAME)
        defaultUserAgent = webView.settings.userAgentString.orEmpty()
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                loading = true
                currentUrl = url
            }

            override fun onPageFinished(view: WebView, url: String) {
                loading = false
                currentUrl = url
                lastPageFinishedAt = System.currentTimeMillis()
            }
        }
    }

    private inner class Bridge {
        @JavascriptInterface
        fun onResult(id: String, status: Int, body: String) {
            pending.remove(id)?.complete(HttpResult(status, body))
        }
    }

    val currentHost: String get() = Uri.parse(currentUrl).host.orEmpty()

    /**
     * [url] 을 열고, 리다이렉트까지 끝나 페이지가 잠잠해질 때까지 기다린다.
     * @return 최종 주소
     */
    suspend fun load(url: String, timeoutMs: Long = 45_000): String {
        withContext(Dispatchers.Main) {
            lastPageFinishedAt = 0L
            loading = true
            webView.loadUrl(url)
        }
        waitUntilSettled(timeoutMs)
        return currentUrl
    }

    /** 페이지 로딩이 끝나고 [quietMs] 동안 새 이동이 없을 때까지 기다린다. */
    suspend fun waitUntilSettled(timeoutMs: Long = 45_000, quietMs: Long = 1_500) {
        withTimeout(timeoutMs) {
            while (true) {
                val finished = lastPageFinishedAt
                if (!loading && finished > 0 && System.currentTimeMillis() - finished >= quietMs) return@withTimeout
                delay(250)
            }
        }
    }

    /** 페이지에서 스크립트를 실행하고 결과(JSON 문자열)를 돌려받는다. */
    suspend fun evaluate(script: String): String = withContext(Dispatchers.Main) {
        val result = CompletableDeferred<String>()
        webView.evaluateJavascript(script) { result.complete(it ?: "null") }
        result.await()
    }

    /**
     * 현재 페이지 안에서 XHR 요청을 보낸다. 쿠키와 사이트 보안 스크립트가 그대로 적용된다.
     */
    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        timeoutMs: Long = 30_000,
    ): HttpResult {
        val id = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<HttpResult>()
        pending[id] = deferred
        val headerJs = headers.entries.joinToString("") { (k, v) ->
            "x.setRequestHeader(${q(k)},${q(v)});"
        }
        val script = """
            (function(){
              var id=${q(id)};
              try {
                var done=false;
                function fin(st,b){ if(done) return; done=true; $BRIDGE_NAME.onResult(id,st,b); }
                var x=new XMLHttpRequest();
                // 비동기(true)를 꼭 명시: 배민처럼 open 을 감싼 사이트는 인자를 그대로 넘겨 동기 요청이 돼 버린다.
                x.open(${q(method)},${q(url)},true);
                x.withCredentials=true;
                $headerJs
                x.onload=function(){fin(x.status,x.responseText||'');};
                x.onerror=function(){fin(0,'');};
                x.onabort=function(){fin(0,'timeout');};
                setTimeout(function(){ if(!done){ try{x.abort();}catch(e){} fin(0,'timeout'); } }, ${timeoutMs});
                x.send(${if (body == null) "null" else q(body)});
              } catch(e) { if(!done){ done=true; $BRIDGE_NAME.onResult(id,-1,String(e)); } }
            })();
        """.trimIndent()
        return try {
            withContext(Dispatchers.Main) { webView.evaluateJavascript(script, null) }
            withTimeout(timeoutMs + 5_000) { deferred.await() }
        } finally {
            pending.remove(id)
        }
    }

    /**
     * 지금 포커스된 입력칸에 [text] 를 키보드로 한 글자씩 누른 것처럼 넣는다 (진짜 키 이벤트).
     * 웹뷰가 화면에 붙어 있어야 한다. 키로 칠 수 없는 글자가 있거나 화면에 없으면 false.
     */
    suspend fun typeText(text: String): Boolean {
        val events = withContext(Dispatchers.Main) {
            if (!webView.isAttachedToWindow) return@withContext null
            android.view.KeyCharacterMap.load(android.view.KeyCharacterMap.VIRTUAL_KEYBOARD)
                .getEvents(text.toCharArray())
        } ?: return false
        withContext(Dispatchers.Main) { webView.requestFocus() }
        for (event in events) {
            withContext(Dispatchers.Main) { webView.dispatchKeyEvent(android.view.KeyEvent(event)) }
            // 사람이 치는 것처럼 키마다 조금씩 쉰다
            delay(if (event.action == android.view.KeyEvent.ACTION_UP) kotlin.random.Random.nextLong(40, 120) else 15)
        }
        return true
    }

    /**
     * PC 화면으로 보이게 사용자 에이전트를 바꾼다 (모바일 화면으로 보내 버리는 사이트용).
     * 이미 PC 모드면 아무것도 안 한다. 바꾼 뒤 열리는 페이지부터 적용된다.
     */
    suspend fun useDesktopMode() = withContext(Dispatchers.Main) {
        val settings = webView.settings
        val current = settings.userAgentString.orEmpty()
        if (!current.contains("Mobile") && !current.contains("Android")) return@withContext
        val chrome = Regex("Chrome/[\\d.]+").find(current)?.value ?: "Chrome/124.0.0.0"
        settings.userAgentString =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
    }

    /** 휴대폰 화면 모드(웹뷰 기본값)로 되돌린다. 바꾼 뒤 열리는 페이지부터 적용된다. */
    suspend fun useMobileMode() = withContext(Dispatchers.Main) {
        if (webView.settings.userAgentString != defaultUserAgent) webView.settings.userAgentString = defaultUserAgent
    }

    /** 다른 화면에 붙어 있던 웹뷰를 떼어낸다 (같은 웹뷰를 여러 화면에서 재사용). */
    fun detachFromParent() {
        (webView.parent as? ViewGroup)?.removeView(webView)
    }

    companion object {
        private const val BRIDGE_NAME = "SomBridge"

        /** 자바스크립트 문자열 리터럴로 안전하게 감싼다. */
        fun q(value: String): String = JSONObject.quote(value)
    }
}
