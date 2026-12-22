package io.github.qilaiwing.eta.ui.screens.pixiv

import io.github.qilaiwing.eta.agent.browser.BrowserAuthFlowRegistry
import io.github.qilaiwing.eta.agent.browser.BrowserAuthRequest
import io.github.qilaiwing.eta.agent.browser.BrowserSessionRegistry
import io.github.qilaiwing.eta.agent.browser.BrowserViewportMode
import io.github.qilaiwing.eta.agent.pixiv.PixivPkce
import io.github.qilaiwing.eta.agent.pixiv.PixivPkceSession

internal const val PIXIV_AUTH_SESSION_KEY = "auth:pixiv"

/** 把 Pixiv OAuth2 PKCE 流程组装为内置浏览器的通用登录请求。 */
internal fun createPixivAuthRequest(session: PixivPkceSession): BrowserAuthRequest =
    BrowserAuthRequest(
        sessionKey = PIXIV_AUTH_SESSION_KEY,
        initialUrl = session.loginUrl,
        initialViewportMode = BrowserViewportMode.MOBILE,
        isNavigationAllowed = { url -> PixivPkce.isAllowedLoginNavigationUrl(url) },
        extractResult = { url -> PixivPkce.extractAuthCode(url) },
    )

internal fun preparePixivAuthFlow(session: PixivPkceSession): BrowserAuthRequest =
    createPixivAuthRequest(session).also(BrowserAuthFlowRegistry::register)

/** 登录成功、取消或失败后移除独立 auth 会话；不触碰其他会话与全局浏览数据。 */
internal fun cleanupPixivAuthBrowserSession() {
    BrowserAuthFlowRegistry.remove(PIXIV_AUTH_SESSION_KEY)
    BrowserSessionRegistry.requestRemove(PIXIV_AUTH_SESSION_KEY)
}
