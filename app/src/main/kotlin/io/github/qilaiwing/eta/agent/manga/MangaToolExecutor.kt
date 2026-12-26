package io.github.qilaiwing.eta.agent.manga

import android.content.Context
import io.github.qilaiwing.eta.agent.common.tool.CredentialKeySafety
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/**
 * 执行 `jm_manga` 工具调用：
 * 1. 严格校验「设置 → Magic Room → 禁漫阅读器」总开关；
 * 2. 路由 `search`（支持 `scope` 精准检索）/ `browse`（分类与日周月榜）/ `detail` / `read` / `download`（PDF/ZIP 本地打包下载）；
 * 3. **零 LLM 图片污染**：`ToolResult.images` 永远为 `emptyList()`，`ToolResult.content` 仅含纯文本元数据 JSON
 *    （硬上限 <= 8KB，所有文本字段均清洗 URL/data URL，且绝不泄露 `contentUri`），
 *    `ToolResult.command` 携带经 12KB 预算裁剪的卡片展示负载。
 */
internal class MangaToolExecutor(
    context: Context,
    internal val runController: AgentRunController,
    internal val dataSourceProvider: () -> MangaDataSource = { MangaRuntime.get(context) },
    private val configProvider: () -> MangaConfig = { MangaConfigStore.snapshot(context) },
    internal val progressProvider: (String) -> MangaProgress? = { albumId -> MangaProgressStore.get(context, albumId) },
    internal val downloadHandler: (suspend (
        album: MangaAlbumDetail,
        chaptersToExport: List<MangaChapterBrief>,
        isSingleChapter: Boolean,
        format: MangaExportFormat,
        checkCancelled: () -> Unit,
    ) -> MangaExportResult)? = null,
) {
    internal val appContext: Context = context.applicationContext

    fun execute(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult {
        runController.throwIfCancelled()
        val config = configProvider()
        if (!config.enabled) {
            return failure(
                action = MangaActivityPayload.ACTION_SEARCH,
                code = MangaErrorCode.DISABLED,
                message = "禁漫阅读器尚未启用，请前往「设置 → Magic Room → 禁漫阅读器」开启总开关。",
            )
        }
        val args = runCatching { JSONObject(call.argumentsJson) }.getOrElse {
            return failure(
                action = MangaActivityPayload.ACTION_SEARCH,
                code = MangaErrorCode.INVALID_ARGUMENT,
                message = "工具参数不是合法的 JSON。",
            )
        }
        val action = args.optString("action").trim().lowercase().take(32)
        // 安全红线：显式拦截任何登录越权调用或凭据字段传入，绝不回显参数内容
        if (action in FORBIDDEN_AUTH_ACTIONS ||
            CredentialKeySafety.containsForbiddenKey(args, FORBIDDEN_CREDENTIAL_KEYS)
        ) {
            return failure(
                action = MangaActivityPayload.ACTION_SEARCH,
                code = MangaErrorCode.INVALID_ARGUMENT,
                message = "出于账号安全考虑，助手不支持接收禁漫账号、密码或 Cookie，也不支持代为登录。请前往「设置 → Magic Room → 禁漫阅读器」亲自登录。",
            )
        }
        return when (action) {
            MangaActivityPayload.ACTION_SEARCH -> handleSearch(args)
            MangaActivityPayload.ACTION_BROWSE -> handleBrowse(args)
            MangaActivityPayload.ACTION_DETAIL -> handleDetail(args)
            MangaActivityPayload.ACTION_READ -> handleRead(args)
            MangaActivityPayload.ACTION_DOWNLOAD -> handleDownload(args)
            MangaActivityPayload.ACTION_FAVORITES -> handleFavorites(args)
            MangaActivityPayload.ACTION_FAVORITE -> handleFavorite(args)
            MangaActivityPayload.ACTION_FAVORITE_FOLDER -> handleFavoriteFolder(args)
            MangaActivityPayload.ACTION_CHECKIN -> handleCheckin()
            else -> failure(
                action = action.ifEmpty { MangaActivityPayload.ACTION_SEARCH },
                code = MangaErrorCode.INVALID_ARGUMENT,
                message = "不支持的 action：'$action'，请传 search、browse、detail、read、download、favorites、favorite、favorite_folder 或 checkin。",
            )
        }
    }

    internal fun runSafely(
        action: String,
        query: String = "",
        block: suspend () -> AgentModelClient.ToolResult,
    ): AgentModelClient.ToolResult {
        return try {
            runController.throwIfCancelled()
            runBlocking {
                val job = coroutineContext[Job]
                val binding = runController.register { job?.cancel() }
                try {
                    block()
                } finally {
                    binding.close()
                }
            }
        } catch (ace: AgentRunCancelledException) {
            throw ace
        } catch (ce: CancellationException) {
            if (runController.isCancelled) throw AgentRunCancelledException()
            throw ce
        } catch (e: MangaException) {
            if (runController.isCancelled) throw AgentRunCancelledException()
            failure(action = action, code = e.code, message = e.message, query = query)
        } catch (t: Throwable) {
            if (runController.isCancelled) throw AgentRunCancelledException()
            failure(
                action = action,
                code = MangaErrorCode.NETWORK,
                message = t.message ?: "请求失败，请检查网络连接或系统代理/VPN",
                query = query,
            )
        }
    }

    internal fun failure(
        action: String,
        code: MangaErrorCode,
        message: String,
        query: String = "",
    ): AgentModelClient.ToolResult {
        val safeAction = sanitizeNoUrls(action).take(32)
        val cleanMsg = sanitizeNoUrls(message.take(1000)).take(300)
        val isAuthRequired = code == MangaErrorCode.AUTH_REQUIRED
        val payload = MangaActivityPayload(
            action = safeAction,
            query = sanitizeNoUrls(query.take(200)).take(64),
            errorCode = code.name,
            errorMessage = cleanMsg,
            loginRequired = isAuthRequired,
        ).enforceBudget()
        val contentObj = JSONObject()
            .put("ok", false)
            .put("action", safeAction)
            .put("code", code.name)
            .put("message", cleanMsg)
        if (isAuthRequired) {
            contentObj.put("login_required", true)
            contentObj.put(
                "login_hint",
                "请引导用户前往「设置 → Magic Room → 禁漫阅读器」亲自登录，切勿在对话中询问账号密码或 Cookie。",
            )
        }
        return AgentModelClient.ToolResult(
            content = contentObj.toString(),
            images = emptyList(),
            command = payload.encode(),
        )
    }

    companion object {
        const val MAX_LLM_CONTENT_BYTES = 8 * 1024
        internal const val MAX_DESC_SANITIZE_INPUT = 4000
        internal const val MAX_CARD_SEARCH_ITEMS = MangaPagingMeta.DEFAULT_BATCH_SIZE
        internal const val MAX_CARD_FOLDERS = 24
        internal const val MAX_LLM_SEARCH_ITEMS = 12
        internal const val MAX_LLM_FOLDERS = 24
        internal const val MAX_LLM_CHAPTERS = 24
        private val FORBIDDEN_AUTH_ACTIONS = setOf(
            "login",
            "signin",
            "sign_in",
            "auth",
            "authenticate",
            "logout",
            "signout",
            "sign_out",
            "set_cookie",
        )
        private val FORBIDDEN_CREDENTIAL_KEYS = setOf(
            "username",
            "user",
            "account",
            "password",
            "passwd",
            "pwd",
            "cookie",
            "cookies",
            "avs",
            "token",
            "session",
            "secret",
            "credential",
            "credentials",
        )
        internal val ALBUM_ID_REGEX = Regex("""^\s*(?:JM|jm)?(\d{1,32})\s*$""")
        internal val STRICT_NUMERIC_ID_REGEX = Regex("""^\s*(\d{1,32})\s*$""")
        internal const val LLM_DISPLAY_NOTE =
            "漫画交互翻页卡片与原生阅读入口已直接展示在用户聊天界面中，切勿在同一轮重复调用 search/browse/favorites 补搜或翻页，无需输出图片 URL 或 Markdown 图片，严禁调用 read_image。"
        internal const val LLM_DOWNLOAD_NOTE =
            "漫画已打包保存到手机本地并在聊天界面渲染下载完成卡片。严禁调用 read_image 或输出 Markdown 图片/链接，直接告知用户文件名、格式、页数、大小与本地保存路径即可。"
        internal const val LLM_FAVORITE_NOTE =
            "结果已以原生卡片展示在用户聊天界面中，请简洁告知操作结果，严禁输出图片 URL 或索要账号凭据。"
    }
}
