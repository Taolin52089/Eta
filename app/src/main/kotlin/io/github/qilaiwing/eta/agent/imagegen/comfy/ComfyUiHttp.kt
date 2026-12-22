package io.github.qilaiwing.eta.agent.imagegen.comfy

import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.imagegen.GeneratedImageStore
import io.github.qilaiwing.eta.agent.imagegen.ImageGenException
import io.github.qilaiwing.eta.agent.imagegen.ImageGenInputImage
import io.github.qilaiwing.eta.agent.model.provider.AgentHttpClient
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import io.github.qilaiwing.eta.core.AppStrings
import io.github.qilaiwing.eta.data.model.ComfyUiAuthMode
import io.github.qilaiwing.eta.data.repository.ImageGenSettingsRepository
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

internal data class ComfyUiAuthConfig(
    val mode: ComfyUiAuthMode,
    val username: String = "",
    val secret: String = "",
) {
    override fun toString(): String =
        "ComfyUiAuthConfig(mode=$mode, username=${if (username.isBlank()) "" else "***"}, secret=***)"
}

internal data class ComfyUiUploadedImage(
    val name: String,
    val subfolder: String = "",
    val type: String = "input",
) {
    /** ComfyUI LoadImage 输入字段使用 `subfolder/name` 或直接 `name`。 */
    val loadImageRef: String
        get() = if (subfolder.isBlank()) name else "$subfolder/$name"
}

/**
 * ComfyUI 专用 HTTP 协议与安全工具层。
 *
 * - 复用 [ImageGenSettingsRepository.validateEndpointUrl] 并额外拒绝 userinfo / query / fragment；
 * - 禁用 3xx 重定向，绝不做 trustAllCerts；
 * - 凭据直接经 Authorization 头注入，绝不经过 CustomHeaderFilter；
 * - 所有读取有严格内存上限且边读边查 [AgentRunController.throwIfCancelled]。
 */
internal object ComfyUiHttp {
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    const val MAX_ERROR_BODY_BYTES = 16 * 1024
    const val MAX_JSON_BYTES = 8 * 1024 * 1024
    const val MAX_IMAGE_BYTES = 32 * 1024 * 1024
    const val MAX_BATCH_BYTES = 48 * 1024 * 1024
    const val MAX_ERROR_MESSAGE_CHARS = 200

    /** ComfyUI 认证 HTTP 客户端：禁用重定向与自动重试，支持长尾轮询/下载。 */
    internal val httpClient: OkHttpClient by lazy {
        AgentHttpClient.client.newBuilder()
            .connectTimeout(15_000L, TimeUnit.MILLISECONDS)
            .readTimeout(60_000L, TimeUnit.MILLISECONDS)
            .writeTimeout(60_000L, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }

    /** 独立取消专用短超时客户端，避免阻塞退出流程。 */
    internal val cancelHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(5_000L, TimeUnit.MILLISECONDS)
            .readTimeout(5_000L, TimeUnit.MILLISECONDS)
            .writeTimeout(5_000L, TimeUnit.MILLISECONDS)
            .build()
    }

    /**
     * 校验并规范化 ComfyUI 服务地址：
     * 1. 复用 [ImageGenSettingsRepository.validateEndpointUrl]（允许本机/私网 HTTP，公网强制 HTTPS）；
     * 2. 额外严格拒绝 userinfo、query、fragment。
     */
    fun validateAndNormalizeBaseUrl(rawUrl: String): Pair<String?, String?> {
        val trimmed = rawUrl.trim()
        ImageGenSettingsRepository.validateEndpointUrl(trimmed)?.let { err ->
            return null to err
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return null to AppStrings.get(R.string.imagegen_error_url_invalid, "接口地址格式无效")
        if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null ||
            trimmed.contains('?') || trimmed.contains('#')
        ) {
            return null to AppStrings.get(
                R.string.comfyui_error_url_disallowed_parts,
                "ComfyUI 地址不能包含用户名/密码、查询参数（?）或锚点（#）",
            )
        }
        val normalized = trimmed.trimEnd('/')
        if (normalized.toHttpUrlOrNull() == null) {
            return null to AppStrings.get(R.string.imagegen_error_url_invalid, "接口地址格式无效")
        }
        return normalized to null
    }

    /**
     * 判断地址是否为非回环局域网/私网地址（用于 Android SDK ≥ 37 的 ACCESS_LOCAL_NETWORK 授权引导）。
     * 纯静态解析不发起 DNS，避免在主线程阻塞。
     */
    fun isPrivateNetworkUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        val host = runCatching { URI(trimmed).host }.getOrNull()
            ?.trim()
            ?.removePrefix("[")
            ?.removeSuffix("]")
            ?.lowercase()
            ?: return false
        if (host.isEmpty()) return false
        if (host == "localhost" || host == "127.0.0.1" || host == "::1") return false
        if (host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home.arpa")) return true
        // 无点单标签主机名（如 http://comfy-pc:8188、http://nas:8188）视为局域网主机
        if (!host.contains('.') && !host.contains(':')) return true
        if (isPrivateIpv4Literal(host)) return true
        if (host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd")) {
            return host.contains(':')
        }
        return false
    }

    private fun isPrivateIpv4Literal(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val a = octets[0]
        val b = octets[1]
        return when {
            a == 10 -> true
            a == 100 && b in 64..127 -> true // RFC 6598 CGNAT / Tailscale
            a == 172 && b in 16..31 -> true
            a == 192 && b == 168 -> true
            a == 169 && b == 254 -> true
            else -> false
        }
    }

    fun buildWebSocketUrl(normalizedBaseUrl: String, clientId: String): String {
        val wsBase = when {
            normalizedBaseUrl.startsWith("https://", ignoreCase = true) ->
                "wss://" + normalizedBaseUrl.substring("https://".length)
            normalizedBaseUrl.startsWith("http://", ignoreCase = true) ->
                "ws://" + normalizedBaseUrl.substring("http://".length)
            else -> normalizedBaseUrl
        }.trimEnd('/')
        val encodedClientId = URLEncoder.encode(clientId, Charsets.UTF_8.name())
        return "$wsBase/ws?clientId=$encodedClientId"
    }

    fun Request.Builder.applyComfyAuth(auth: ComfyUiAuthConfig): Request.Builder {
        when (auth.mode) {
            ComfyUiAuthMode.NONE -> Unit
            ComfyUiAuthMode.BEARER -> {
                if (auth.secret.isNotBlank()) {
                    header("Authorization", "Bearer ${auth.secret}")
                }
            }
            ComfyUiAuthMode.BASIC -> {
                if (auth.username.isNotBlank() || auth.secret.isNotBlank()) {
                    header("Authorization", Credentials.basic(auth.username, auth.secret, Charsets.UTF_8))
                }
            }
        }
        return this
    }

    fun uploadImage(
        normalizedBaseUrl: String,
        auth: ComfyUiAuthConfig,
        image: ImageGenInputImage,
        index: Int,
        runController: AgentRunController?,
        client: OkHttpClient = httpClient,
    ): ComfyUiUploadedImage {
        runController?.throwIfCancelled()
        val ext = when (image.mimeType.lowercase()) {
            "image/jpeg" -> "jpg"
            "image/webp" -> "webp"
            else -> "png"
        }
        val requestTag = UUID.randomUUID().toString().take(8)
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart(
                "image",
                "eta_ref_${requestTag}_$index.$ext",
                image.bytes.toRequestBody(image.mimeType.toMediaType()),
            )
            .addFormDataPart("type", "input")
            .addFormDataPart("overwrite", "true")
            .build()
        val request = Request.Builder()
            .url("$normalizedBaseUrl/upload/image")
            .applyComfyAuth(auth)
            .post(body)
            .build()
        val rawText = executeJsonRequest(request, runController, client)
        val json = runCatching { JSONObject(rawText) }.getOrNull()
            ?: throw ImageGenException(
                "COMFYUI_UPLOAD_INVALID_RESPONSE",
                AppStrings.get(R.string.comfyui_error_upload_failed, "ComfyUI 参考图上传返回格式异常"),
            )
        val name = json.optString("name").trim()
        if (name.isEmpty()) {
            throw ImageGenException(
                "COMFYUI_UPLOAD_MISSING_NAME",
                AppStrings.get(R.string.comfyui_error_upload_failed, "ComfyUI 参考图上传未返回文件名"),
            )
        }
        return ComfyUiUploadedImage(
            name = name,
            subfolder = json.optString("subfolder").trim(),
            type = json.optString("type").trim().ifEmpty { "input" },
        )
    }

    fun enqueuePrompt(
        normalizedBaseUrl: String,
        auth: ComfyUiAuthConfig,
        promptGraph: JSONObject,
        clientId: String,
        runController: AgentRunController?,
        client: OkHttpClient = httpClient,
    ): String {
        runController?.throwIfCancelled()
        val payload = JSONObject()
            .put("prompt", promptGraph)
            .put("client_id", clientId)
            .toString()
        val request = Request.Builder()
            .url("$normalizedBaseUrl/prompt")
            .applyComfyAuth(auth)
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val rawText = executeJsonRequest(request, runController, client)
        val root = runCatching { JSONObject(rawText) }.getOrNull()
            ?: throw ImageGenException(
                "COMFYUI_INVALID_PROMPT_RESPONSE",
                AppStrings.get(R.string.comfyui_error_prompt_invalid_response, "ComfyUI 提交任务返回格式异常"),
            )
        val nodeErrors = root.optJSONObject("node_errors")
        if (nodeErrors != null && nodeErrors.length() > 0) {
            val detail = extractNodeErrorsSummary(nodeErrors)
            throw ImageGenException(
                "COMFYUI_NODE_ERRORS",
                AppStrings.get(
                    R.string.comfyui_error_node_validation,
                    "ComfyUI 工作流节点校验失败：%1\$s",
                    detail,
                ),
            )
        }
        val promptId = root.optString("prompt_id").trim()
        if (promptId.isEmpty()) {
            throw ImageGenException(
                "COMFYUI_MISSING_PROMPT_ID",
                AppStrings.get(R.string.comfyui_error_missing_prompt_id, "ComfyUI 未返回任务 ID（prompt_id）"),
            )
        }
        return promptId
    }

    fun fetchHistory(
        normalizedBaseUrl: String,
        auth: ComfyUiAuthConfig,
        promptId: String,
        runController: AgentRunController?,
        client: OkHttpClient = httpClient,
    ): JSONObject {
        val encodedId = URLEncoder.encode(promptId, Charsets.UTF_8.name())
        val request = Request.Builder()
            .url("$normalizedBaseUrl/history/$encodedId")
            .applyComfyAuth(auth)
            .get()
            .build()
        val rawText = executeJsonRequest(request, runController, client)
        return runCatching { JSONObject(rawText) }.getOrElse {
            throw ImageGenException(
                "COMFYUI_HISTORY_INVALID",
                AppStrings.get(R.string.comfyui_error_history_invalid, "ComfyUI 任务历史返回格式异常"),
            )
        }
    }

    fun fetchQueue(
        normalizedBaseUrl: String,
        auth: ComfyUiAuthConfig,
        runController: AgentRunController?,
        client: OkHttpClient = httpClient,
    ): JSONObject? {
        runController?.throwIfCancelled()
        val request = Request.Builder()
            .url("$normalizedBaseUrl/queue")
            .applyComfyAuth(auth)
            .get()
            .build()
        return try {
            val rawText = executeJsonRequest(request, runController, client)
            JSONObject(rawText)
        } catch (e: AgentRunCancelledException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    fun downloadViewImage(
        normalizedBaseUrl: String,
        auth: ComfyUiAuthConfig,
        filename: String,
        subfolder: String,
        type: String,
        runController: AgentRunController?,
        client: OkHttpClient = httpClient,
        maxBytes: Int = MAX_IMAGE_BYTES,
        isBatchBudgetBound: Boolean = false,
    ): Pair<ByteArray, String> {
        runController?.throwIfCancelled()
        val effectiveLimit = maxBytes.coerceAtMost(MAX_IMAGE_BYTES)
        if (effectiveLimit <= 0) {
            throw tooLargeException(isImage = true, isBatchBudgetBound = isBatchBudgetBound)
        }
        val baseHttpUrl = "$normalizedBaseUrl/view".toHttpUrlOrNull()
            ?: throw ImageGenException(
                "IMAGE_GEN_INVALID_URL",
                AppStrings.get(R.string.imagegen_error_url_invalid, "接口地址格式无效"),
            )
        val url = baseHttpUrl.newBuilder()
            .addQueryParameter("filename", filename)
            .addQueryParameter("subfolder", subfolder)
            .addQueryParameter("type", type)
            .build()
        val request = Request.Builder()
            .url(url)
            .applyComfyAuth(auth)
            .get()
            .build()
        val call = ensureNoRedirectClient(client).newCall(request)
        val binding = runController?.register { call.cancel() }
        try {
            call.execute().use { response ->
                if (response.isRedirect) {
                    throw ImageGenException(
                        code = "HTTP_${response.code}_REDIRECT_BLOCKED",
                        message = AppStrings.get(
                            R.string.imagegen_error_redirect_blocked,
                            "%1\$s 接口返回重定向（HTTP %2\$d），出于凭据安全已拦截，请检查 Base URL 是否准确",
                            "ComfyUI",
                            response.code,
                        ),
                        httpCode = response.code,
                    )
                }
                if (!response.isSuccessful) {
                    throw ImageGenException(
                        "IMAGE_DOWNLOAD_FAILED",
                        AppStrings.get(
                            R.string.imagegen_error_download_http,
                            "下载生成图片失败（HTTP %1\$d）",
                            response.code,
                        ),
                        response.code,
                    )
                }
                val bytes = readBoundedBytes(
                    response = response,
                    maxBytes = effectiveLimit,
                    runController = runController,
                    isImage = true,
                    isBatchBudgetBound = isBatchBudgetBound,
                )
                if (bytes.isEmpty()) {
                    throw ImageGenException(
                        "IMAGE_DOWNLOAD_EMPTY",
                        AppStrings.get(R.string.imagegen_error_download_empty, "下载的图片内容为空"),
                    )
                }
                val headerMime = response.header("Content-Type")?.substringBefore(';')?.trim().orEmpty()
                return bytes to GeneratedImageStore.normalizeMimeType(headerMime, bytes)
            }
        } catch (e: IOException) {
            if (runController?.isCancelled == true) {
                throw AgentRunCancelledException()
            }
            throw ImageGenException(
                "IMAGE_DOWNLOAD_ERROR",
                AppStrings.get(R.string.imagegen_error_download_network, "下载生成图片时发生网络错误"),
            )
        } finally {
            binding?.close()
        }
    }

    /**
     * P0 原子取消协议：
     * 1. 优先调用 `POST /api/jobs/{prompt_id}/cancel`（ComfyUI 新版原子取消接口）；
     * 2. 若返回 404/405（旧版 ComfyUI），降级发送 `POST /queue {"delete":[prompt_id]}`，
     *    且仅在观测到本任务正在 executing 时发送 `POST /interrupt {"prompt_id": prompt_id}`；
     * 3. 绝对禁止向 `/interrupt` 发送空 body！
     */
    fun cancelPrompt(
        normalizedBaseUrl: String,
        auth: ComfyUiAuthConfig,
        promptId: String,
        observedExecuting: Boolean,
        client: OkHttpClient = cancelHttpClient,
    ) {
        if (promptId.isBlank()) return
        val safeClient = ensureNoRedirectClient(client)
        val encodedId = URLEncoder.encode(promptId, Charsets.UTF_8.name())
        val cancelReq = Request.Builder()
            .url("$normalizedBaseUrl/api/jobs/$encodedId/cancel")
            .applyComfyAuth(auth)
            .header("Content-Type", "application/json")
            .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val cancelCode = runCatching {
            safeClient.newCall(cancelReq).execute().use { it.code }
        }.getOrNull() ?: return

        if (cancelCode in 200..299) return
        if (cancelCode != 404 && cancelCode != 405) return

        // 降级路径（旧版 ComfyUI）：先从等待队列删除，再仅于 executing 时带 prompt_id 中断
        val deleteBody = JSONObject()
            .put("delete", JSONArray().put(promptId))
            .toString()
        val queueDeleteReq = Request.Builder()
            .url("$normalizedBaseUrl/queue")
            .applyComfyAuth(auth)
            .header("Content-Type", "application/json")
            .post(deleteBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        runCatching {
            safeClient.newCall(queueDeleteReq).execute().use { }
        }

        if (observedExecuting) {
            val interruptBody = JSONObject()
                .put("prompt_id", promptId)
                .toString()
            val interruptReq = Request.Builder()
                .url("$normalizedBaseUrl/interrupt")
                .applyComfyAuth(auth)
                .header("Content-Type", "application/json")
                .post(interruptBody.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            runCatching {
                safeClient.newCall(interruptReq).execute().use { }
            }
        }
    }

    internal fun ensureNoRedirectClient(client: OkHttpClient): OkHttpClient =
        if (!client.followRedirects && !client.followSslRedirects) {
            client
        } else {
            client.newBuilder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build()
        }

    internal fun batchTooLargeException(): ImageGenException = ImageGenException(
        "IMAGE_BATCH_TOO_LARGE",
        AppStrings.get(
            R.string.imagegen_error_batch_too_large,
            "本次生成的图片总体积超出安全内存预算，请减少单次生成张数或降低分辨率",
        ),
    )

    internal fun executeJsonRequest(
        request: Request,
        runController: AgentRunController?,
        client: OkHttpClient,
    ): String {
        val call = ensureNoRedirectClient(client).newCall(request)
        val binding = runController?.register { call.cancel() }
        try {
            call.execute().use { response ->
                if (response.isRedirect) {
                    throw ImageGenException(
                        code = "HTTP_${response.code}_REDIRECT_BLOCKED",
                        message = AppStrings.get(
                            R.string.imagegen_error_redirect_blocked,
                            "%1\$s 接口返回重定向（HTTP %2\$d），出于凭据安全已拦截，请检查 Base URL 是否准确",
                            "ComfyUI",
                            response.code,
                        ),
                        httpCode = response.code,
                    )
                }
                if (!response.isSuccessful) {
                    val errorBody = readBoundedText(response, MAX_ERROR_BODY_BYTES, runController, truncateOnLimit = true)
                    throw buildComfyHttpException(response.code, errorBody)
                }
                val raw = readBoundedText(response, MAX_JSON_BYTES, runController, truncateOnLimit = false)
                if (raw.isBlank()) {
                    throw ImageGenException(
                        "IMAGE_GEN_EMPTY_BODY",
                        AppStrings.get(R.string.imagegen_error_empty_body, "%1\$s 返回了空响应", "ComfyUI"),
                    )
                }
                return raw
            }
        } catch (e: IOException) {
            if (runController?.isCancelled == true) {
                throw AgentRunCancelledException()
            }
            throw ImageGenException(
                "IMAGE_GEN_NETWORK_ERROR",
                AppStrings.get(R.string.imagegen_error_network, "%1\$s 请求失败：网络连接异常或超时", "ComfyUI"),
            )
        } finally {
            binding?.close()
        }
    }

    internal fun readBoundedText(
        response: Response,
        maxBytes: Int,
        runController: AgentRunController?,
        truncateOnLimit: Boolean,
    ): String {
        val bytes = readBoundedBytes(
            response = response,
            maxBytes = maxBytes,
            runController = runController,
            isImage = false,
            truncateOnLimit = truncateOnLimit,
        )
        return String(bytes, Charsets.UTF_8)
    }

    private fun readBoundedBytes(
        response: Response,
        maxBytes: Int,
        runController: AgentRunController?,
        isImage: Boolean,
        truncateOnLimit: Boolean = false,
        isBatchBudgetBound: Boolean = false,
    ): ByteArray {
        val body = response.body
        val declaredLength = body.contentLength()
        if (!truncateOnLimit && declaredLength > maxBytes) {
            throw tooLargeException(isImage, isBatchBudgetBound)
        }
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        body.byteStream().use { input ->
            while (true) {
                runController?.throwIfCancelled()
                val read = input.read(buffer)
                if (read <= 0) break
                val remaining = maxBytes - out.size()
                if (remaining <= 0) {
                    if (truncateOnLimit) break
                    throw tooLargeException(isImage, isBatchBudgetBound)
                }
                val toWrite = minOf(read, remaining)
                out.write(buffer, 0, toWrite)
                if (toWrite < read) {
                    if (truncateOnLimit) break
                    throw tooLargeException(isImage, isBatchBudgetBound)
                }
            }
        }
        return out.toByteArray()
    }

    private fun tooLargeException(
        isImage: Boolean,
        isBatchBudgetBound: Boolean = false,
    ): ImageGenException = when {
        isImage && isBatchBudgetBound -> batchTooLargeException()
        isImage -> ImageGenException(
            "IMAGE_TOO_LARGE",
            AppStrings.get(R.string.imagegen_error_image_too_large, "生成的图片体积过大，超过本地缓存限制"),
        )
        else -> ImageGenException(
            "IMAGE_GEN_RESPONSE_TOO_LARGE",
            AppStrings.get(R.string.imagegen_error_response_too_large, "服务端返回数据过大，超出本地安全限制"),
        )
    }

    private fun buildComfyHttpException(httpCode: Int, rawBody: String): ImageGenException {
        val parsed = runCatching { JSONObject(rawBody) }.getOrNull()
        val errorObj = parsed?.optJSONObject("error")
        val nodeErrors = parsed?.optJSONObject("node_errors")
        val detail = when {
            nodeErrors != null && nodeErrors.length() > 0 -> extractNodeErrorsSummary(nodeErrors)
            errorObj != null -> {
                val type = sanitizeControlChars(errorObj.optString("type"))
                val msg = sanitizeControlChars(errorObj.optString("message"))
                val details = sanitizeControlChars(errorObj.optString("details"))
                listOf(type, msg, details).filter { it.isNotEmpty() }.joinToString(": ")
                    .take(MAX_ERROR_MESSAGE_CHARS)
            }
            else -> ""
        }
        val message = when {
            httpCode == 401 -> AppStrings.get(R.string.comfyui_error_http_unauthorized, "ComfyUI 认证失败（HTTP 401），请检查认证模式与令牌")
            httpCode == 403 -> AppStrings.get(R.string.comfyui_error_http_forbidden, "ComfyUI 拒绝访问（HTTP 403），请检查反代权限")
            detail.isNotEmpty() -> AppStrings.get(
                R.string.comfyui_error_http_with_detail,
                "ComfyUI 请求失败（HTTP %1\$d）：%2\$s",
                httpCode,
                detail,
            )
            else -> AppStrings.get(
                R.string.comfyui_error_http_generic,
                "ComfyUI 请求失败（HTTP %1\$d）",
                httpCode,
            )
        }
        return ImageGenException(code = "COMFYUI_HTTP_$httpCode", message = message, httpCode = httpCode)
    }

    private fun extractNodeErrorsSummary(nodeErrors: JSONObject): String {
        val parts = mutableListOf<String>()
        val keys = nodeErrors.keys()
        while (keys.hasNext() && parts.size < 3) {
            val nodeId = sanitizeControlChars(keys.next())
            val entry = nodeErrors.optJSONObject(nodeId) ?: continue
            val classType = sanitizeControlChars(entry.optString("class_type"))
            val errors = entry.optJSONArray("errors")
            val firstMsg = errors?.optJSONObject(0)?.let { e ->
                val m = sanitizeControlChars(e.optString("message"))
                val d = sanitizeControlChars(e.optString("details"))
                listOf(m, d).filter { it.isNotEmpty() }.joinToString(" - ")
            }.orEmpty()
            val header = if (classType.isNotEmpty()) "$nodeId($classType)" else nodeId
            parts += if (firstMsg.isNotEmpty()) "$header: $firstMsg" else header
        }
        return parts.joinToString("; ").take(MAX_ERROR_MESSAGE_CHARS)
    }

    internal fun sanitizeControlChars(raw: String?): String {
        if (raw.isNullOrEmpty()) return ""
        val sb = StringBuilder(raw.length)
        var lastWasSpace = false
        for (ch in raw) {
            val code = ch.code
            val cleaned = when {
                code < 0x20 || code == 0x7F -> ' '
                else -> ch
            }
            if (cleaned == ' ') {
                if (!lastWasSpace && sb.isNotEmpty()) {
                    sb.append(' ')
                    lastWasSpace = true
                }
            } else {
                sb.append(cleaned)
                lastWasSpace = false
            }
        }
        return sb.toString().trim()
    }
}
