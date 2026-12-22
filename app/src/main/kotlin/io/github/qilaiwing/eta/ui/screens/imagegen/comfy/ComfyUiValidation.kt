package io.github.qilaiwing.eta.ui.screens.imagegen.comfy

import android.content.Context
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.imagegen.ImageGenRuntimeConfig
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiHttp
import io.github.qilaiwing.eta.data.model.ComfyUiAuthMode
import io.github.qilaiwing.eta.data.model.ComfyUiImageConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ComfyUI 设置页前端校验辅助：URL 校验涉及潜在 DNS 解析，统一调度到 [Dispatchers.IO]。
 */
internal object ComfyUiValidation {
    suspend fun validateConnection(
        context: Context,
        comfy: ComfyUiImageConfig,
        secret: String,
    ): String? {
        val (_, urlErr) = withContext(Dispatchers.IO) {
            ComfyUiHttp.validateAndNormalizeBaseUrl(comfy.baseUrl)
        }
        if (urlErr != null) return urlErr
        return validateAuth(context, comfy.authMode, comfy.basicUsername, secret)
    }

    suspend fun validateReady(
        context: Context,
        resolved: ImageGenRuntimeConfig,
    ): String? {
        val (_, urlErr) = withContext(Dispatchers.IO) {
            ComfyUiHttp.validateAndNormalizeBaseUrl(resolved.baseUrl)
        }
        if (urlErr != null) return urlErr
        val profile = resolved.comfyUi ?: return context.getString(R.string.comfyui_error_not_configured)
        validateAuth(context, profile.authMode, profile.basicUsername, resolved.apiKey)?.let { return it }
        if (!profile.txt2img.isConfigured) {
            return context.getString(R.string.comfyui_error_txt2img_not_configured)
        }
        return null
    }

    private fun validateAuth(
        context: Context,
        mode: ComfyUiAuthMode,
        basicUsername: String,
        secret: String,
    ): String? = when (mode) {
        ComfyUiAuthMode.NONE -> null
        ComfyUiAuthMode.BEARER -> if (secret.isBlank()) {
            context.getString(R.string.comfyui_error_missing_bearer_token)
        } else {
            null
        }
        ComfyUiAuthMode.BASIC -> if (basicUsername.isBlank() || secret.isBlank()) {
            context.getString(R.string.comfyui_error_missing_basic_credentials)
        } else {
            null
        }
    }
}
