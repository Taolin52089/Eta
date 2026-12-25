package io.github.qilaiwing.eta.agent.userform

import androidx.compose.runtime.Immutable
import io.github.qilaiwing.eta.agent.runtime.PendingUserFormNotice
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * 通过既有 `ToolResult.command` / `ToolActivityMessageUi.command` 通道传输的用户表单载荷。
 *
 * - awaiting_user：ToolStarted 与立即返回的 ToolFinished 均携带完整表单定义；
 *   运行中不弹交互，run 结束且无运行中任务时按消息载荷在输入栏上方展示待填写表单；
 * - 终态：用户提交/跳过/取消后原工具消息 command 更新为终态载荷，供摘要与重启恢复；
 * - 表单没有自动超时；编码长度上限 12k（低于跨进程 16k 截断阈值），
 *   防御性忽略未知 JSON 字段，解析失败返回 null 由 UI 安全降级展示；
 * - 消息载荷是待填写展示依据；Broker 负责进程内校验/幂等/生命周期，重启后可通过 [PendingInputBroker.adopt] 恢复。
 */
@Immutable
@Serializable
internal data class UserFormActivityPayload(
    val version: Int = UserFormCodec.VERSION,
    val requestId: String,
    val state: UserFormState,
    val spec: UserFormSpec? = null,
    val answers: List<UserFormAnswer> = emptyList(),
    val message: String? = null,
    val runId: String = "",
    val toolCallId: String = "",
) {
    fun encodeBounded(maxChars: Int = UserFormLimits.MAX_PAYLOAD_CHARS): String {
        val limit = maxChars.coerceAtLeast(MIN_PAYLOAD_CHARS)
        val full = UserFormCodec.encodePayload(this)
        if (full.length <= limit) return full
        val compactSpec = spec?.compact()
        if (compactSpec != null && compactSpec != spec) {
            val compact = UserFormCodec.encodePayload(copy(spec = compactSpec))
            if (compact.length <= limit) return compact
        }
        val withoutSpec = UserFormCodec.encodePayload(copy(spec = null))
        if (withoutSpec.length <= limit) return withoutSpec
        val withoutAnswers = UserFormCodec.encodePayload(copy(spec = null, answers = emptyList()))
        if (withoutAnswers.length <= limit) return withoutAnswers
        val minimal = UserFormCodec.encodePayload(
            UserFormActivityPayload(
                version = version,
                requestId = requestId.take(
                    minOf(MAX_REQUEST_ID_JSON_CHARS, (limit - MINIMAL_WRAPPER_RESERVE_CHARS).coerceAtLeast(8)),
                ),
                state = state,
                spec = null,
                answers = emptyList(),
                message = null,
                runId = "",
                toolCallId = "",
            ),
        )
        return if (minimal.length <= limit) minimal else minimal.take(limit)
    }

    companion object {
        private const val MIN_PAYLOAD_CHARS = 256
        private const val MAX_REQUEST_ID_JSON_CHARS = 256
        private const val MINIMAL_WRAPPER_RESERVE_CHARS = 160
        private val payloadJson = Json { ignoreUnknownKeys = true; isLenient = true }

        fun pending(
            requestId: String,
            runId: String = "",
            toolCallId: String = "",
            spec: UserFormSpec,
        ): UserFormActivityPayload = UserFormActivityPayload(
            requestId = requestId,
            state = UserFormState.PENDING,
            spec = spec,
            answers = emptyList(),
            runId = runId,
            toolCallId = toolCallId,
        )

        fun terminal(
            requestId: String,
            state: UserFormState,
            spec: UserFormSpec?,
            answers: List<UserFormAnswer> = emptyList(),
            message: String? = null,
            runId: String = "",
            toolCallId: String = "",
        ): UserFormActivityPayload = UserFormActivityPayload(
            requestId = requestId,
            state = state,
            spec = spec,
            answers = if (state == UserFormState.ANSWERED) answers else emptyList(),
            message = message,
            runId = runId,
            toolCallId = toolCallId,
        )

        fun decode(raw: String?): UserFormActivityPayload? {
            val trimmed = raw?.trim()?.takeIf { it.startsWith("{") } ?: return null
            if (trimmed.length > UserFormLimits.MAX_DECODE_CHARS) return null
            val payload = UserFormCodec.decodePayload(trimmed) ?: return null
            if (payload.version <= 0) return null
            if (payload.requestId.isBlank()) return null
            if (payload.state == UserFormState.PENDING) {
                if (payload.spec == null || payload.spec.questions.isEmpty()) return null
                if (payload.answers.isNotEmpty()) return null
            }
            return payload
        }

        fun isEncoded(raw: String?): Boolean {
            val trimmed = raw?.trim()?.takeIf { it.startsWith("{") } ?: return false
            if (trimmed.length > UserFormLimits.MAX_DECODE_CHARS) return false
            if (!trimmed.contains("\"requestId\"")) return false
            return runCatching {
                val element = payloadJson.parseToJsonElement(trimmed)
                (element as? JsonObject)?.containsKey("state") == true
            }.getOrDefault(false)
        }

        /** 跨进程传输前：合法载荷重新做长度约束；无法解析时返回 null 由调用方做安全截断。 */
        fun sanitizeForWire(raw: String, maxChars: Int = UserFormLimits.MAX_PAYLOAD_CHARS): String? {
            val payload = decode(raw) ?: return null
            return payload.encodeBounded(maxChars)
        }
    }
}

@Immutable
internal data class UserFormLiveState(
    val requestId: String,
    val runId: String = "",
    val toolCallId: String = "",
    val state: UserFormState,
    val spec: UserFormSpec? = null,
    val answers: List<UserFormAnswer> = emptyList(),
    val message: String? = null,
) {
    companion object {
        fun fromPayload(payload: UserFormActivityPayload): UserFormLiveState = UserFormLiveState(
            requestId = payload.requestId,
            runId = payload.runId,
            toolCallId = payload.toolCallId,
            state = payload.state,
            spec = payload.spec,
            answers = payload.answers,
            message = payload.message,
        )
    }
}

/** 紧凑化：先丢弃描述类长文本，保留题干、标签与答案结构。 */
internal fun UserFormSpec.compact(): UserFormSpec = copy(
    title = title?.take(80),
    description = null,
    questions = questions.map { question ->
        question.copy(
            description = "",
            // 推荐选项 id 保留用于压缩后仍显示推荐标记；长理由在极端限长时丢弃以保住表单主体。
            recommendationReason = "",
            options = question.options.map { option -> option.copy(description = "") },
        )
    },
)

/** 从待填写载荷提取通知摘要；终态或缺少有效表单定义时返回 null。 */
internal fun UserFormActivityPayload.pendingUserFormNotice(conversationId: String): PendingUserFormNotice? {
    if (state != UserFormState.PENDING) return null
    val activeSpec = spec ?: return null
    if (activeSpec.questions.isEmpty()) return null
    return PendingUserFormNotice(
        conversationId = conversationId,
        requestId = requestId,
        title = activeSpec.title.orEmpty(),
        questionCount = activeSpec.questions.size,
    )
}
