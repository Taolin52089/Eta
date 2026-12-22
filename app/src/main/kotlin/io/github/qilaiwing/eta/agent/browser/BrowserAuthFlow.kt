package io.github.qilaiwing.eta.agent.browser

/**
 * 内置浏览器通用网页登录/授权流程配置。
 *
 * 浏览器核心只理解「初始地址」「允许导航范围」「回调结果提取」三件事，
 * 不包含任何具体站点、OAuth 或 PKCE 细节；具体流程由调用方组装后注册。
 */
internal class BrowserAuthRequest(
    val sessionKey: String,
    val initialUrl: String,
    val initialViewportMode: BrowserViewportMode = BrowserViewportMode.MOBILE,
    val isNavigationAllowed: (url: String) -> Boolean,
    val extractResult: (url: String) -> String?,
) {
    init {
        require(sessionKey.isNotBlank()) { "sessionKey must not be blank" }
        require(initialUrl.isNotBlank()) { "initialUrl must not be blank" }
    }
}

/** 登录流程的一次性终态；成功结果仅保存在内存并经 ActivityResult 回传，不写入日志。 */
internal sealed interface BrowserAuthOutcome {
    data class Success(val result: String) : BrowserAuthOutcome
    data class Failed(val code: String, val message: String) : BrowserAuthOutcome
    object Cancelled : BrowserAuthOutcome
}

/** 登录模式下的导航判定纯逻辑，供主 WebView、弹窗中继与地址栏共用。 */
internal object BrowserAuthNavigation {
    sealed interface Decision {
        data class Callback(val result: String) : Decision
        object Block : Decision
        object Allow : Decision
    }

    fun decide(request: BrowserAuthRequest, url: String?): Decision {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return Decision.Block
        val callbackResult = runCatching { request.extractResult(raw) }.getOrNull()
        if (!callbackResult.isNullOrBlank()) return Decision.Callback(callbackResult)
        val allowed = runCatching { request.isNavigationAllowed(raw) }.getOrDefault(false)
        return if (allowed) Decision.Allow else Decision.Block
    }
}

/** 连接调用方（设置页）与浏览器 Activity 的进程内一次性登录流程注册表。 */
internal object BrowserAuthFlowRegistry {
    private val lock = Any()
    private val pending = mutableMapOf<String, BrowserAuthRequest>()

    fun register(request: BrowserAuthRequest) {
        synchronized(lock) {
            pending[request.sessionKey] = request
        }
    }

    fun peek(sessionKey: String): BrowserAuthRequest? = synchronized(lock) {
        pending[sessionKey]
    }

    fun remove(sessionKey: String): BrowserAuthRequest? = synchronized(lock) {
        pending.remove(sessionKey)
    }

    fun clear() {
        synchronized(lock) {
            pending.clear()
        }
    }
}
