package io.github.qilaiwing.eta.ui.screens.browser

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import io.github.qilaiwing.eta.agent.browser.AgentBrowserSession
import io.github.qilaiwing.eta.agent.browser.BrowserAuthFlowRegistry
import io.github.qilaiwing.eta.agent.browser.BrowserAuthOutcome
import io.github.qilaiwing.eta.agent.browser.BrowserAuthRequest
import io.github.qilaiwing.eta.agent.browser.BrowserSessionRegistry
import io.github.qilaiwing.eta.agent.browser.BrowserViewportMode
import io.github.qilaiwing.eta.data.repository.AppearanceSettingsRepository
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** WebView 保持在固定窗口内，进出动画由系统合成窗口，避免整页绘制裁剪介入网页渲染。 */
class AgentBrowserActivity : ComponentActivity() {
    private var authSessionKey: String? = null
    private var authSession: AgentBrowserSession? = null
    private var authRequest: BrowserAuthRequest? = null
    private var authStarted: Boolean = false
    private var authFinished: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sessionKey = intent.getStringExtra(EXTRA_SESSION_KEY)?.takeIf { it.isNotBlank() }
        if (sessionKey == null) {
            finish()
            return
        }
        val authMode = intent.getBooleanExtra(EXTRA_AUTH_FLOW, false)
        val request = if (authMode) {
            BrowserAuthFlowRegistry.peek(sessionKey)?.takeIf { it.sessionKey == sessionKey }
        } else {
            null
        }
        if (authMode && request == null) {
            BrowserAuthFlowRegistry.remove(sessionKey)
            BrowserSessionRegistry.requestRemove(sessionKey)
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        if (request != null) {
            // 登录/授权流程覆盖整个浏览器窗口，禁止截屏与最近任务预览泄露页面内容。
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            authSessionKey = sessionKey
            authRequest = request
            onBackPressedDispatcher.addCallback(
                this,
                object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() {
                        cancelAuthAndFinish()
                    }
                },
            )
        }
        enableEdgeToEdge()
        val session = BrowserSessionRegistry.get(
            sessionKey = sessionKey,
            initialViewportMode = request?.initialViewportMode ?: BrowserViewportMode.DESKTOP,
        )
        if (request != null) {
            authSession = session
            val existingOutcome = session.authOutcomes.value
            if (existingOutcome != null) {
                handleAuthOutcome(existingOutcome)
                return
            }
            lifecycleScope.launch {
                session.authOutcomes.collect { outcome ->
                    if (outcome != null) handleAuthOutcome(outcome)
                }
            }
        }
        lifecycleScope.launch {
            val initialAppearance = AppearanceSettingsRepository.settings()
            setContent {
                val appearance by AppearanceSettingsRepository.settingsFlow().collectAsStateWithLifecycle(initialValue = initialAppearance)
                AgentAppTheme(
                    appearance = appearance,
                    provideGlassHost = true,
                    // 浏览器窗口内嵌硬件加速 WebView，动态挂载/卸载根级 layerBackdrop 离屏录制会引发网页闪烁；
                    // 保留 TopLayer 与弹窗宿主，菜单与对话框使用 Miuix 实色容器 + 描边阴影回退。
                    captureSceneBackdrop = false,
                    onResolvedDarkModeChange = { isDark ->
                        val style = if (isDark) {
                            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                        } else {
                            SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                        }
                        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    },
                ) {
                    AgentBrowserScreen(
                        session = session,
                        onBack = if (request != null) ::cancelAuthAndFinish else ::finish,
                        authMode = request != null,
                        onBrowserAttached = ::onBrowserAttached,
                    )
                }
            }
        }
    }

    private fun onBrowserAttached() {
        val request = authRequest ?: return
        val session = authSession ?: return
        if (authFinished || authStarted) return
        authStarted = true
        val alreadyActive = session.isAuthFlowActive(request.sessionKey) ||
            session.authOutcomes.value != null
        if (alreadyActive) return
        lifecycleScope.launch(Dispatchers.IO) {
            session.startAuthFlow(applicationContext, request)
        }
    }

    private fun handleAuthOutcome(outcome: BrowserAuthOutcome) {
        if (authFinished) return
        when (outcome) {
            is BrowserAuthOutcome.Success -> {
                authFinished = true
                setResult(RESULT_OK, Intent().putExtra(EXTRA_AUTH_RESULT, outcome.result))
            }
            is BrowserAuthOutcome.Failed -> {
                authFinished = true
                setResult(
                    RESULT_CANCELED,
                    Intent().putExtra(EXTRA_AUTH_ERROR, outcome.code.ifBlank { "AUTH_FAILED" }),
                )
            }
            BrowserAuthOutcome.Cancelled -> {
                authFinished = true
                setResult(RESULT_CANCELED)
            }
        }
        cleanupAuthSession()
        finish()
    }

    private fun cancelAuthAndFinish() {
        if (authSessionKey != null && !authFinished) {
            authFinished = true
            setResult(RESULT_CANCELED)
            cleanupAuthSession()
        }
        finish()
    }

    private fun cleanupAuthSession() {
        val key = authSessionKey ?: return
        authSession?.cancelAuthFlow()
        BrowserAuthFlowRegistry.remove(key)
        BrowserSessionRegistry.requestRemove(key)
    }

    override fun onDestroy() {
        if (authSessionKey != null && !authFinished && !isChangingConfigurations) {
            authFinished = true
            setResult(RESULT_CANCELED)
            cleanupAuthSession()
        }
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_SESSION_KEY = "io.github.qilaiwing.eta.extra.BROWSER_SESSION_KEY"
        private const val EXTRA_AUTH_FLOW = "io.github.qilaiwing.eta.extra.BROWSER_AUTH_FLOW"
        const val EXTRA_AUTH_RESULT = "io.github.qilaiwing.eta.extra.BROWSER_AUTH_RESULT"
        const val EXTRA_AUTH_ERROR = "io.github.qilaiwing.eta.extra.BROWSER_AUTH_ERROR"

        fun createIntent(context: Context, sessionKey: String): Intent {
            require(sessionKey.isNotBlank())
            return Intent(context, AgentBrowserActivity::class.java).putExtra(EXTRA_SESSION_KEY, sessionKey)
        }

        fun createAuthIntent(context: Context, sessionKey: String): Intent =
            createIntent(context, sessionKey).putExtra(EXTRA_AUTH_FLOW, true)
    }
}
