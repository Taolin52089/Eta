package io.github.qilaiwing.eta.agent.imagegen.comfy

import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.imagegen.ImageGenException
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import io.github.qilaiwing.eta.core.AppStrings
import java.util.Locale
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal data class ComfyUiProbeResult(
    val comfyVersion: String? = null,
    val deviceName: String? = null,
    val deviceType: String? = null,
    val vramTotalBytes: Long? = null,
    val vramFreeBytes: Long? = null,
) {
    fun formatSummary(): String {
        val parts = mutableListOf<String>()
        comfyVersion?.takeIf { it.isNotBlank() }?.let { parts += "ComfyUI $it" }
        val devLabel = listOfNotNull(
            deviceName?.takeIf { it.isNotBlank() },
            deviceType?.takeIf { it.isNotBlank() && deviceName.isNullOrBlank() },
        ).firstOrNull()
        if (devLabel != null) parts += devLabel
        if (vramTotalBytes != null && vramTotalBytes > 0L) {
            val totalGb = vramTotalBytes / (1024.0 * 1024.0 * 1024.0)
            val freePart = if (vramFreeBytes != null && vramFreeBytes >= 0L) {
                val freeGb = vramFreeBytes / (1024.0 * 1024.0 * 1024.0)
                String.format(Locale.US, "%.1f / %.1f GB VRAM", freeGb, totalGb)
            } else {
                String.format(Locale.US, "%.1f GB VRAM", totalGb)
            }
            parts += freePart
        }
        return parts.joinToString(" · ").ifBlank { "ComfyUI" }
    }
}

/**
 * ComfyUI 连通性探测（`GET /system_stats`）。
 *
 * P0 约束：仅提取 `system.comfyui_version` 与 `devices[0]`（判空），
 * 绝不读取、保存、记录或在 UI 中展示 `system.argv`。
 */
internal object ComfyUiConnectionProbe {
    private const val MAX_STAT_FIELD_CHARS = 120

    fun probe(
        rawBaseUrl: String,
        auth: ComfyUiAuthConfig,
        runController: AgentRunController? = null,
        client: OkHttpClient = ComfyUiHttp.httpClient,
    ): ComfyUiProbeResult {
        val (normalizedBaseUrl, urlErr) = ComfyUiHttp.validateAndNormalizeBaseUrl(rawBaseUrl)
        if (urlErr != null || normalizedBaseUrl == null) {
            throw ImageGenException("IMAGE_GEN_INVALID_URL", urlErr ?: "ComfyUI 服务地址无效")
        }
        val request = with(ComfyUiHttp) {
            Request.Builder()
                .url("$normalizedBaseUrl/system_stats")
                .applyComfyAuth(auth)
                .get()
                .build()
        }
        val rawBody = ComfyUiHttp.executeJsonRequest(request, runController, client)
        return parseSystemStats(rawBody)
    }

    internal fun parseSystemStats(rawJson: String): ComfyUiProbeResult {
        val root = runCatching { JSONObject(rawJson) }.getOrElse {
            throw ImageGenException(
                "COMFYUI_INVALID_STATS",
                AppStrings.get(R.string.comfyui_error_invalid_system_stats, "ComfyUI /system_stats 返回格式异常"),
            )
        }
        val system = root.optJSONObject("system")
        // 严格只取 comfyui_version，绝不读取 system.argv
        val version = ComfyUiHttp.sanitizeControlChars(system?.optString("comfyui_version"))
            .take(MAX_STAT_FIELD_CHARS)
            .takeIf { it.isNotEmpty() }

        val firstDevice = root.optJSONArray("devices")?.optJSONObject(0)
        val deviceName = ComfyUiHttp.sanitizeControlChars(firstDevice?.optString("name"))
            .take(MAX_STAT_FIELD_CHARS)
            .takeIf { it.isNotEmpty() }
        val deviceType = ComfyUiHttp.sanitizeControlChars(firstDevice?.optString("type"))
            .take(MAX_STAT_FIELD_CHARS)
            .takeIf { it.isNotEmpty() }
        val vramTotal = firstDevice?.takeIf { it.has("vram_total") && !it.isNull("vram_total") }
            ?.optLong("vram_total", -1L)
            ?.takeIf { it >= 0L }
        val vramFree = firstDevice?.takeIf { it.has("vram_free") && !it.isNull("vram_free") }
            ?.optLong("vram_free", -1L)
            ?.takeIf { it >= 0L }

        return ComfyUiProbeResult(
            comfyVersion = version,
            deviceName = deviceName,
            deviceType = deviceType,
            vramTotalBytes = vramTotal,
            vramFreeBytes = vramFree,
        )
    }
}
