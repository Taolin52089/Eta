package io.github.qilaiwing.eta.agent.imagegen

import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiWorkflow
import io.github.qilaiwing.eta.data.model.ComfyUiAuthMode
import io.github.qilaiwing.eta.data.model.ComfyUiImageConfig
import io.github.qilaiwing.eta.data.model.ComfyUiSeedMode
import io.github.qilaiwing.eta.data.model.ComfyUiWorkflowProfile
import io.github.qilaiwing.eta.data.model.ComfyUiWorkflowTemplate
import io.github.qilaiwing.eta.data.model.ImageGenAspectRatio
import io.github.qilaiwing.eta.data.model.ImageGenResolution

/**
 * 解析后的只读 ComfyUI 运行时配置快照，由 [ImageGenRuntimeConfig.comfyUi] 持有。
 */
internal data class ComfyUiRuntimeProfile(
    val authMode: ComfyUiAuthMode = ComfyUiAuthMode.NONE,
    val basicUsername: String = "",
    val timeoutSeconds: Int = ComfyUiImageConfig.DEFAULT_TIMEOUT_SECONDS,
    val profileId: String = ComfyUiWorkflowProfile.DEFAULT_PROFILE_ID,
    val profileName: String = ComfyUiWorkflowProfile.DEFAULT_PROFILE_NAME,
    val txt2img: ComfyUiWorkflowTemplate = ComfyUiWorkflowTemplate(),
    val img2img: ComfyUiWorkflowTemplate = ComfyUiWorkflowTemplate(),
    val seedMode: ComfyUiSeedMode = ComfyUiSeedMode.RANDOM,
    val fixedSeed: Long = ComfyUiWorkflowProfile.DEFAULT_FIXED_SEED,
    val defaultNegativePrompt: String = "",
    val defaultAspectRatio: ImageGenAspectRatio = ImageGenAspectRatio.AUTO,
    val defaultResolution: ImageGenResolution = ImageGenResolution.R_1K,
    val customWidth: Int = 0,
    val customHeight: Int = 0,
    val followWorkflowSize: Boolean = false,
) {
    fun resolveCapability(): ImageGenModelCapability {
        val imageSlotCount = if (img2img.isConfigured) {
            ComfyUiWorkflow.countImagePlaceholders(img2img.taggedWorkflowJson).coerceIn(0, 4)
        } else {
            0
        }
        return ImageGenModelCapability(
            supportedResolutions = listOf(
                ImageGenResolution.R_1K,
                ImageGenResolution.R_2K,
                ImageGenResolution.R_4K,
            ),
            sendsResolutionParam = true,
            maxReferenceImages = imageSlotCount,
            supportsEdit = imageSlotCount > 0,
        )
    }

    fun isAuthReady(apiKey: String): Boolean = when (authMode) {
        ComfyUiAuthMode.NONE -> true
        ComfyUiAuthMode.BEARER -> apiKey.isNotBlank()
        ComfyUiAuthMode.BASIC -> basicUsername.isNotBlank() && apiKey.isNotBlank()
    }

    fun isReady(baseUrl: String, apiKey: String): Boolean =
        baseUrl.isNotBlank() && txt2img.isConfigured && isAuthReady(apiKey)

    companion object {
        fun fromConfig(config: ComfyUiImageConfig): ComfyUiRuntimeProfile {
            val active = config.activeProfile().normalized()
            return ComfyUiRuntimeProfile(
                authMode = config.authMode,
                basicUsername = config.basicUsername.trim(),
                timeoutSeconds = config.timeoutSeconds.coerceIn(
                    ComfyUiImageConfig.MIN_TIMEOUT_SECONDS,
                    ComfyUiImageConfig.MAX_TIMEOUT_SECONDS,
                ),
                profileId = active.id,
                profileName = active.name.trim().ifEmpty { ComfyUiWorkflowProfile.DEFAULT_PROFILE_NAME },
                txt2img = active.txt2img,
                img2img = active.img2img,
                seedMode = active.seedMode,
                fixedSeed = active.fixedSeed.coerceIn(0L, ComfyUiWorkflow.MAX_SAFE_SEED),
                defaultNegativePrompt = active.defaultNegativePrompt,
                defaultAspectRatio = active.defaultAspectRatio,
                defaultResolution = active.defaultResolution,
                customWidth = active.customWidth,
                customHeight = active.customHeight,
                followWorkflowSize = active.followWorkflowSize,
            )
        }
    }
}
