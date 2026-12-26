package io.github.qilaiwing.eta.agent.pixiv

import android.content.Context
import io.github.qilaiwing.eta.agent.common.tool.CredentialKeySafety
import io.github.qilaiwing.eta.agent.common.tool.TextSanitizer
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

/**
 * 执行 `pixiv` 工具调用：
 * 1. 严格校验「设置 → Magic Room → Pixiv 画廊」总开关；
 * 2. 显式拦截任何登录/密码/token/cookie 字段与 action，且绝不回显敏感值；
 * 3. 路由 `resolve / search / ranking / illust / artist / related / bookmarks / bookmark / download`；
 * 4. `bookmark(remove)` 严禁直接调用删除接口，强制返回 `CONFIRM_REQUIRED` 确认卡片；
 * 5. **零图片与零凭据泄露**：
 *    - `ToolResult.images = emptyList()` 恒成立；
 *    - `ToolResult.content` 为纯文本元数据 JSON，UTF-8 <= 8KB，且剥离全部 URL / `pximg.net` / `pixiv.net` / `data:` / `content://` / base64 / token；
 *    - `ToolResult.command` 经 [PixivActivityPayload.enforceBudget] 裁剪至 <= 12KB 且不含任何 token。
 */
internal class PixivToolExecutor(
    context: Context,
    internal val runController: AgentRunController,
    internal val dataSourceProvider: () -> PixivDataSource = { PixivRuntime.get(context) },
    private val isEnabledProvider: () -> Boolean = { PixivConfigStore.isEnabled(context) },
    internal val configProvider: () -> PixivConfig = { PixivConfigStore.snapshot(context) },
) {
    private val appContext: Context = context.applicationContext

    fun execute(call: AgentModelClient.ToolCall): AgentModelClient.ToolResult =
        execute(call.argumentsJson)

    fun execute(arguments: String): AgentModelClient.ToolResult {
        val args = runCatching {
            val trimmed = arguments.trim()
            if (trimmed.isEmpty()) JSONObject() else JSONObject(trimmed)
        }.getOrElse {
            return failure(
                action = PixivActivityPayload.ACTION_SEARCH,
                code = PixivErrorCode.INVALID_ARGUMENT,
                message = "参数 JSON 格式错误，请检查后重试。",
            )
        }

        // 安全红线 1：拦截任何敏感凭据参数（不回显参数值）
        val forbiddenKey = CredentialKeySafety.findForbiddenKey(args, FORBIDDEN_SECRET_KEYS)
        if (forbiddenKey != null) {
            return failure(
                action = sanitizeActionName(args.optString("action")),
                code = PixivErrorCode.INVALID_ARGUMENT,
                message = "安全限制：pixiv 工具不接受凭据或登录参数，请引导用户前往「设置 → Magic Room → Pixiv 画廊」亲自登录。",
            )
        }

        val action = args.optString("action").trim().lowercase()
        if (action in FORBIDDEN_AUTH_ACTIONS) {
            return failure(
                action = PixivActivityPayload.ACTION_SEARCH,
                code = PixivErrorCode.INVALID_ARGUMENT,
                message = "安全限制：不允许通过对话工具执行 Pixiv 登录或退出，请前往「设置 → Magic Room → Pixiv 画廊」操作。",
            )
        }

        if (!isEnabledProvider()) {
            return failure(
                action = action.ifEmpty { PixivActivityPayload.ACTION_SEARCH },
                code = PixivErrorCode.DISABLED,
                message = "Pixiv 画廊当前未启用，请先前往「设置 → Magic Room → Pixiv 画廊」开启总开关。",
            )
        }

        return when (action) {
            PixivActivityPayload.ACTION_RESOLVE -> handleResolve(args)
            PixivActivityPayload.ACTION_SEARCH -> handleSearch(args)
            PixivActivityPayload.ACTION_RANKING -> handleRanking(args)
            PixivActivityPayload.ACTION_ILLUST -> handleIllust(args)
            PixivActivityPayload.ACTION_ARTIST -> handleArtist(args)
            PixivActivityPayload.ACTION_RELATED -> handleRelated(args)
            PixivActivityPayload.ACTION_BOOKMARKS -> handleBookmarks(args)
            PixivActivityPayload.ACTION_BOOKMARK -> handleBookmark(args)
            PixivActivityPayload.ACTION_DOWNLOAD -> handleDownload(args)
            else -> failure(
                action = action.ifEmpty { PixivActivityPayload.ACTION_SEARCH },
                code = PixivErrorCode.INVALID_ARGUMENT,
                message = "不支持的 action，请使用 resolve / search / ranking / illust / artist / related / bookmarks / bookmark / download 之一。",
            )
        }
    }

    internal inline fun runSafely(
        action: String,
        query: String = "",
        crossinline block: suspend () -> AgentModelClient.ToolResult,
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
        } catch (cancelled: AgentRunCancelledException) {
            throw cancelled
        } catch (cancelled: CancellationException) {
            if (runController.isCancelled) {
                throw AgentRunCancelledException()
            }
            throw cancelled
        } catch (e: PixivException) {
            failure(
                action = action,
                query = query,
                code = e.code,
                message = sanitizeForLlm(e.message, 220),
            )
        } catch (t: Throwable) {
            failure(
                action = action,
                query = query,
                code = PixivErrorCode.NETWORK,
                message = sanitizeForLlm(t.message ?: "Pixiv 工具执行失败", 220),
            )
        }
    }

    internal fun failure(
        action: String,
        code: PixivErrorCode,
        message: String,
        query: String = "",
        artistCandidates: List<Pair<String, String>> = emptyList(),
    ): AgentModelClient.ToolResult {
        val cleanMsg = sanitizeForLlm(message, 220)
        val isAuthRequired = code == PixivErrorCode.AUTH_REQUIRED
        val payload = PixivActivityPayload(
            action = action,
            query = sanitizeForLlm(query, 80),
            authRequired = isAuthRequired,
            errorCode = code.name,
            errorMessage = cleanMsg,
        ).enforceBudget()
        val llmRoot = JSONObject()
            .put("ok", false)
            .put("action", action)
            .put("code", code.name)
            .put("auth_required", isAuthRequired)
            .put("message", cleanMsg)
        if (artistCandidates.isNotEmpty()) {
            val candidatesArr = JSONArray()
            for ((uid, name) in artistCandidates.take(3)) {
                candidatesArr.put(
                    JSONObject()
                        .put("artist_id", uid)
                        .put("artist", sanitizeForLlm(name, 40)),
                )
            }
            llmRoot.put("candidates", candidatesArr)
        }
        val llmJson = enforceLlmBudget(llmRoot)
        return AgentModelClient.ToolResult(
            content = llmJson,
            images = emptyList(),
            command = payload.encode(),
        )
    }

    private fun sanitizeActionName(raw: String?): String {
        val clean = raw?.trim()?.lowercase().orEmpty()
        return if (clean in VALID_ACTIONS) clean else PixivActivityPayload.ACTION_SEARCH
    }

    companion object {
        const val MAX_LLM_CONTENT_BYTES = 8 * 1024
        const val MAX_CARD_ITEMS = PixivPagingMeta.DEFAULT_BATCH_SIZE
        const val MAX_LLM_LIST_ITEMS = 12

        internal const val LLM_NATIVE_CARD_NOTE =
            "作品缩略图与交互翻页卡片已由客户端原生渲染展示，请仅用文字总结结果并可引用作品 ID 与标题，切勿在同一轮重复调用 search/ranking/artist/related/bookmarks 翻页或补搜，也切勿输出任何图片 URL 或 Markdown 图片。"
        internal const val LLM_DOWNLOAD_NOTE =
            "下载完成卡片已由客户端原生展示，请告知用户保存目录与页数即可，切勿输出任何 URI 或链接。"

        internal val DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")
        internal val ALLOWED_DURATIONS = setOf("within_last_day", "within_last_week", "within_last_month")
        private val VALID_ACTIONS = setOf(
            PixivActivityPayload.ACTION_RESOLVE,
            PixivActivityPayload.ACTION_SEARCH,
            PixivActivityPayload.ACTION_RANKING,
            PixivActivityPayload.ACTION_ILLUST,
            PixivActivityPayload.ACTION_ARTIST,
            PixivActivityPayload.ACTION_RELATED,
            PixivActivityPayload.ACTION_BOOKMARKS,
            PixivActivityPayload.ACTION_BOOKMARK,
            PixivActivityPayload.ACTION_DOWNLOAD,
        )
        private val FORBIDDEN_AUTH_ACTIONS = setOf("login", "logout", "auth", "signin", "sign_in", "oauth")
        private val FORBIDDEN_SECRET_KEYS = setOf(
            "login",
            "password",
            "passwd",
            "pwd",
            "refresh_token",
            "refreshtoken",
            "access_token",
            "accesstoken",
            "cookie",
            "cookies",
            "token",
            "authorization",
            "session",
            "session_id",
            "client_secret",
        )

        private val PIXIV_DOMAIN_REGEX = Regex(
            """(?i)\b(?:[a-z0-9-]+\.)?(?:pximg\.net|pixiv\.net)\S*""",
        )
        private val PIXIV_DOMAIN_STRIP_PATTERNS = listOf(PIXIV_DOMAIN_REGEX)

        /**
         * 清洗传给 LLM 的纯文本字段：剥离所有 URL / `pximg.net` / `pixiv.net` / `data:` / `content://` 及超长疑似 base64/token。
         */
        fun sanitizeForLlm(raw: String, maxChars: Int = 240): String =
            TextSanitizer.sanitizeForLlm(raw, maxChars, PIXIV_DOMAIN_STRIP_PATTERNS)
    }
}
