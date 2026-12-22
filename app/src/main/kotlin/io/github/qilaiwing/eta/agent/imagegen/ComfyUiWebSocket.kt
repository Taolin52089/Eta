package io.github.qilaiwing.eta.agent.imagegen

import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import java.util.ArrayDeque
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject

/** ComfyUI 执行进度：node 为节点 ID，value/max 为采样步数（仅在 WS progress 事件中提供）。 */
internal data class ImageGenProgress(
    val promptId: String? = null,
    val nodeId: String? = null,
    val value: Int? = null,
    val max: Int? = null,
)

internal interface ComfyUiWebSocketConnection {
    fun cancel()
}

internal interface ComfyUiWebSocketListener {
    fun onOpen()
    fun onMessage(text: String)
    fun onClosed()
    fun onFailure()
}

internal fun interface ComfyUiWebSocketConnector {
    fun connect(url: String, listener: ComfyUiWebSocketListener): ComfyUiWebSocketConnection
}

internal sealed interface ComfyUiWebSocketEvent {
    val promptId: String?

    data class ExecutionStart(override val promptId: String?) : ComfyUiWebSocketEvent
    data class Executing(override val promptId: String?, val nodeId: String?) : ComfyUiWebSocketEvent
    data class Progress(
        override val promptId: String?,
        val nodeId: String?,
        val value: Int,
        val max: Int,
    ) : ComfyUiWebSocketEvent

    data class Executed(override val promptId: String?, val nodeId: String?) : ComfyUiWebSocketEvent
    data class ExecutionSuccess(override val promptId: String?) : ComfyUiWebSocketEvent
    data class ExecutionError(override val promptId: String?) : ComfyUiWebSocketEvent
    data class ExecutionInterrupted(override val promptId: String?) : ComfyUiWebSocketEvent
    data class Other(val type: String) : ComfyUiWebSocketEvent {
        override val promptId: String? = null
    }
}

internal enum class ComfyUiWsWaitOutcome {
    COMPLETED,
    FAILED,
    FALLBACK,
    TIMED_OUT,
}

private const val MAX_WS_NODE_ID_LENGTH = 64
private const val MAX_WS_PROMPT_ID_LENGTH = 128
private const val MAX_WS_PENDING_EVENTS = 512

/**
 * 解析 ComfyUI WS 文本事件。只保留受控字段（prompt_id / node / value / max），
 * 不透传错误消息或其他原始负载；无法识别或格式错误的帧返回 null。
 */
internal fun parseComfyUiWebSocketEvent(raw: String): ComfyUiWebSocketEvent? {
    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
    val type = (root.opt("type") as? String)?.trim().orEmpty()
    if (type.isEmpty()) return null
    val data = root.optJSONObject("data")
    val promptId = (data?.opt("prompt_id") as? String)
        ?.trim()
        ?.takeIf { it.isNotEmpty() && it.length <= MAX_WS_PROMPT_ID_LENGTH }
    return when (type) {
        "execution_start" -> ComfyUiWebSocketEvent.ExecutionStart(promptId)
        "executing" -> ComfyUiWebSocketEvent.Executing(promptId, parseWebSocketNodeId(data?.opt("node")))
        "progress" -> {
            val value = (data?.opt("value") as? Number)?.toInt()
            val max = (data?.opt("max") as? Number)?.toInt()
            if (value == null || max == null || max <= 0) {
                ComfyUiWebSocketEvent.Other(type.take(64))
            } else {
                ComfyUiWebSocketEvent.Progress(
                    promptId = promptId,
                    nodeId = parseWebSocketNodeId(data.opt("node")),
                    value = value.coerceAtLeast(0),
                    max = max,
                )
            }
        }
        "executed" -> ComfyUiWebSocketEvent.Executed(promptId, parseWebSocketNodeId(data?.opt("node")))
        "execution_success" -> ComfyUiWebSocketEvent.ExecutionSuccess(promptId)
        "execution_error" -> ComfyUiWebSocketEvent.ExecutionError(promptId)
        "execution_interrupted" -> ComfyUiWebSocketEvent.ExecutionInterrupted(promptId)
        else -> ComfyUiWebSocketEvent.Other(type.take(64))
    }
}

private fun parseWebSocketNodeId(raw: Any?): String? = when (raw) {
    null, JSONObject.NULL -> null
    is Number -> raw.toString()
    is String -> raw
        .filterNot { it.isISOControl() }
        .trim()
        .take(MAX_WS_NODE_ID_LENGTH)
        .takeIf { it.isNotEmpty() }
    else -> null
}

/** 由 baseUrl 推导 ComfyUI WS 地址：http→ws、https→wss，保留路径前缀并携带 clientId。 */
internal fun buildComfyUiWebSocketUrl(baseUrl: HttpUrl, clientId: String): String {
    val httpScheme = if (baseUrl.isHttps) "https" else "http"
    val wsScheme = if (baseUrl.isHttps) "wss" else "ws"
    val httpUrl = baseUrl.newBuilder()
        .scheme(httpScheme)
        .addPathSegment("ws")
        .addQueryParameter("clientId", clientId)
        .build()
    val text = httpUrl.toString()
    return "$wsScheme${text.substring(text.indexOf("://"))}"
}

/** 真实 OkHttp WebSocket 连接器；使用短连接超时且不设读超时，由业务层控制事件等待与关闭。 */
internal class OkHttpComfyUiWebSocketConnector(
    baseClient: OkHttpClient,
    connectTimeoutMs: Long = ComfyUiImageClient.DEFAULT_WS_CONNECT_TIMEOUT_MS,
) : ComfyUiWebSocketConnector {
    private val client: OkHttpClient = baseClient.newBuilder()
        .connectTimeout(connectTimeoutMs.coerceAtLeast(1L), TimeUnit.MILLISECONDS)
        .readTimeout(0L, TimeUnit.MILLISECONDS)
        .callTimeout(0L, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    override fun connect(url: String, listener: ComfyUiWebSocketListener): ComfyUiWebSocketConnection {
        // OkHttp 的 WebSocket 握手使用 http/https URL（ws/wss 仅作为外部表示）。
        val httpUrl = url
            .replaceFirst("ws://", "http://")
            .replaceFirst("wss://", "https://")
            .toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Invalid ComfyUI WebSocket URL")
        val request = Request.Builder().url(httpUrl).build()
        val webSocket = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    listener.onOpen()
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    listener.onMessage(text)
                }

                override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                    // ComfyUI 会在 WS 上推送二进制预览帧；执行监控只消费文本事件。
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    listener.onClosed()
                    webSocket.close(code, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    listener.onClosed()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    listener.onFailure()
                }
            },
        )
        return object : ComfyUiWebSocketConnection {
            override fun cancel() {
                webSocket.cancel()
            }
        }
    }
}

/**
 * 单次 prompt 的 WS 等待状态：缓冲连接/提交竞态期间到达的事件，
 * 支持完成/失败/断线回退/静默回退/超时与取消关闭。
 */
internal class ComfyUiWebSocketWaitState {
    private val lock = ReentrantLock()
    private val condition = lock.newCondition()
    private val pending = ArrayDeque<ComfyUiWebSocketEvent>()
    private var connection: ComfyUiWebSocketConnection? = null
    private var opened = false
    private var disconnected = false
    private var closed = false
    private var openedAtNanos = 0L
    private var receivedEvent = false

    val listener: ComfyUiWebSocketListener = object : ComfyUiWebSocketListener {
        override fun onOpen() {
            lock.withLock {
                if (closed) return
                opened = true
                openedAtNanos = System.nanoTime()
                condition.signalAll()
            }
        }

        override fun onMessage(text: String) {
            val event = parseComfyUiWebSocketEvent(text) ?: return
            lock.withLock {
                if (closed) return
                if (pending.size >= MAX_WS_PENDING_EVENTS) pending.removeFirst()
                pending.addLast(event)
                receivedEvent = true
                condition.signalAll()
            }
        }

        override fun onClosed() {
            markDisconnected()
        }

        override fun onFailure() {
            markDisconnected()
        }
    }

    fun attach(connection: ComfyUiWebSocketConnection) {
        val cancelNow = lock.withLock {
            this.connection = connection
            closed
        }
        if (cancelNow) {
            try {
                connection.cancel()
            } catch (_: Throwable) {
                // best-effort：关闭已失效的 socket 失败无需处理。
            }
        }
    }

    fun markDisconnected() {
        lock.withLock {
            disconnected = true
            condition.signalAll()
        }
    }

    fun close() {
        val active = lock.withLock {
            if (closed) return
            closed = true
            condition.signalAll()
            connection
        }
        try {
            active?.cancel()
        } catch (_: Throwable) {
            // best-effort：关闭 socket 失败无需处理。
        }
    }

    fun awaitOutcome(
        promptId: String,
        deadlineNanos: Long,
        connectTimeoutMs: Long,
        eventGraceTimeoutMs: Long,
        onProgress: ((ImageGenProgress) -> Unit)?,
        checkCancelled: () -> Unit,
    ): ComfyUiWsWaitOutcome {
        val connectDeadlineNanos = System.nanoTime() +
            TimeUnit.MILLISECONDS.toNanos(connectTimeoutMs.coerceAtLeast(1L))
        val graceNanos = TimeUnit.MILLISECONDS.toNanos(eventGraceTimeoutMs.coerceAtLeast(1L))
        while (true) {
            checkCancelled()
            val progressUpdates = mutableListOf<ImageGenProgress>()
            var outcome: ComfyUiWsWaitOutcome? = null
            lock.withLock {
                var terminal: ComfyUiWsWaitOutcome? = null
                while (pending.isNotEmpty() && terminal == null) {
                    val event = pending.removeFirst()
                    if (event.promptId != promptId) continue
                    when (event) {
                        is ComfyUiWebSocketEvent.Executing -> {
                            if (event.nodeId == null) {
                                terminal = ComfyUiWsWaitOutcome.COMPLETED
                            } else {
                                progressUpdates += ImageGenProgress(
                                    promptId = promptId,
                                    nodeId = event.nodeId,
                                )
                            }
                        }
                        is ComfyUiWebSocketEvent.Progress -> {
                            progressUpdates += ImageGenProgress(
                                promptId = promptId,
                                nodeId = event.nodeId,
                                value = event.value,
                                max = event.max,
                            )
                        }
                        is ComfyUiWebSocketEvent.ExecutionSuccess -> {
                            terminal = ComfyUiWsWaitOutcome.COMPLETED
                        }
                        is ComfyUiWebSocketEvent.ExecutionError,
                        is ComfyUiWebSocketEvent.ExecutionInterrupted -> {
                            terminal = ComfyUiWsWaitOutcome.FAILED
                        }
                        else -> Unit
                    }
                }
                if (terminal != null) {
                    outcome = terminal
                } else {
                    val now = System.nanoTime()
                    outcome = when {
                        now >= deadlineNanos -> ComfyUiWsWaitOutcome.TIMED_OUT
                        disconnected -> ComfyUiWsWaitOutcome.FALLBACK
                        !opened -> if (now >= connectDeadlineNanos) ComfyUiWsWaitOutcome.FALLBACK else null
                        !receivedEvent -> {
                            val graceDeadline = openedAtNanos + graceNanos
                            if (now >= graceDeadline) ComfyUiWsWaitOutcome.FALLBACK else null
                        }
                        else -> null
                    }
                }
            }
            if (progressUpdates.isNotEmpty()) {
                progressUpdates.forEach { update ->
                    try {
                        onProgress?.invoke(update)
                    } catch (_: Throwable) {
                        // 进度回调异常不得中断生图等待。
                    }
                }
            }
            outcome?.let { return it }
            // 进度回调可能触发取消；等待前再检查一次，并在锁内确认没有新事件/断线/关闭，避免丢失唤醒。
            checkCancelled()
            lock.withLock {
                if (pending.isNotEmpty() || disconnected || closed) return@withLock
                val now = System.nanoTime()
                val waitNanos = when {
                    !opened -> minOf(connectDeadlineNanos, deadlineNanos) - now
                    !receivedEvent -> minOf(openedAtNanos + graceNanos, deadlineNanos) - now
                    else -> deadlineNanos - now
                }
                awaitNanosLocked(waitNanos)
            }
        }
    }

    /** 调用方必须持有 [lock]；释放锁等待并允许取消/事件唤醒。 */
    private fun awaitNanosLocked(nanos: Long) {
        if (nanos <= 0L) return
        try {
            condition.awaitNanos(nanos)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw AgentRunCancelledException()
        }
    }
}
