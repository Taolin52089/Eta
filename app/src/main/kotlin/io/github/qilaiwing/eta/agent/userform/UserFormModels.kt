package io.github.qilaiwing.eta.agent.userform

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** 用户表单工具与载荷共用的硬性预算；所有校验与 UI 输入上限都从这里派生。 */
internal object UserFormLimits {
    const val MAX_QUESTIONS = 5
    const val MAX_OPTIONS = 8
    const val MAX_ID_CHARS = 32
    const val MAX_HEADER_CHARS = 24
    const val MAX_QUESTION_CHARS = 500
    const val MAX_QUESTION_DESCRIPTION_CHARS = 300
    const val MAX_RECOMMENDATION_REASON_CHARS = 500
    const val MAX_OPTION_LABEL_CHARS = 80
    const val MAX_OPTION_DESCRIPTION_CHARS = 200
    const val MAX_TITLE_CHARS = 120
    const val MAX_DESCRIPTION_CHARS = 500
    const val MAX_SUBMIT_LABEL_CHARS = 24
    const val MAX_FREE_TEXT_PER_QUESTION = 1_000
    const val MAX_TOTAL_ANSWER_CHARS = 4_000
    const val MAX_SPEC_CHARS = 7_000
    const val MAX_ANSWERS_JSON_CHARS = 4_000
    const val MAX_PAYLOAD_CHARS = 12_000
    const val MAX_DECODE_CHARS = 32_000

    val ID_REGEX = Regex("^[A-Za-z0-9_-]{1,$MAX_ID_CHARS}$")
}

@Immutable
@Serializable
internal data class UserFormOption(
    val id: String,
    val label: String,
    val description: String = "",
)

@Immutable
@Serializable
internal data class UserFormQuestion(
    val id: String,
    val header: String = "",
    val question: String,
    val description: String = "",
    val options: List<UserFormOption> = emptyList(),
    val multiSelect: Boolean = false,
    val allowOther: Boolean = true,
    val allowNote: Boolean = false,
    val required: Boolean = true,
    val minSelections: Int = 0,
    val maxSelections: Int = 1,
    /** 可选推荐选项 id，必须指向本问题已有选项；仅作提示，不自动替用户选中。 */
    @SerialName("recommended_option_id")
    val recommendedOptionId: String? = null,
    /** 可选推荐理由（为什么推荐该方案、其他方案为何暂不优先）。 */
    @SerialName("recommendation_reason")
    val recommendationReason: String = "",
)

@Immutable
@Serializable
internal data class UserFormSpec(
    val title: String? = null,
    val description: String? = null,
    val submitLabel: String? = null,
    val allowSkip: Boolean = true,
    val questions: List<UserFormQuestion> = emptyList(),
)

@Immutable
@Serializable
internal data class UserFormAnswer(
    val questionId: String,
    val selected: List<String> = emptyList(),
    val otherText: String = "",
    val note: String = "",
)

@Serializable
internal enum class UserFormState(val wireValue: String) {
    @SerialName("awaiting_user")
    PENDING("awaiting_user"),

    @SerialName("answered")
    ANSWERED("answered"),

    @SerialName("skipped")
    SKIPPED("skipped"),

    @SerialName("cancelled")
    CANCELLED("cancelled"),

    @SerialName("unavailable")
    UNAVAILABLE("unavailable");

    val isTerminal: Boolean get() = this != PENDING

    companion object {
        const val PENDING_WIRE_VALUE = "awaiting_user"

        fun fromWireValue(value: String): UserFormState? =
            entries.firstOrNull { it.wireValue == value.trim().lowercase() }
    }
}

/** 校验失败统一转成模型可读的 INVALID_ARGUMENT；不携带堆栈给上层。 */
internal class UserFormValidationException(message: String) : IllegalArgumentException(message)

private const val USER_FORM_OPTION_LETTERS = "ABCDEFGH"

/** 选项按展示顺序自动映射 A–H；越界返回 null（不生成奇怪符号或越界字符）。 */
internal fun userFormOptionLetter(index: Int): String? =
    USER_FORM_OPTION_LETTERS.getOrNull(index)?.toString()

/** 摘要/答案消息中的选项展示：优先 “A · 标签”，越界时退回原始标签。 */
internal fun userFormOptionDisplayLabel(index: Int, label: String): String =
    userFormOptionLetter(index)?.let { "$it · $label" } ?: label
