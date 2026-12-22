package io.github.qilaiwing.eta.agent.browser

import android.app.Application
import android.net.Uri
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BrowserAuthFlowTest {
    private val keys = mutableListOf<String>()
    private val context get() = RuntimeEnvironment.getApplication()

    @After
    fun tearDown() {
        BrowserAuthFlowRegistry.clear()
        keys.forEach(BrowserSessionRegistry::requestRemove)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun navigationDecisionAllowsOnlyAllowedUrlsAndCapturesCallbackBeforeExternalSchemeBlock() {
        val request = testRequest()
        assertTrue(
            BrowserAuthNavigation.decide(request, "https://login.example.com/start") is
                BrowserAuthNavigation.Decision.Allow,
        )
        assertTrue(
            BrowserAuthNavigation.decide(request, "https://evil.example.com/phish") is
                BrowserAuthNavigation.Decision.Block,
        )
        assertTrue(BrowserAuthNavigation.decide(request, "") is BrowserAuthNavigation.Decision.Block)
        val callback = BrowserAuthNavigation.decide(request, "custom://callback?code=secret-code")
        assertTrue(callback is BrowserAuthNavigation.Decision.Callback)
        assertEquals("secret-code", (callback as BrowserAuthNavigation.Decision.Callback).result)
    }

    @Test
    fun navigationDecisionFailsClosedWhenPredicatesThrow() {
        val throwingExtract = BrowserAuthRequest(
            sessionKey = newKey("auth:"),
            initialUrl = "https://login.example.com/start",
            isNavigationAllowed = { true },
            extractResult = { throw IllegalStateException("bad extractor") },
        )
        // 提取器异常时仍按允许列表决定，绝不把异常当成回调成功。
        assertTrue(
            BrowserAuthNavigation.decide(throwingExtract, "https://login.example.com/step") is
                BrowserAuthNavigation.Decision.Allow,
        )
        val throwingAllow = BrowserAuthRequest(
            sessionKey = newKey("auth:"),
            initialUrl = "https://login.example.com/start",
            isNavigationAllowed = { throw IllegalStateException("bad allow list") },
            extractResult = { null },
        )
        assertTrue(
            BrowserAuthNavigation.decide(throwingAllow, "https://login.example.com/step") is
                BrowserAuthNavigation.Decision.Block,
        )
    }

    @Test
    fun registryStoresPeeksAndRemovesBySessionKey() {
        val request = testRequest()
        BrowserAuthFlowRegistry.register(request)
        assertSame(request, BrowserAuthFlowRegistry.peek(request.sessionKey))
        assertSame(request, BrowserAuthFlowRegistry.remove(request.sessionKey))
        assertNull(BrowserAuthFlowRegistry.peek(request.sessionKey))
        assertNull(BrowserAuthFlowRegistry.remove(request.sessionKey))
    }

    @Test
    fun browserClientInterceptsCallbackBeforeExternalSchemeAndBlocksDisallowedNavigation() {
        val key = newKey("auth:")
        val session = BrowserSessionRegistry.get(key, BrowserViewportMode.MOBILE)
        session.initialize(context)
        assertEquals(BrowserViewportMode.MOBILE, session.snapshots.value.viewportMode)
        session.installAuthFlow(testRequest(key))
        val view = RecordingWebView()
        setField(session, "webView", view)
        val client = newBrowserClient(session)

        assertFalse(client.shouldOverrideUrlLoading(view, requestFor("https://login.example.com/step")))
        assertTrue(session.isAuthNavigationAllowed("https://login.example.com/step"))
        assertFalse(session.isAuthNavigationAllowed("https://evil.example.com/phish"))
        assertNull(session.authOutcomes.value)

        assertTrue(client.shouldOverrideUrlLoading(view, requestFor("https://evil.example.com/phish")))
        assertNull(session.authOutcomes.value)

        // 自定义回调协议会被普通模式视为外部 App 协议；登录模式必须先提取回调并拦截。
        assertTrue(client.shouldOverrideUrlLoading(view, requestFor("custom://callback?code=secret-code")))
        assertEquals(BrowserAuthOutcome.Success("secret-code"), session.authOutcomes.value)
        assertFalse(session.isAuthFlowActive(key))
        assertEquals(0, view.loads)
        assertTrue(view.stopCount >= 1)
    }

    @Test
    fun onPageStartedCallbackIsCapturedWithoutPublishingCodeUrl() {
        val key = newKey("auth:")
        val session = BrowserSessionRegistry.get(key, BrowserViewportMode.MOBILE)
        session.initialize(context)
        session.installAuthFlow(testRequest(key))
        val view = RecordingWebView()
        setField(session, "webView", view)
        setField(session, "currentUrl", "https://login.example.com/start")
        AgentBrowserSession::class.java.getDeclaredMethod("publishSnapshotOnMain").apply {
            isAccessible = true
        }.invoke(session)
        val client = newBrowserClient(session)

        client.onPageStarted(view, "custom://callback?code=page-secret", null)

        assertEquals(BrowserAuthOutcome.Success("page-secret"), session.authOutcomes.value)
        assertFalse(session.snapshots.value.url.contains("page-secret"))
        assertEquals("https://login.example.com/start", session.snapshots.value.url)
        assertTrue(view.stopCount >= 1)
    }

    @Test
    fun cancelAuthFlowEmitsCancelledOnceAndClearsActiveFlow() {
        val key = newKey("auth:")
        val session = BrowserSessionRegistry.get(key, BrowserViewportMode.MOBILE)
        session.installAuthFlow(testRequest(key))
        assertTrue(session.isAuthFlowActive(key))

        session.cancelAuthFlow()

        assertEquals(BrowserAuthOutcome.Cancelled, session.authOutcomes.value)
        assertFalse(session.isAuthFlowActive(key))
        session.cancelAuthFlow()
        assertEquals(BrowserAuthOutcome.Cancelled, session.authOutcomes.value)
    }

    @Test
    fun normalBrowsingStillBlocksExternalSchemesAndKeepsDesktopViewport() {
        val session = BrowserSessionRegistry.get(newKey("browser:"))
        session.initialize(context)
        assertEquals(BrowserViewportMode.DESKTOP, session.snapshots.value.viewportMode)
        val view = RecordingWebView()
        setField(session, "webView", view)
        val client = newBrowserClient(session)

        assertTrue(client.shouldOverrideUrlLoading(view, requestFor("custom://callback?code=ignored")))
        assertNull(session.authOutcomes.value)
        assertFalse(client.shouldOverrideUrlLoading(view, requestFor("https://example.com")))

        val notice = AgentBrowserSession::class.java.getDeclaredField("blockedExternalSchemeNotice").apply {
            isAccessible = true
        }.get(session) as String?
        assertTrue(notice.orEmpty().contains("外部应用"))
    }

    @Test
    fun authSessionRemovalCleansOnlyAuthSessionAndKeepsOtherPages() {
        val authKey = newKey("auth:")
        val otherKey = newKey("browser:")
        val request = testRequest(authKey)
        BrowserAuthFlowRegistry.register(request)
        val auth = BrowserSessionRegistry.get(authKey, BrowserViewportMode.MOBILE)
        val other = BrowserSessionRegistry.get(otherKey)
        seedPage(auth, "https://login.example.com/start")
        seedPage(other, "https://other.example")
        val container = FrameLayout(context)
        auth.attachTo(container, context)

        BrowserAuthFlowRegistry.remove(authKey)
        BrowserSessionRegistry.requestRemove(authKey)
        // 页面仍挂载在登录窗口时等待释放，避免 WebView 在窗口存活时被销毁。
        assertSame(auth, BrowserSessionRegistry.get(authKey, BrowserViewportMode.MOBILE))
        auth.detachFrom(container)

        val fresh = BrowserSessionRegistry.get(authKey, BrowserViewportMode.MOBILE)
        assertNotSame(auth, fresh)
        assertEquals("", auth.snapshots.value.url)
        assertEquals("https://other.example", other.snapshots.value.url)
        assertSame(other, BrowserSessionRegistry.get(otherKey))
    }

    private fun testRequest(sessionKey: String = newKey("auth:")) = BrowserAuthRequest(
        sessionKey = sessionKey,
        initialUrl = "https://login.example.com/start",
        initialViewportMode = BrowserViewportMode.MOBILE,
        isNavigationAllowed = { url ->
            url.startsWith("https://login.example.com/") || url.startsWith("https://accounts.example.com/")
        },
        extractResult = { url ->
            if (url.startsWith("custom://callback")) {
                Uri.parse(url).getQueryParameter("code")?.takeIf { it.isNotBlank() }
            } else {
                null
            }
        },
    )

    private fun newKey(prefix: String): String = "$prefix${UUID.randomUUID()}".also(keys::add)

    private fun requestFor(url: String): WebResourceRequest = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(url)
        override fun isForMainFrame(): Boolean = true
        override fun isRedirect(): Boolean = false
        override fun hasGesture(): Boolean = false
        override fun getMethod(): String = "GET"
        override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
    }

    private fun newBrowserClient(session: AgentBrowserSession): WebViewClient {
        val type = AgentBrowserSession::class.java.declaredClasses.single { it.simpleName == "BrowserClient" }
        val constructor = type.getDeclaredConstructor(AgentBrowserSession::class.java).apply {
            isAccessible = true
        }
        return constructor.newInstance(session) as WebViewClient
    }

    private fun seedPage(session: AgentBrowserSession, url: String) {
        session.initialize(context)
        setField(session, "webView", RecordingWebView())
        setField(session, "currentUrl", url)
        AgentBrowserSession::class.java.getDeclaredMethod("publishSnapshotOnMain").apply {
            isAccessible = true
        }.invoke(session)
    }

    private fun setField(session: AgentBrowserSession, name: String, value: Any) {
        AgentBrowserSession::class.java.getDeclaredField(name).apply { isAccessible = true }.set(session, value)
    }

    private inner class RecordingWebView : WebView(context) {
        var loads = 0
        var stopCount = 0
        override fun loadUrl(url: String) {
            loads += 1
        }
        override fun stopLoading() {
            stopCount += 1
        }
    }
}
