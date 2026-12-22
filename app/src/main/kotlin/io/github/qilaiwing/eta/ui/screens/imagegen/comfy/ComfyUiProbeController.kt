package io.github.qilaiwing.eta.ui.screens.imagegen.comfy

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.imagegen.ImageGenException
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiAuthConfig
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiConnectionProbe
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import io.github.qilaiwing.eta.data.model.ComfyUiImageConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 独立管理 ComfyUI 连接探测的协程生命周期与状态，避免膨胀 [io.github.qilaiwing.eta.ui.screens.imagegen.ImageGenSettingsStore]。
 */
internal class ComfyUiProbeController(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    var probing by mutableStateOf(false)
        private set
    var summary by mutableStateOf<String?>(null)
        private set

    private var activeController: AgentRunController? = null
    private var activeJob: Job? = null

    fun clearSummary() {
        summary = null
    }

    fun cancel() {
        activeController?.cancel()
        activeController = null
        activeJob?.cancel()
        activeJob = null
        probing = false
    }

    fun probe(
        comfy: ComfyUiImageConfig,
        secret: String,
        onClearFeedback: () -> Unit,
        onError: (String) -> Unit,
    ) {
        if (probing) return
        probing = true
        summary = null
        onClearFeedback()
        val controller = AgentRunController()
        activeController = controller
        activeJob = scope.launch {
            try {
                val validationErr = ComfyUiValidation.validateConnection(context, comfy, secret)
                if (validationErr != null) {
                    onError(validationErr)
                    return@launch
                }
                val result = withContext(Dispatchers.IO) {
                    ComfyUiConnectionProbe.probe(
                        rawBaseUrl = comfy.baseUrl,
                        auth = ComfyUiAuthConfig(
                            mode = comfy.authMode,
                            username = comfy.basicUsername.trim(),
                            secret = secret.trim(),
                        ),
                        runController = controller,
                    )
                }
                summary = result.formatSummary()
            } catch (_: AgentRunCancelledException) {
                // 页面离开或主动取消时不报错。
            } catch (_: CancellationException) {
                controller.cancel()
            } catch (e: ImageGenException) {
                onError(e.message)
            } catch (throwable: Throwable) {
                onError(
                    context.getString(
                        R.string.imagegen_error_test_failed,
                        throwable.javaClass.simpleName,
                    ),
                )
            } finally {
                if (activeController === controller) {
                    activeController = null
                }
                probing = false
            }
        }
    }
}
