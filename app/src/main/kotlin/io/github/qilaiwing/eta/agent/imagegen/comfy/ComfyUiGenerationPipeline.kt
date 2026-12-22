package io.github.qilaiwing.eta.agent.imagegen.comfy

import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.imagegen.ImageGenException
import io.github.qilaiwing.eta.agent.imagegen.ImageGenOutputImage
import io.github.qilaiwing.eta.agent.imagegen.ImageGenRequest
import io.github.qilaiwing.eta.agent.imagegen.ImageGenRuntimeConfig
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import io.github.qilaiwing.eta.core.AppStrings
import io.github.qilaiwing.eta.data.model.ComfyUiAuthMode
import io.github.qilaiwing.eta.data.model.ComfyUiSeedMode
import io.github.qilaiwing.eta.data.model.ComfyUiWorkflowProfile
import java.util.UUID
import okhttp3.OkHttpClient

/**
 * ComfyUI 端到端生图管线：
 * 1. 校验地址、认证与工作流模板（失败直接报错，绝不自动回退云端）；
 * 2. 若有参考图，先经 `/upload/image` 上传并采用服务端返回文件名；
 * 3. 对象级安全编译 Prompt JSON（严格跳过链接数组，数值占位符输出 JSON 数值）；
 * 4. 先建 WebSocket `ws://.../ws?clientId=<uuid>`，再 `POST /prompt`，失败平滑降级 1s 轮询；
 * 5. 等待完成并有界下载 `/view` 图像，整批 ≤ 48 MiB，单图 ≤ 32 MiB，实际种子回传。
 */
internal object ComfyUiGenerationPipeline {

    fun generate(
        config: ImageGenRuntimeConfig,
        request: ImageGenRequest,
        runController: AgentRunController? = null,
        httpClient: OkHttpClient = ComfyUiHttp.httpClient,
        cancelClient: OkHttpClient = if (httpClient === ComfyUiHttp.httpClient) ComfyUiHttp.cancelHttpClient else httpClient,
        pollIntervalMs: Long = ComfyUiJobMonitor.DEFAULT_POLL_INTERVAL_MS,
        wsHandshakeTimeoutMs: Long = 2_000L,
        maxBatchBytes: Int = ComfyUiHttp.MAX_BATCH_BYTES,
    ): List<ImageGenOutputImage> {
        runController?.throwIfCancelled()

        val profile = config.comfyUi ?: throw ImageGenException(
            "COMFYUI_NOT_CONFIGURED",
            AppStrings.get(R.string.comfyui_error_not_configured, "尚未配置 ComfyUI 工作流，请前往「设置 → AI 生图」导入工作流"),
        )
        val (normalizedBaseUrl, urlErr) = ComfyUiHttp.validateAndNormalizeBaseUrl(config.baseUrl)
        if (urlErr != null || normalizedBaseUrl == null) {
            throw ImageGenException("IMAGE_GEN_INVALID_URL", urlErr ?: "ComfyUI 服务地址无效")
        }

        // 按认证模式校验凭据
        val apiKey = config.apiKey.trim()
        when (profile.authMode) {
            ComfyUiAuthMode.NONE -> Unit
            ComfyUiAuthMode.BEARER -> {
                if (apiKey.isEmpty()) {
                    throw ImageGenException(
                        "IMAGE_GEN_MISSING_API_KEY",
                        AppStrings.get(R.string.comfyui_error_missing_bearer_token, "ComfyUI 已启用 Bearer 认证，请先填写访问令牌"),
                    )
                }
            }
            ComfyUiAuthMode.BASIC -> {
                if (profile.basicUsername.isBlank() || apiKey.isEmpty()) {
                    throw ImageGenException(
                        "IMAGE_GEN_MISSING_API_KEY",
                        AppStrings.get(R.string.comfyui_error_missing_basic_credentials, "ComfyUI 已启用 Basic 认证，请填写用户名和密码"),
                    )
                }
            }
        }
        val auth = ComfyUiAuthConfig(
            mode = profile.authMode,
            username = profile.basicUsername,
            secret = apiKey,
        )

        // 按是否有参考图选择文生图 / 图生图模板
        val isEdit = request.referenceImages.isNotEmpty()
        val template = if (isEdit) {
            if (!profile.img2img.isConfigured) {
                throw ImageGenException(
                    "IMAGE_GEN_EDIT_UNSUPPORTED",
                    AppStrings.get(
                        R.string.comfyui_error_img2img_not_configured,
                        "当前 ComfyUI 预设未配置图生图工作流，请在「设置 → AI 生图」导入图生图模板",
                    ),
                )
            }
            profile.img2img
        } else {
            if (!profile.txt2img.isConfigured) {
                throw ImageGenException(
                    "COMFYUI_MISSING_WORKFLOW",
                    AppStrings.get(
                        R.string.comfyui_error_txt2img_not_configured,
                        "尚未导入 ComfyUI 文生图工作流，请前往「设置 → AI 生图」导入 API 工作流 JSON",
                    ),
                )
            }
            profile.txt2img
        }

        // 确定本次执行的实际种子
        val resolvedSeed = when (profile.seedMode) {
            ComfyUiSeedMode.RANDOM -> ComfyUiWorkflow.nextRandomSeed()
            ComfyUiSeedMode.FIXED -> profile.fixedSeed.coerceIn(0L, ComfyUiWorkflow.MAX_SAFE_SEED)
        }
        val (width, height) = when {
            profile.customWidth > 0 && profile.customHeight > 0 -> {
                ComfyUiWorkflowProfile.normalizeCustomDimensions(profile.customWidth, profile.customHeight)
            }
            profile.followWorkflowSize -> {
                val native = ComfyUiWorkflow.resolveNativeSize(template)
                if (native.width != null && native.height != null) {
                    native.width to native.height
                } else {
                    val (fallbackW, fallbackH) = ComfyUiWorkflow.resolveDimensions(
                        profile.defaultAspectRatio,
                        profile.defaultResolution,
                    )
                    (native.width ?: fallbackW) to (native.height ?: fallbackH)
                }
            }
            else -> {
                ComfyUiWorkflow.resolveDimensions(request.aspectRatio, request.resolution)
            }
        }

        // 上传参考图（若有），并严格采用服务端返回的文件名
        val uploadedNames = if (isEdit) {
            request.referenceImages.mapIndexed { idx, img ->
                runController?.throwIfCancelled()
                ComfyUiHttp.uploadImage(
                    normalizedBaseUrl = normalizedBaseUrl,
                    auth = auth,
                    image = img,
                    index = idx,
                    runController = runController,
                    client = httpClient,
                ).loadImageRef
            }
        } else {
            emptyList()
        }

        // 对象级安全编译 Prompt JSON
        val compiled = ComfyUiWorkflow.compile(
            template = template,
            params = ComfyUiCompileParams(
                prompt = request.prompt,
                negativePrompt = profile.defaultNegativePrompt,
                seed = resolvedSeed,
                width = width,
                height = height,
                batchSize = request.count.coerceIn(1, 4),
                uploadedImageNames = uploadedNames,
            ),
        )

        // 先建立 WebSocket 监听再 POST /prompt，避免快速执行丢事件；握手失败自动降级 1s 轮询
        val clientId = UUID.randomUUID().toString()
        val wsSession = ComfyUiWsSession.connect(
            normalizedBaseUrl = normalizedBaseUrl,
            auth = auth,
            clientId = clientId,
            baseClient = httpClient,
            handshakeTimeoutMs = wsHandshakeTimeoutMs,
        )

        val promptId = try {
            ComfyUiHttp.enqueuePrompt(
                normalizedBaseUrl = normalizedBaseUrl,
                auth = auth,
                promptGraph = compiled.promptGraph,
                clientId = clientId,
                runController = runController,
                client = httpClient,
            )
        } catch (t: Throwable) {
            wsSession?.closeQuietly()
            throw t
        }

        val timeoutMs = profile.timeoutSeconds.toLong() * 1_000L
        val outputRefs = ComfyUiJobMonitor.awaitCompletion(
            normalizedBaseUrl = normalizedBaseUrl,
            auth = auth,
            promptId = promptId,
            wsSession = wsSession,
            timeoutMs = timeoutMs,
            runController = runController,
            httpClient = httpClient,
            cancelClient = cancelClient,
            pollIntervalMs = pollIntervalMs,
        )

        // 流式有界下载输出图像：每张图按剩余批量额度上限即时截断，绝不先下完超额整图再事后判断
        val results = mutableListOf<ImageGenOutputImage>()
        val effectiveBatchLimit = maxBatchBytes.coerceIn(1, ComfyUiHttp.MAX_BATCH_BYTES).toLong()
        var totalBytes = 0L
        for (ref in outputRefs) {
            runController?.throwIfCancelled()
            val remainingBatch = effectiveBatchLimit - totalBytes
            if (remainingBatch <= 0L) {
                throw ComfyUiHttp.batchTooLargeException()
            }
            val perImageLimit = minOf(ComfyUiHttp.MAX_IMAGE_BYTES.toLong(), remainingBatch).toInt()
            val isBatchBound = remainingBatch < ComfyUiHttp.MAX_IMAGE_BYTES.toLong()
            val (bytes, mime) = ComfyUiHttp.downloadViewImage(
                normalizedBaseUrl = normalizedBaseUrl,
                auth = auth,
                filename = ref.filename,
                subfolder = ref.subfolder,
                type = ref.type,
                runController = runController,
                client = httpClient,
                maxBytes = perImageLimit,
                isBatchBudgetBound = isBatchBound,
            )
            totalBytes += bytes.size.toLong()
            if (totalBytes > effectiveBatchLimit) {
                throw ComfyUiHttp.batchTooLargeException()
            }
            results += ImageGenOutputImage(
                bytes = bytes,
                mimeType = mime,
                seed = compiled.resolvedSeed,
            )
        }

        if (results.isEmpty()) {
            throw ImageGenException(
                "IMAGE_GEN_EMPTY_OUTPUT",
                AppStrings.get(
                    R.string.comfyui_error_empty_output,
                    "ComfyUI 任务已完成，但未产生任何可下载的图像输出（请确认工作流包含 SaveImage 或 PreviewImage 节点）",
                ),
            )
        }
        return results
    }
}
