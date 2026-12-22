package io.github.qilaiwing.eta.agent.imagegen.comfy

import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.imagegen.ImageGenException
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import io.github.qilaiwing.eta.core.AppStrings
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject

internal data class ComfyUiOutputRef(
    val filename: String,
    val subfolder: String = "",
    val type: String = "output",
)

internal sealed interface ComfyUiHistoryParseResult {
    data object Pending : ComfyUiHistoryParseResult
    data class Completed(val images: List<ComfyUiOutputRef>) : ComfyUiHistoryParseResult
    data class Failed(val code: String, val message: String) : ComfyUiHistoryParseResult
}

internal class ComfyUiWsSession private constructor(
    private val webSocket: WebSocket,
    private val events: LinkedBlockingQueue<WsSignal>,
    private val closed: AtomicBoolean,
) {
    internal sealed interface WsSignal {
        data class Message(val text: String) : WsSignal
        data object Closed : WsSignal
    }

    val isClosed: Boolean
        get() = closed.get()

    fun poll(timeoutMs: Long): WsSignal? =
        events.poll(timeoutMs.coerceAtLeast(1L), TimeUnit.MILLISECONDS)

    fun wakeForCancel() {
        closed.set(true)
        events.offer(WsSignal.Closed)
        runCatching { webSocket.cancel() }
    }

    fun closeQuietly() {
        closed.set(true)
        runCatching { webSocket.close(1000, "done") }
    }

    companion object {
        private const val MAX_QUEUED_EVENTS = 256

        fun connect(
            normalizedBaseUrl: String,
            auth: ComfyUiAuthConfig,
            clientId: String,
            baseClient: OkHttpClient,
            handshakeTimeoutMs: Long = 2_000L,
        ): ComfyUiWsSession? {
            val wsUrl = ComfyUiHttp.buildWebSocketUrl(normalizedBaseUrl, clientId)
            val wsClient = ComfyUiHttp.ensureNoRedirectClient(baseClient).newBuilder()
                .pingInterval(20, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .build()
            val req = with(ComfyUiHttp) {
                Request.Builder()
                    .url(wsUrl)
                    .applyComfyAuth(auth)
                    .build()
            }
            val events = LinkedBlockingQueue<WsSignal>(MAX_QUEUED_EVENTS)
            val opened = AtomicBoolean(false)
            val closed = AtomicBoolean(false)
            val openLatch = CountDownLatch(1)

            val listener = object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    opened.set(true)
                    openLatch.countDown()
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (!events.offer(WsSignal.Message(text))) {
                        // 队列满时淘汰队首旧消息，确保终态事件可入队
                        events.poll()
                        events.offer(WsSignal.Message(text))
                    }
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    // 忽略 ComfyUI 二进制预览帧
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    closed.set(true)
                    events.offer(WsSignal.Closed)
                    openLatch.countDown()
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    closed.set(true)
                    events.offer(WsSignal.Closed)
                    openLatch.countDown()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    closed.set(true)
                    events.offer(WsSignal.Closed)
                    openLatch.countDown()
                }
            }

            val ws = wsClient.newWebSocket(req, listener)
            try {
                openLatch.await(handshakeTimeoutMs, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                runCatching { ws.cancel() }
                return null
            }
            if (!opened.get() || closed.get()) {
                runCatching { ws.cancel() }
                return null
            }
            return ComfyUiWsSession(ws, events, closed)
        }
    }
}

/**
 * ComfyUI 任务状态监控器：
 * - 优先消费与本任务 `prompt_id` 匹配的 WebSocket 事件；
 * - WS 不可用或中途断连时无缝降级为 1s 周期 `/history/{id}` + `/queue` 轮询；
 * - 取消或超时触发 P0 原子取消协议。
 */
internal object ComfyUiJobMonitor {
    const val DEFAULT_POLL_INTERVAL_MS = 1_000L
    internal const val MAX_OUTPUT_IMAGE_REFS = 32

    fun awaitCompletion(
        normalizedBaseUrl: String,
        auth: ComfyUiAuthConfig,
        promptId: String,
        wsSession: ComfyUiWsSession?,
        timeoutMs: Long,
        runController: AgentRunController?,
        httpClient: OkHttpClient,
        cancelClient: OkHttpClient = httpClient,
        pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS,
    ): List<ComfyUiOutputRef> {
        val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs.coerceAtLeast(1_000L))
        val observedExecuting = AtomicBoolean(false)
        val cancelSent = AtomicBoolean(false)
        var terminalOnServer = false
        var activeWs = wsSession
        var nextPollAtNanos = System.nanoTime()

        val cancelBinding = runController?.register {
            activeWs?.wakeForCancel()
        }

        fun remainingMs(): Long =
            TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime()).coerceAtLeast(0L)

        fun sendCancelOnce() {
            if (!cancelSent.compareAndSet(false, true)) return
            ComfyUiHttp.cancelPrompt(
                normalizedBaseUrl = normalizedBaseUrl,
                auth = auth,
                promptId = promptId,
                observedExecuting = observedExecuting.get(),
                client = cancelClient,
            )
        }

        fun triggerCancelAndThrow(isTimeout: Boolean): Nothing {
            activeWs?.closeQuietly()
            sendCancelOnce()
            if (isTimeout) {
                throw ImageGenException(
                    "COMFYUI_TIMEOUT",
                    AppStrings.get(
                        R.string.comfyui_error_timeout,
                        "ComfyUI 生图超时，已请求取消远端任务",
                    ),
                )
            }
            throw AgentRunCancelledException()
        }

        fun checkHistoryOnce(): List<ComfyUiOutputRef>? {
            val historyRoot = ComfyUiHttp.fetchHistory(
                normalizedBaseUrl = normalizedBaseUrl,
                auth = auth,
                promptId = promptId,
                runController = runController,
                client = httpClient,
            )
            return when (val parsed = parseHistoryResult(historyRoot, promptId)) {
                is ComfyUiHistoryParseResult.Pending -> null
                is ComfyUiHistoryParseResult.Completed -> {
                    terminalOnServer = true
                    parsed.images
                }
                is ComfyUiHistoryParseResult.Failed -> {
                    terminalOnServer = true
                    throw ImageGenException(parsed.code, parsed.message)
                }
            }
        }

        try {
            while (true) {
                if (runController?.isCancelled == true) {
                    triggerCancelAndThrow(isTimeout = false)
                }
                val remMs = remainingMs()
                if (remMs <= 0L) {
                    triggerCancelAndThrow(isTimeout = true)
                }

                val ws = activeWs
                if (ws != null && !ws.isClosed) {
                    val waitMs = minOf(remMs, pollIntervalMs)
                    val signal = try {
                        ws.poll(waitMs)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        triggerCancelAndThrow(isTimeout = false)
                    }
                    if (runController?.isCancelled == true) {
                        triggerCancelAndThrow(isTimeout = false)
                    }
                    when (signal) {
                        is ComfyUiWsSession.WsSignal.Message -> {
                            when (val event = parseWsEvent(signal.text, promptId)) {
                                WsPromptEvent.Ignore -> Unit
                                WsPromptEvent.Executing -> observedExecuting.set(true)
                                WsPromptEvent.Completed -> {
                                    // 收到 WS 完成事件后拉取 /history（最多短暂重试一次防落库延迟）
                                    checkHistoryOnce()?.let { return it }
                                    nextPollAtNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(minOf(250L, pollIntervalMs))
                                }
                                is WsPromptEvent.Error -> {
                                    terminalOnServer = true
                                    throw ImageGenException("COMFYUI_EXECUTION_ERROR", event.message)
                                }
                                WsPromptEvent.Interrupted -> {
                                    terminalOnServer = true
                                    throw ImageGenException(
                                        "COMFYUI_EXECUTION_INTERRUPTED",
                                        AppStrings.get(
                                            R.string.comfyui_error_execution_interrupted,
                                            "ComfyUI 任务在服务端被中断",
                                        ),
                                    )
                                }
                            }
                        }
                        ComfyUiWsSession.WsSignal.Closed -> {
                            activeWs = null
                            nextPollAtNanos = System.nanoTime()
                        }
                        null -> {
                            // 定时兜底检查一次历史，避免服务端 WS 丢失完成帧导致永久挂起
                            if (System.nanoTime() >= nextPollAtNanos) {
                                checkHistoryOnce()?.let { return it }
                                nextPollAtNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(pollIntervalMs * 5)
                            }
                        }
                    }
                } else {
                    // 轮询兜底模式（1s 间隔查询 /history/{id} + /queue）
                    val now = System.nanoTime()
                    if (now < nextPollAtNanos) {
                        val sleepMs = minOf(
                            TimeUnit.NANOSECONDS.toMillis(nextPollAtNanos - now).coerceAtLeast(1L),
                            remainingMs().coerceAtLeast(1L),
                        )
                        try {
                            if (runController != null) {
                                runController.awaitRetryDelay(sleepMs)
                            } else {
                                Thread.sleep(sleepMs)
                            }
                        } catch (_: AgentRunCancelledException) {
                            triggerCancelAndThrow(isTimeout = false)
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                            triggerCancelAndThrow(isTimeout = false)
                        }
                        if (runController?.isCancelled == true) {
                            triggerCancelAndThrow(isTimeout = false)
                        }
                    }
                    if (remainingMs() <= 0L) {
                        triggerCancelAndThrow(isTimeout = true)
                    }
                    checkHistoryOnce()?.let { return it }
                    val queueJson = ComfyUiHttp.fetchQueue(normalizedBaseUrl, auth, runController, httpClient)
                    if (queueJson != null && isPromptRunningInQueue(queueJson, promptId)) {
                        observedExecuting.set(true)
                    }
                    nextPollAtNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(pollIntervalMs)
                }
            }
        } catch (e: AgentRunCancelledException) {
            // 若在 fetchHistory / fetchQueue 内部抛出取消异常，原子去重补发远端取消信号
            sendCancelOnce()
            throw e
        } catch (t: Throwable) {
            // 非终态异常（如网络断连、响应损坏）做一次 best-effort 远端取消，避免服务端继续空跑
            if (!terminalOnServer) {
                runCatching { sendCancelOnce() }
            }
            throw t
        } finally {
            cancelBinding?.close()
            activeWs?.closeQuietly()
        }
    }

    internal sealed interface WsPromptEvent {
        data object Ignore : WsPromptEvent
        data object Executing : WsPromptEvent
        data object Completed : WsPromptEvent
        data object Interrupted : WsPromptEvent
        data class Error(val message: String) : WsPromptEvent
    }

    /** 严格按 `prompt_id` 过滤 WebSocket 事件，防止并发任务串台。 */
    internal fun parseWsEvent(rawText: String, targetPromptId: String): WsPromptEvent {
        val root = runCatching { JSONObject(rawText) }.getOrNull() ?: return WsPromptEvent.Ignore
        val type = root.optString("type").trim()
        val data = root.optJSONObject("data") ?: return WsPromptEvent.Ignore
        val eventPromptId = data.optString("prompt_id").trim()
        if (eventPromptId.isEmpty() || eventPromptId != targetPromptId) {
            return WsPromptEvent.Ignore
        }
        return when (type) {
            "execution_start" -> WsPromptEvent.Executing
            "executing" -> {
                val nodeVal = data.opt("node")
                if (nodeVal == null || nodeVal === JSONObject.NULL || nodeVal.toString().isBlank()) {
                    WsPromptEvent.Completed
                } else {
                    WsPromptEvent.Executing
                }
            }
            "execution_success" -> WsPromptEvent.Completed
            "execution_error" -> WsPromptEvent.Error(formatExecutionErrorPayload(data))
            "execution_interrupted" -> WsPromptEvent.Interrupted
            else -> WsPromptEvent.Ignore
        }
    }

    /**
     * P0 `/history/{promptId}` 宽松解析（兼容 ComfyUI 0.46.4）：
     * - `status` 判空；
     * - `status.messages` 为 `[event_name, payload]` 二元数组列表；
     * - `outputs[nodeId]` 支持任意字符串节点 ID（含 `"6005:5996"`）且可能无 `images`（如 `gifs`）；
     * - `images` 条目宽容忽略 `metadata` 等扩展字段；
     * - 优先返回 `type == "output"`，若为空回退 `type == "temp"`。
     */
    internal fun parseHistoryResult(historyRoot: JSONObject, promptId: String): ComfyUiHistoryParseResult {
        val entry = historyRoot.optJSONObject(promptId) ?: return ComfyUiHistoryParseResult.Pending
        val status = entry.optJSONObject("status")

        // 1. 先检查 status.messages 中的 execution_error
        val messages = status?.optJSONArray("messages")
        if (messages != null) {
            for (i in 0 until messages.length()) {
                val pair = messages.optJSONArray(i) ?: continue
                if (pair.length() < 2) continue
                val eventName = pair.optString(0).trim()
                if (eventName == "execution_error") {
                    val payload = pair.optJSONObject(1)
                    return ComfyUiHistoryParseResult.Failed(
                        code = "COMFYUI_EXECUTION_ERROR",
                        message = formatExecutionErrorPayload(payload),
                    )
                }
                if (eventName == "execution_interrupted") {
                    return ComfyUiHistoryParseResult.Failed(
                        code = "COMFYUI_EXECUTION_INTERRUPTED",
                        message = AppStrings.get(
                            R.string.comfyui_error_execution_interrupted,
                            "ComfyUI 任务在服务端被中断",
                        ),
                    )
                }
            }
        }

        val statusStr = status?.optString("status_str")?.trim()?.lowercase().orEmpty()
        if (statusStr == "error") {
            return ComfyUiHistoryParseResult.Failed(
                code = "COMFYUI_EXECUTION_ERROR",
                message = AppStrings.get(
                    R.string.comfyui_error_execution_generic,
                    "ComfyUI 工作流执行失败",
                ),
            )
        }

        // 2. 提取 outputs 中的图片（优先 type == "output"，为空回退 "temp"）
        val outputs = entry.optJSONObject("outputs")
        val outputImages = mutableListOf<ComfyUiOutputRef>()
        val tempImages = mutableListOf<ComfyUiOutputRef>()

        if (outputs != null) {
            val nodeKeys = outputs.keys()
            while (nodeKeys.hasNext()) {
                val nodeId = nodeKeys.next()
                val nodeOutput = outputs.optJSONObject(nodeId) ?: continue
                val images = nodeOutput.optJSONArray("images") ?: continue
                for (j in 0 until images.length()) {
                    val img = images.optJSONObject(j) ?: continue
                    val filename = img.optString("filename").trim()
                    if (filename.isEmpty()) continue
                    val subfolder = img.optString("subfolder").trim()
                    val type = img.optString("type").trim().ifEmpty { "output" }
                    val ref = ComfyUiOutputRef(filename = filename, subfolder = subfolder, type = type)
                    when (type.lowercase()) {
                        "output" -> if (outputImages.size < MAX_OUTPUT_IMAGE_REFS) outputImages += ref
                        "temp" -> if (tempImages.size < MAX_OUTPUT_IMAGE_REFS) tempImages += ref
                    }
                }
            }
        }

        val chosen = outputImages.ifEmpty { tempImages }.take(MAX_OUTPUT_IMAGE_REFS)
        if (chosen.isNotEmpty()) {
            return ComfyUiHistoryParseResult.Completed(chosen)
        }

        val completedFlag = status?.optBoolean("completed", false) == true || statusStr == "success"
        if (completedFlag) {
            return ComfyUiHistoryParseResult.Failed(
                code = "IMAGE_GEN_EMPTY_OUTPUT",
                message = AppStrings.get(
                    R.string.comfyui_error_empty_output,
                    "ComfyUI 任务已完成，但未产生任何可下载的图像输出（请确认工作流包含 SaveImage 或 PreviewImage 节点）",
                ),
            )
        }

        return ComfyUiHistoryParseResult.Pending
    }

    internal fun isPromptRunningInQueue(queueJson: JSONObject, promptId: String): Boolean {
        val running = queueJson.optJSONArray("queue_running") ?: return false
        return containsPromptId(running, promptId)
    }

    private fun containsPromptId(queueList: JSONArray, promptId: String): Boolean {
        for (i in 0 until queueList.length()) {
            val row = queueList.optJSONArray(i) ?: continue
            // ComfyUI 队列项格式：[number, prompt_id, prompt, extra_pnginfo, outputs_to_execute]
            if (row.length() > 1 && row.optString(1).trim() == promptId) {
                return true
            }
        }
        return false
    }

    internal fun formatExecutionErrorPayload(payload: JSONObject?): String {
        if (payload == null) {
            return AppStrings.get(R.string.comfyui_error_execution_generic, "ComfyUI 工作流执行失败")
        }
        val rawNodeId = payload.opt("node_id")?.takeUnless { it === JSONObject.NULL }?.toString()
        val nodeId = ComfyUiHttp.sanitizeControlChars(rawNodeId)
        val nodeType = ComfyUiHttp.sanitizeControlChars(payload.optString("node_type"))
        val excType = ComfyUiHttp.sanitizeControlChars(payload.optString("exception_type"))
        val excMsg = ComfyUiHttp.sanitizeControlChars(payload.optString("exception_message"))
            .take(ComfyUiHttp.MAX_ERROR_MESSAGE_CHARS)

        val nodePart = when {
            nodeId.isNotEmpty() && nodeType.isNotEmpty() -> "$nodeType(#$nodeId)"
            nodeType.isNotEmpty() -> nodeType
            nodeId.isNotEmpty() -> "#$nodeId"
            else -> ""
        }
        val excPart = listOf(excType, excMsg).filter { it.isNotEmpty() }.joinToString(": ")
        val detail = listOf(nodePart, excPart).filter { it.isNotEmpty() }.joinToString(" - ")
            .take(ComfyUiHttp.MAX_ERROR_MESSAGE_CHARS)
        return if (detail.isNotEmpty()) {
            AppStrings.get(
                R.string.comfyui_error_execution_detail,
                "ComfyUI 执行失败：%1\$s",
                detail,
            )
        } else {
            AppStrings.get(R.string.comfyui_error_execution_generic, "ComfyUI 工作流执行失败")
        }
    }
}
