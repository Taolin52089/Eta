package io.github.qilaiwing.eta.ui.screens.imagegen.comfy

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiAuthConfig
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiHttp
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiNodeSpec
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiObjectInfo
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import io.github.qilaiwing.eta.data.model.ComfyUiAuthMode
import io.github.qilaiwing.eta.data.model.ComfyUiImageConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class ComfyUiParamsLoadState {
    IDLE,
    LOADING,
    ONLINE,
    PARTIAL_UNKNOWN,
    OFFLINE,
}

/**
 * 独立管理 ComfyUI 节点参数弹窗的 `/object_info/{class_type}` 拉取状态与取消生命周期。
 * 仿照 [ComfyUiProbeController] 设计，不膨胀 [io.github.qilaiwing.eta.ui.screens.imagegen.ImageGenSettingsStore]。
 */
internal class ComfyUiParamsController(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    var loadState by mutableStateOf(ComfyUiParamsLoadState.IDLE)
        private set
    var specs by mutableStateOf<Map<String, ComfyUiNodeSpec>>(emptyMap())
        private set
    var unknownClassTypes by mutableStateOf<Set<String>>(emptySet())
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    val loading: Boolean
        get() = loadState == ComfyUiParamsLoadState.LOADING

    private var activeController: AgentRunController? = null
    private var activeJob: Job? = null
    private var loadedFor: String? = null

    fun cancel() {
        activeController?.cancel()
        activeController = null
        activeJob?.cancel()
        activeJob = null
        if (loadState == ComfyUiParamsLoadState.LOADING) {
            loadState = ComfyUiParamsLoadState.IDLE
        }
    }

    fun reset() {
        cancel()
        specs = emptyMap()
        unknownClassTypes = emptySet()
        errorMessage = null
        loadedFor = null
        loadState = ComfyUiParamsLoadState.IDLE
    }

    fun load(
        comfy: ComfyUiImageConfig,
        secret: String,
        classTypes: List<String>,
        forceRefresh: Boolean = false,
    ) {
        cancel()
        val normalizedBase = ComfyUiHttp.validateAndNormalizeBaseUrl(comfy.baseUrl).first ?: comfy.baseUrl.trim()
        val principalUser = if (comfy.authMode == ComfyUiAuthMode.BASIC) comfy.basicUsername.trim() else ""
        val targetKey = "$normalizedBase|${comfy.authMode.name}|$principalUser"
        if (loadedFor != targetKey) {
            specs = emptyMap()
            unknownClassTypes = emptySet()
            loadedFor = targetKey
        }
        if (classTypes.isEmpty()) {
            specs = emptyMap()
            unknownClassTypes = emptySet()
            errorMessage = null
            loadState = ComfyUiParamsLoadState.ONLINE
            return
        }

        val controller = AgentRunController()
        activeController = controller
        activeJob = scope.launch {
            loadState = ComfyUiParamsLoadState.LOADING
            errorMessage = null
            try {
                val validationErr = ComfyUiValidation.validateConnection(context, comfy, secret)
                if (validationErr != null) {
                    if (activeController !== controller) return@launch
                    specs = emptyMap()
                    unknownClassTypes = emptySet()
                    errorMessage = validationErr
                    loadState = ComfyUiParamsLoadState.OFFLINE
                    return@launch
                }
                val result = withContext(Dispatchers.IO) {
                    ComfyUiObjectInfo.fetchForClassTypes(
                        rawBaseUrl = comfy.baseUrl,
                        auth = ComfyUiAuthConfig(
                            mode = comfy.authMode,
                            username = comfy.basicUsername.trim(),
                            secret = secret.trim(),
                        ),
                        classTypes = classTypes,
                        forceRefresh = forceRefresh,
                        runController = controller,
                    )
                }
                if (activeController !== controller) return@launch
                specs = result.specs
                unknownClassTypes = result.unknownClassTypes
                errorMessage = result.errorMessage
                loadState = when {
                    !result.online -> ComfyUiParamsLoadState.OFFLINE
                    result.unknownClassTypes.isNotEmpty() -> ComfyUiParamsLoadState.PARTIAL_UNKNOWN
                    else -> ComfyUiParamsLoadState.ONLINE
                }
            } catch (_: AgentRunCancelledException) {
                // 弹窗关闭或被新请求替换时静默取消
            } catch (_: CancellationException) {
                controller.cancel()
            } catch (throwable: Throwable) {
                if (activeController !== controller) return@launch
                errorMessage = context.getString(
                    R.string.imagegen_error_test_failed,
                    throwable.javaClass.simpleName,
                )
                loadState = ComfyUiParamsLoadState.OFFLINE
            } finally {
                if (activeController === controller) {
                    activeController = null
                }
            }
        }
    }
}
