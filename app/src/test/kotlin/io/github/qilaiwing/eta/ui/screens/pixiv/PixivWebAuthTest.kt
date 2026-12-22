package io.github.qilaiwing.eta.ui.screens.pixiv

import android.app.Application
import io.github.qilaiwing.eta.agent.browser.BrowserAuthFlowRegistry
import io.github.qilaiwing.eta.agent.browser.BrowserAuthNavigation
import io.github.qilaiwing.eta.agent.browser.BrowserSessionRegistry
import io.github.qilaiwing.eta.agent.browser.BrowserViewportMode
import io.github.qilaiwing.eta.agent.pixiv.PixivPkce
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PixivWebAuthTest {
    @After
    fun tearDown() {
        cleanupPixivAuthBrowserSession()
        BrowserAuthFlowRegistry.clear()
    }

    @Test
    fun requestReusesBuiltInBrowserWithMobileViewportAndPixivPkceRules() {
        val session = PixivPkce.createSession()
        val request = createPixivAuthRequest(session)

        assertEquals("auth:pixiv", request.sessionKey)
        assertEquals(session.loginUrl, request.initialUrl)
        assertEquals(BrowserViewportMode.MOBILE, request.initialViewportMode)
        assertTrue(
            BrowserAuthNavigation.decide(request, session.loginUrl) is
                BrowserAuthNavigation.Decision.Allow,
        )
        assertTrue(
            BrowserAuthNavigation.decide(request, "https://accounts.pixiv.net/login") is
                BrowserAuthNavigation.Decision.Allow,
        )
        assertTrue(
            BrowserAuthNavigation.decide(request, "https://evil.example.com/phish") is
                BrowserAuthNavigation.Decision.Block,
        )
        val schemeCallback = BrowserAuthNavigation.decide(
            request,
            "pixiv://account/login?code=scheme_code",
        ) as BrowserAuthNavigation.Decision.Callback
        assertEquals("scheme_code", schemeCallback.result)
        val httpsCallback = BrowserAuthNavigation.decide(
            request,
            "https://app-api.pixiv.net/web/v1/users/auth/pixiv/callback?code=https_code",
        ) as BrowserAuthNavigation.Decision.Callback
        assertEquals("https_code", httpsCallback.result)
    }

    @Test
    fun prepareRegistersFlowAndCleanupRemovesOnlyPixivAuthSession() {
        val request = preparePixivAuthFlow(PixivPkce.createSession())
        assertSame(request, BrowserAuthFlowRegistry.peek(PIXIV_AUTH_SESSION_KEY))

        cleanupPixivAuthBrowserSession()

        assertNull(BrowserAuthFlowRegistry.peek(PIXIV_AUTH_SESSION_KEY))
        BrowserSessionRegistry.requestRemove(PIXIV_AUTH_SESSION_KEY)
    }

    @Test
    fun viewModelRetainsPendingPkceUntilResultCleanup() {
        val viewModel = PixivSettingsViewModel()
        val session = PixivPkce.createSession()

        viewModel.beginPkceLogin(session)
        assertSame(session, viewModel.pendingPkceSession)
        assertFalse(viewModel.exchangingCode)

        viewModel.markExchanging(true)
        assertTrue(viewModel.exchangingCode)

        viewModel.clearPendingPkce()
        assertNull(viewModel.pendingPkceSession)
        assertFalse(viewModel.exchangingCode)
    }
}
