package io.github.qilaiwing.eta.agent.imagegen

import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.model.provider.CustomHeaderFilter
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import io.github.qilaiwing.eta.core.AppStrings
import io.github.qilaiwing.eta.data.model.ComfyUiImageConfig
import io.github.qilaiwing.eta.data.model.CustomHeader
import io.github.qilaiwing.eta.data.repository.ImageGenSettingsRepository
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * 原生 ComfyUI 生图协议：
 * 1. POST {baseUrl}/prompt 提交 API Format workflow（替换提示词 / seed / 宽高，必要时上传并替换 LoadImage）；
 * 2. 提交前建立 WS {ws(s)://baseUrl/ws?clientId=...}（与 /prompt 的 client_id 一致），优先等待执行事件与进度；
 *    WS 连接失败、提前断开或服务器不发送事件时自动回退到 GET {baseUrl}/history/{prompt_id} 轮询；
 * 3. 从 history.outputs 递归提取 images，GET {baseUrl}/view 下载原图字节；
 * 4. 提交成功后取消或超时时 best-effort 清理本 prompt 的队列/执行状态。
 *
 * 所有上游错误均转换为 [ImageGenException]，只保留受控错误码与安全提示，不透传响应正文。
 */
internal object ComfyUiImageClient {
    private const val DEFAULT_POLL_INTERVAL_MS = 500L
    internal const val DEFAULT_WS_CONNECT_TIMEOUT_MS = 3_000L
    internal const val DEFAULT_WS_EVENT_GRACE_MS = 3_000L
    private const val CANCEL_CLEANUP_TIMEOUT_MS = 2_000L
    private val DEFAULT_CLEANUP_EXECUTOR: (() -> Unit) -> Unit = { task ->
        try {
            Thread(Runnable { task() }, "eta-comfyui-cancel-cleanup").apply { isDaemon = true }.start()
        } catch (_: Throwable) {
            // best-effort：无法调度清理线程时静默忽略。
        }
    }
    private const val MAX_OUTPUT_IMAGES_PER_GENERATE = 16
    internal const val MAX_WORKFLOW_BYTES = 2 * 1024 * 1024
    internal const val MAX_WORKFLOW_PREVIEW_NODES = 100
    internal const val MAX_WORKFLOW_PREVIEW_FIELDS = 40
    internal const val MAX_WORKFLOW_PREVIEW_TEXT_LENGTH = 64

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val PROMPT_ID_REGEX = Regex("[A-Za-z0-9._:-]{1,128}")
    /** 版本号白名单：只保留短 ASCII 版本标识，避免把响应中的任意文本回显到界面或日志。 */
    private val VERSION_REGEX = Regex("[A-Za-z0-9][A-Za-z0-9._+-]{0,31}")
    private val SAMPLER_CLASSES = setOf("KSampler", "KSamplerAdvanced", "SamplerCustom", "SamplerCustomAdvanced")
    private val AUTO_TEXT_FIELDS = listOf("text", "prompt", "text_g", "clip_l")
    private val LINKED_TEXT_KEYS = listOf("text", "prompt")
    private val SEED_FIELDS = listOf("seed", "noise_seed")
    private val SAMPLER_LATENT_KEYS = listOf("latent_image", "latent", "samples")
    private val SAMPLER_NOISE_KEYS = listOf("noise", "noise_seed", "seed")
    private val BLOCKED_CUSTOM_HEADERS = setOf("api-revision", "content-type")

    internal data class ResolvedMapping(
        val positiveNodeId: String,
        val positiveField: String,
        val negativeNodeId: String?,
        val negativeField: String?,
        val seedNodeId: String,
        val seedField: String,
        val widthNodeId: String?,
        val widthField: String?,
        val heightNodeId: String?,
        val heightField: String?,
        val outputNodeId: String?,
        val loadImageNodeIds: List<String>,
    )

    /** 图片工作流的参数节点映射（不含输入输出之外的扩展参数）。 */
    internal data class CoreMapping(
        val positiveNodeId: String,
        val positiveField: String,
        val negativeNodeId: String?,
        val negativeField: String?,
        val seedNodeId: String,
        val seedField: String,
        val widthNodeId: String?,
        val widthField: String?,
        val heightNodeId: String?,
        val heightField: String?,
        val loadImageNodeIds: List<String>,
    )

    internal data class ComfyImageRef(
        val filename: String,
        val subfolder: String,
        val type: String,
    )

    /** 设置页节点预览：只包含有界的节点 ID、class_type 与输入字段名，不携带输入值。 */
    internal data class WorkflowNodePreview(
        val id: String,
        val classType: String,
        val inputFields: List<String>,
        val inputFieldsTruncated: Boolean = false,
    )

    internal data class WorkflowNodesPreview(
        val nodes: List<WorkflowNodePreview>,
        val totalNodeCount: Int,
        val truncated: Boolean,
    )

    internal enum class WorkflowMappingRole {
        POSITIVE,
        NEGATIVE,
        SEED,
        WIDTH,
        HEIGHT,
        OUTPUT,
        LOAD_IMAGE,
    }

    /** 当前解析后的映射摘要；field 为 null 表示该角色只按节点 ID 生效（输出节点）。 */
    internal data class WorkflowMappingEntry(
        val role: WorkflowMappingRole,
        val nodeId: String,
        val field: String?,
        val classType: String,
    )

    /** 连接测试的受控结果：仅包含版本号与设备数量，不含原始响应、设备名、路径或请求头。 */
    internal data class ComfyUiConnectionInfo(
        val version: String?,
        val deviceCount: Int,
    )

    private data class AutoSize(
        val nodeId: String,
        val widthField: String?,
        val heightField: String?,
    )

    /** 仅解析并校验 API Format 结构，不要求节点映射已完整配置（供设置页导入 workflow 时即时校验）。 */
    internal fun parseWorkflow(workflowJson: String): JSONObject {
        val cleaned = workflowJson.trim().removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) {
            throw comfyError(
                "COMFYUI_WORKFLOW_EMPTY",
                R.string.imagegen_error_comfyui_workflow_empty,
                "请先上传或粘贴 ComfyUI API Format 工作流 JSON",
            )
        }
        if (cleaned.toByteArray(Charsets.UTF_8).size > MAX_WORKFLOW_BYTES) {
            throw comfyError(
                "COMFYUI_WORKFLOW_TOO_LARGE",
                R.string.imagegen_error_comfyui_workflow_too_large,
                "工作流 JSON 超过 2 MB 上限",
            )
        }
        val root = try {
            JSONObject(cleaned)
        } catch (_: Throwable) {
            throw invalidWorkflow()
        }
        if (root.optJSONArray("nodes") != null) {
            throw comfyError(
                "COMFYUI_WORKFLOW_UI_FORMAT",
                R.string.imagegen_error_comfyui_workflow_ui_format,
                "这是 ComfyUI 界面格式工作流，请在 ComfyUI 中使用「Export (API)」导出 API Format 后再粘贴",
            )
        }
        if (root.length() == 0) throw invalidWorkflow()
        val keys = root.keys()
        var count = 0
        while (keys.hasNext()) {
            val id = keys.next()
            val node = root.optJSONObject(id) ?: throw invalidWorkflow()
            if (!node.has("class_type") && !node.has("inputs")) throw invalidWorkflow()
            count++
        }
        if (count == 0) throw invalidWorkflow()
        return root
    }

    /** 供能力声明使用：安全解析失败时视为没有参考图能力。 */
    internal fun loadImageNodeCount(workflowJson: String): Int = runCatching {
        val workflow = parseWorkflow(workflowJson)
        loadImageNodeIds(workflow).size
    }.getOrDefault(0)

    /** 设置页保存 / 试画前校验 workflow 与节点映射（不发起网络请求）。 */
    /** 解析正向/负向提示词、seed、宽高与 LoadImage 节点。 */
    internal fun resolveCoreMapping(
        workflow: JSONObject,
        positiveNodeId: String,
        positiveField: String,
        defaultTextField: String,
        negativeNodeId: String,
        negativeField: String,
        seedNodeId: String,
        seedField: String,
        defaultSeedField: String,
        widthNodeId: String,
        widthField: String,
        defaultWidthField: String,
        heightNodeId: String,
        heightField: String,
        defaultHeightField: String,
    ): CoreMapping {
        val ids = sortedNodeIds(workflow)
        fun node(id: String): JSONObject? = workflow.optJSONObject(id)
        fun inputs(id: String): JSONObject? = node(id)?.optJSONObject("inputs")
        fun classType(id: String): String = node(id)?.optString("class_type")?.trim().orEmpty()

        val samplerId = ids
            .filter { id ->
                val cls = classType(id)
                cls in SAMPLER_CLASSES || cls.contains("KSampler", ignoreCase = true)
            }
            .sortedBy { id -> if (classType(id) in SAMPLER_CLASSES) 0 else 1 }
            .firstOrNull()
        val samplerInputs = samplerId?.let(::inputs)

        val explicitPositive = positiveNodeId.trim()
        val positive: Pair<String, String> = if (explicitPositive.isNotEmpty()) {
            val field = positiveField.trim().ifEmpty { defaultTextField }
            requireInputField(workflow, explicitPositive, field)
            explicitPositive to field
        } else {
            val linked = samplerInputs?.linkNodeId("positive")
            val linkedText = linked?.let { id ->
                autoTextField(node(id) ?: JSONObject())?.let { id to it }
            }
            linkedText ?: run {
                val clipId = ids.firstOrNull { classType(it) == "CLIPTextEncode" }
                    ?: throw autoMappingFailed("positive")
                val field = autoTextField(node(clipId) ?: JSONObject())
                    ?: throw autoMappingFailed("positive")
                clipId to field
            }
        }

        val explicitNegative = negativeNodeId.trim()
        val negative: Pair<String, String>? = if (explicitNegative.isNotEmpty()) {
            val field = negativeField.trim().ifEmpty { defaultTextField }
            requireInputField(workflow, explicitNegative, field)
            explicitNegative to field
        } else {
            val linked = samplerInputs?.linkNodeId("negative")
                ?.takeIf { it != positive.first }
                ?.let { id -> autoTextField(node(id) ?: JSONObject())?.let { id to it } }
            linked ?: ids
                .firstOrNull { classType(it) == "CLIPTextEncode" && it != positive.first }
                ?.let { id -> autoTextField(node(id) ?: JSONObject())?.let { id to it } }
        }

        val explicitSeed = seedNodeId.trim()
        val seed: Pair<String, String> = if (explicitSeed.isNotEmpty()) {
            val field = seedField.trim().ifEmpty { defaultSeedField }
            requireInputField(workflow, explicitSeed, field)
            explicitSeed to field
        } else {
            autoSeed(workflow, ids, samplerId, samplerInputs) ?: throw autoMappingFailed("seed")
        }

        val explicitWidth = widthNodeId.trim()
        val explicitHeight = heightNodeId.trim()
        val autoSize = if (explicitWidth.isEmpty() || explicitHeight.isEmpty()) {
            autoSize(workflow, ids, samplerInputs)
        } else {
            null
        }
        val width: Pair<String, String>? = if (explicitWidth.isNotEmpty()) {
            val field = widthField.trim().ifEmpty { defaultWidthField }
            requireInputField(workflow, explicitWidth, field)
            explicitWidth to field
        } else {
            autoSize?.widthField?.let { autoSize.nodeId to it }
        }
        val height: Pair<String, String>? = if (explicitHeight.isNotEmpty()) {
            val field = heightField.trim().ifEmpty { defaultHeightField }
            requireInputField(workflow, explicitHeight, field)
            explicitHeight to field
        } else {
            autoSize?.heightField?.let { autoSize.nodeId to it }
        }

        return CoreMapping(
            positiveNodeId = positive.first,
            positiveField = positive.second,
            negativeNodeId = negative?.first,
            negativeField = negative?.second,
            seedNodeId = seed.first,
            seedField = seed.second,
            widthNodeId = width?.first,
            widthField = width?.second,
            heightNodeId = height?.first,
            heightField = height?.second,
            loadImageNodeIds = loadImageNodeIds(workflow),
        )
    }

    internal fun parsePromptId(rawJson: String): String {
        val root = try {
            JSONObject(rawJson)
        } catch (_: Throwable) {
            throw invalidResponse()
        }
        val promptId = (root.opt("prompt_id") as? String)?.trim().orEmpty()
        if (!PROMPT_ID_REGEX.matches(promptId)) throw invalidResponse()
        return promptId
    }

    internal fun parseHistoryEntry(rawJson: String, promptId: String): JSONObject? {
        val root = try {
            JSONObject(rawJson)
        } catch (_: Throwable) {
            throw invalidResponse()
        }
        val entry = root.optJSONObject(promptId)
        if (entry != null) return entry
        if (root.length() == 0 || root.has(promptId)) return null
        throw invalidResponse()
    }

    /**
     * 从 outputs 递归查找所有 `images` 下的图片条目；指定输出节点时只读取该节点。
     * 兼容自定义节点把 images 放在多层嵌套结构中的情况。
     */
    internal fun extractImageRefs(outputs: JSONObject, outputNodeId: String?): List<ComfyImageRef> {
        val collected = LinkedHashSet<ComfyImageRef>()

        fun collect(value: Any?, underImagesKey: Boolean) {
            when (value) {
                is JSONObject -> {
                    if (underImagesKey) {
                        val filename = (value.opt("filename") as? String)?.trim().orEmpty()
                        val subfolder = (value.opt("subfolder") as? String)?.trim().orEmpty()
                        val type = (value.opt("type") as? String)?.trim().orEmpty()
                        if (filename.isNotEmpty() && type.isNotEmpty()) {
                            collected += ComfyImageRef(filename = filename, subfolder = subfolder, type = type)
                        }
                    }
                    val keys = value.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        collect(
                            value = value.opt(key),
                            underImagesKey = underImagesKey || key.contains("image", ignoreCase = true),
                        )
                    }
                }
                is JSONArray -> {
                    for (index in 0 until value.length()) {
                        collect(value.opt(index), underImagesKey)
                    }
                }
            }
        }

        if (!outputNodeId.isNullOrBlank()) {
            outputs.optJSONObject(outputNodeId)?.let { collect(it, underImagesKey = false) }
        } else {
            val keys = outputs.keys()
            while (keys.hasNext()) {
                outputs.optJSONObject(keys.next())?.let { collect(it, underImagesKey = false) }
            }
        }
        return collected.toList()
    }

    internal fun awaitHistory(
        customHeaders: List<CustomHeader>,
        baseUrl: HttpUrl,
        promptId: String,
        runController: AgentRunController?,
        httpClient: OkHttpClient,
        deadlineNanos: Long,
        pollIntervalMs: Long,
        emptyOutputError: () -> ImageGenException = ::emptyOutput,
        timeoutError: () -> ImageGenException = ::timeout,
    ): JSONObject {
        val historyUrl = baseUrl.newBuilder()
            .addPathSegment("history")
            .addPathSegment(promptId)
            .build()
        while (true) {
            runController?.throwIfCancelled()
            val historyRequest = Request.Builder()
                .url(historyUrl)
                .applyCustomHeaders(customHeaders)
                .get()
                .build()
            val rawHistory = ImageGenClient.executeForJsonBody(
                request = historyRequest,
                label = AppStrings.get(R.string.imagegen_client_label_comfyui, "ComfyUI"),
                runController = runController,
                httpClient = httpClient,
            )
            val entry = parseHistoryEntry(rawHistory, promptId)
            if (entry != null) {
                val status = entry.optJSONObject("status")
                val statusStr = (status?.opt("status_str") as? String)?.trim()?.lowercase().orEmpty()
                if (statusStr == "error") throw executionFailed()
                val outputs = entry.optJSONObject("outputs")
                if (outputs != null && outputs.length() > 0) return outputs
                val completed = status?.optBoolean("completed", false) == true || statusStr == "success"
                if (completed) throw emptyOutputError()
            }
            val remainingNanos = deadlineNanos - System.nanoTime()
            if (remainingNanos <= 0L) throw timeoutError()
            val remainingMs = TimeUnit.NANOSECONDS.toMillis(remainingNanos).coerceAtLeast(1L)
            val delayMs = minOf(pollIntervalMs.coerceAtLeast(1L), remainingMs)
            waitForNextPoll(runController, delayMs)
        }
    }

    /**
     * 提交成功后的取消/超时清理：异步、best-effort，只针对本 prompt_id 删除排队项并请求中断，
     * 任何失败或超时都静默忽略，不阻塞调用方取消返回，也不会影响其他任务。
     */
    internal fun scheduleCancelCleanup(
        customHeaders: List<CustomHeader>,
        baseUrl: HttpUrl,
        promptId: String,
        httpClient: OkHttpClient,
        executor: ((() -> Unit) -> Unit)?,
    ) {
        val task: () -> Unit = {
            try {
                val cleanupClient = httpClient.newBuilder()
                    .callTimeout(CANCEL_CLEANUP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    .connectTimeout(CANCEL_CLEANUP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    .readTimeout(CANCEL_CLEANUP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    .writeTimeout(CANCEL_CLEANUP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                    .retryOnConnectionFailure(false)
                    .build()
                try {
                    postComfyUiCleanup(
                        client = cleanupClient,
                        baseUrl = baseUrl,
                        customHeaders = customHeaders,
                        pathSegment = "queue",
                        body = JSONObject().put("delete", JSONArray().put(promptId)).toString(),
                    )
                } catch (_: Throwable) {
                    // best-effort：队列删除失败不影响后续 interrupt 尝试。
                }
                try {
                    postComfyUiCleanup(
                        client = cleanupClient,
                        baseUrl = baseUrl,
                        customHeaders = customHeaders,
                        pathSegment = "interrupt",
                        body = JSONObject().put("prompt_id", promptId).toString(),
                    )
                } catch (_: Throwable) {
                    // best-effort：interrupt 失败或超时静默忽略。
                }
            } catch (_: Throwable) {
                // best-effort：构建清理客户端失败时静默忽略。
            }
        }
        val run = executor ?: DEFAULT_CLEANUP_EXECUTOR
        try {
            run(task)
        } catch (_: Throwable) {
            // best-effort：调度失败不影响取消/超时返回。
        }
    }

    private fun postComfyUiCleanup(
        client: OkHttpClient,
        baseUrl: HttpUrl,
        customHeaders: List<CustomHeader>,
        pathSegment: String,
        body: String,
    ) {
        val request = Request.Builder()
            .url(baseUrl.newBuilder().addPathSegment(pathSegment).build())
            .applyCustomHeaders(customHeaders)
            .header("Content-Type", "application/json")
            .post(body.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        client.newCall(request).execute().use { /* best-effort：忽略状态码与响应正文 */ }
    }

    internal fun uploadReferenceImages(
        customHeaders: List<CustomHeader>,
        baseUrl: HttpUrl,
        references: List<ImageGenInputImage>,
        runController: AgentRunController?,
        httpClient: OkHttpClient,
    ): List<String> {
        if (references.isEmpty()) return emptyList()
        val uploadUrl = baseUrl.newBuilder()
            .addPathSegment("upload")
            .addPathSegment("image")
            .build()
        return references.mapIndexed { index, ref ->
            runController?.throwIfCancelled()
            val extension = when (ref.mimeType.trim().lowercase()) {
                "image/jpeg", "image/jpg" -> "jpg"
                "image/webp" -> "webp"
                else -> "png"
            }
            val uploadFilename = "eta_ref_${UUID.randomUUID().toString().take(8)}_$index.$extension"
            val mediaType = runCatching { ref.mimeType.trim().toMediaType() }
                .getOrElse { "image/png".toMediaType() }
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("image", uploadFilename, ref.bytes.toRequestBody(mediaType))
                .addFormDataPart("overwrite", "true")
                .addFormDataPart("type", "input")
                .build()
            val uploadRequest = Request.Builder()
                .url(uploadUrl)
                .applyCustomHeaders(customHeaders)
                .post(multipart)
                .build()
            val response = ImageGenClient.executeForJsonBody(
                request = uploadRequest,
                label = AppStrings.get(R.string.imagegen_client_label_comfyui, "ComfyUI"),
                runController = runController,
                httpClient = httpClient,
            )
            parseUploadedImageName(response)
        }
    }

    private fun parseUploadedImageName(rawJson: String): String {
        val root = try {
            JSONObject(rawJson)
        } catch (_: Throwable) {
            throw invalidResponse()
        }
        val name = (root.opt("name") as? String)?.trim().orEmpty()
        val subfolder = (root.opt("subfolder") as? String)?.trim().orEmpty()
        if (
            name.isEmpty() ||
            name.length > 512 ||
            subfolder.length > 512 ||
            name.any { it.isISOControl() } ||
            subfolder.any { it.isISOControl() } ||
            !isSafeRelativePath(name) ||
            !isSafeRelativePath(subfolder)
        ) {
            throw invalidResponse()
        }
        return if (subfolder.isEmpty()) name else "$subfolder/$name"
    }

    private fun isSafeRelativePath(value: String): Boolean =
        value.split('/', '\\').none { it == ".." }

    internal fun waitForNextPoll(runController: AgentRunController?, delayMs: Long) {
        if (delayMs <= 0L) return
        if (runController != null) {
            runController.awaitRetryDelay(delayMs)
            return
        }
        try {
            Thread.sleep(delayMs)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw AgentRunCancelledException()
        }
    }

    private fun autoTextField(node: JSONObject): String? {
        val inputs = node.optJSONObject("inputs") ?: return null
        return AUTO_TEXT_FIELDS.firstOrNull { field ->
            inputs.has(field) && inputs.opt(field) is String
        }
    }

    private fun autoSeed(
        workflow: JSONObject,
        ids: List<String>,
        samplerId: String?,
        samplerInputs: JSONObject?,
    ): Pair<String, String>? {
        if (samplerId != null && samplerInputs != null) {
            SEED_FIELDS.forEach { field ->
                if (samplerInputs.has(field) && samplerInputs.opt(field) is Number) {
                    return samplerId to field
                }
            }
            SAMPLER_NOISE_KEYS.forEach { linkKey ->
                val targetId = samplerInputs.linkNodeId(linkKey) ?: return@forEach
                val targetInputs = workflow.optJSONObject(targetId)?.optJSONObject("inputs") ?: return@forEach
                SEED_FIELDS.forEach { field ->
                    if (targetInputs.has(field) && targetInputs.opt(field) is Number) {
                        return targetId to field
                    }
                }
            }
        }
        ids.forEach { id ->
            val inputs = workflow.optJSONObject(id)?.optJSONObject("inputs") ?: return@forEach
            SEED_FIELDS.forEach { field ->
                if (inputs.has(field) && inputs.opt(field) is Number) {
                    return id to field
                }
            }
        }
        return null
    }

    private fun autoSize(
        workflow: JSONObject,
        ids: List<String>,
        samplerInputs: JSONObject?,
    ): AutoSize? {
        fun fromNode(nodeId: String): AutoSize? {
            val inputs = workflow.optJSONObject(nodeId)?.optJSONObject("inputs") ?: return null
            val widthField = "width".takeIf { inputs.has(it) && inputs.opt(it) is Number }
            val heightField = "height".takeIf { inputs.has(it) && inputs.opt(it) is Number }
            if (widthField == null && heightField == null) return null
            return AutoSize(nodeId, widthField, heightField)
        }

        if (samplerInputs != null) {
            SAMPLER_LATENT_KEYS.forEach { key ->
                val targetId = samplerInputs.linkNodeId(key) ?: return@forEach
                fromNode(targetId)?.let { return it }
            }
        }
        val latentId = ids.firstOrNull { id ->
            val cls = workflow.optJSONObject(id)?.optString("class_type").orEmpty()
            cls.contains("Latent", ignoreCase = true) && fromNode(id) != null
        }
        if (latentId != null) return fromNode(latentId)
        ids.forEach { id -> fromNode(id)?.let { return it } }
        return null
    }

    private fun loadImageNodeIds(workflow: JSONObject): List<String> =
        sortedNodeIds(workflow).filter { id ->
            workflow.optJSONObject(id)
                ?.optString("class_type")
                ?.trim()
                ?.equals("LoadImage", ignoreCase = true) == true
        }

    internal fun requireInputField(workflow: JSONObject, nodeId: String, field: String) {
        val node = workflow.optJSONObject(nodeId) ?: throw mappingError("node=$nodeId")
        val inputs = node.optJSONObject("inputs") ?: throw mappingError("node=$nodeId, field=$field")
        if (!inputs.has(field)) throw mappingError("node=$nodeId, field=$field")
    }

    internal fun Request.Builder.applyCustomHeaders(customHeaders: List<CustomHeader>): Request.Builder {
        CustomHeaderFilter.sanitize(customHeaders)
            .filterNot { it.name.trim().lowercase() in BLOCKED_CUSTOM_HEADERS }
            .forEach { header -> header(header.name.trim(), header.value) }
        return this
    }

    internal fun normalizeBaseUrl(raw: String): HttpUrl =
        raw.trim().trimEnd('/').toHttpUrlOrNull()
            ?: throw ImageGenException(
                "IMAGE_GEN_INVALID_URL",
                AppStrings.get(R.string.imagegen_error_url_invalid, "接口地址格式无效"),
            )

    internal fun sortedNodeIds(workflow: JSONObject): List<String> =
        workflow.keys().asSequence().toList().sortedWith(
            compareBy<String>({ it.toLongOrNull() ?: Long.MAX_VALUE }, { it }),
        )

    /** 清理控制字符并限制预览文本长度，避免把超长或异常 workflow 内容原样带入界面。 */
    private fun boundPreviewText(raw: String): String {
        val cleaned = raw.filterNot { it.isISOControl() }.trim()
        return if (cleaned.length <= MAX_WORKFLOW_PREVIEW_TEXT_LENGTH) {
            cleaned
        } else {
            cleaned.take(MAX_WORKFLOW_PREVIEW_TEXT_LENGTH - 1) + "…"
        }
    }

    private fun JSONObject.linkNodeId(key: String): String? {
        val link = optJSONArray(key) ?: return null
        if (link.length() == 0) return null
        return when (val raw = link.opt(0)) {
            is String -> raw.trim().takeIf { it.isNotEmpty() }
            is Number -> raw.toString()
            else -> null
        }
    }

    internal fun invalidWorkflow(): ImageGenException = comfyError(
        "COMFYUI_WORKFLOW_INVALID",
        R.string.imagegen_error_comfyui_workflow_invalid,
        "ComfyUI 工作流 JSON 无效，请粘贴通过「Export (API)」导出的 API Format 工作流",
    )

    internal fun mappingError(detail: String): ImageGenException = comfyError(
        "COMFYUI_MAPPING_INVALID",
        R.string.imagegen_error_comfyui_mapping_invalid,
        "ComfyUI 节点映射无效（%1\$s）",
        detail,
    )

    internal fun autoMappingFailed(role: String): ImageGenException = comfyError(
        "COMFYUI_MAPPING_INVALID",
        R.string.imagegen_error_comfyui_auto_mapping_failed,
        "无法自动识别 ComfyUI 的 %1\$s 节点，请在节点映射中手动填写节点 ID 与字段名",
        role,
    )

    internal fun invalidResponse(): ImageGenException = comfyError(
        "COMFYUI_INVALID_RESPONSE",
        R.string.imagegen_error_comfyui_invalid_response,
        "ComfyUI 返回了无法解析的响应",
    )

    private fun systemStatsInvalid(): ImageGenException = comfyError(
        "COMFYUI_SYSTEM_STATS_INVALID",
        R.string.imagegen_error_comfyui_system_stats_invalid,
        "目标地址未返回有效的 ComfyUI 系统信息，请检查地址与 ComfyUI 服务",
    )

    internal fun emptyOutput(): ImageGenException = comfyError(
        "COMFYUI_EMPTY_OUTPUT",
        R.string.imagegen_error_comfyui_empty_output,
        "ComfyUI 已完成工作流，但输出节点没有返回图片",
    )

    internal fun executionFailed(): ImageGenException = comfyError(
        "COMFYUI_EXECUTION_FAILED",
        R.string.imagegen_error_comfyui_execution_failed,
        "ComfyUI 工作流执行失败，请检查节点连接与 ComfyUI 控制台日志",
    )

    internal fun timeout(): ImageGenException = comfyError(
        "COMFYUI_TIMEOUT",
        R.string.imagegen_error_comfyui_timeout,
        "等待 ComfyUI 生成超时，请检查服务状态或稍后重试",
    )

    internal fun comfyError(
        code: String,
        resId: Int,
        fallback: String,
        vararg args: Any,
    ): ImageGenException = ImageGenException(code, AppStrings.get(resId, fallback, *args))
}
