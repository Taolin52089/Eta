package io.github.qilaiwing.eta.agent.userform

import org.json.JSONArray
import org.json.JSONObject

/**
 * 工具结果协议（模型可见）：
 * - awaiting_user: ok=true，工具立即返回并登记待填写表单；答案将以下一条用户消息到达；
 * - answered/skipped: ok=true，status 分别为 answered/skipped；
 * - answered 携带 request_id 与 answers[{question_id,selected,other_text,note}]；
 * - cancelled/unavailable: ok=false，status 对应状态，并带稳定 code；
 * - 参数非法: 仅 code=INVALID_ARGUMENT 与 message。
 */
internal object AskUserQuestionResultCodec {
    const val CODE_INVALID_ARGUMENT = "INVALID_ARGUMENT"
    const val CODE_USER_CANCELLED = "USER_CANCELLED"
    const val CODE_UNAVAILABLE = "USER_INPUT_UNAVAILABLE"
    const val CODE_DISABLED = "TOOL_DISABLED"
    const val STATUS_AWAITING_USER = UserFormState.PENDING_WIRE_VALUE

    fun invalidArgument(message: String): String = JSONObject()
        .put("ok", false)
        .put("code", CODE_INVALID_ARGUMENT)
        .put("message", message)
        .toString()

    fun contentJson(
        requestId: String,
        state: UserFormState,
        answers: List<UserFormAnswer>,
        message: String,
        code: String? = null,
        spec: UserFormSpec? = null,
    ): String {
        val ok = state == UserFormState.PENDING ||
            state == UserFormState.ANSWERED ||
            state == UserFormState.SKIPPED
        val status = state.wireValue
        val answerArray = JSONArray()
        if (state == UserFormState.ANSWERED) {
            answers.forEach { answer ->
                val question = spec?.questions?.firstOrNull { it.id == answer.questionId }
                val selectedOptions = JSONArray()
                answer.selected.forEach { optionId ->
                    val optionIndex = question?.options?.indexOfFirst { it.id == optionId } ?: -1
                    val option = question?.options?.getOrNull(optionIndex)
                    selectedOptions.put(
                        JSONObject()
                            .put("id", optionId)
                            .put("label", option?.label ?: optionId)
                            .put("letter", userFormOptionLetter(optionIndex).orEmpty()),
                    )
                }
                answerArray.put(
                    JSONObject()
                        .put("question_id", answer.questionId)
                        .put("selected", JSONArray(answer.selected))
                        .put("selected_options", selectedOptions)
                        .put("other_text", answer.otherText)
                        .put("note", answer.note),
                )
            }
        }
        return JSONObject()
            .put("ok", ok)
            .put("status", status)
            .put("request_id", requestId)
            .put("answers", answerArray)
            .apply {
                if (message.isNotBlank()) put("message", message)
                if (code != null) put("code", code)
            }
            .toString()
    }

    fun commandPayload(
        requestId: String,
        state: UserFormState,
        spec: UserFormSpec?,
        answers: List<UserFormAnswer> = emptyList(),
        message: String? = null,
        runId: String = "",
        toolCallId: String = "",
    ): String = UserFormActivityPayload.terminal(
        requestId = requestId,
        state = state,
        spec = spec,
        answers = answers,
        message = message,
        runId = runId,
        toolCallId = toolCallId,
    ).encodeBounded()

    fun codeFor(state: UserFormState): String? = when (state) {
        UserFormState.PENDING, UserFormState.ANSWERED, UserFormState.SKIPPED -> null
        UserFormState.CANCELLED -> CODE_USER_CANCELLED
        UserFormState.UNAVAILABLE -> CODE_UNAVAILABLE
    }
}
