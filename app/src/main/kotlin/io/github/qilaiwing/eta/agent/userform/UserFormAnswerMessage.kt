package io.github.qilaiwing.eta.agent.userform

import org.json.JSONArray
import org.json.JSONObject

/**
 * 把用户提交的候选表单答案序列化为下一条用户消息中的紧凑结构化事件。
 *
 * 事件只携带模型继续下一轮所需的 ID 与答案映射：
 * `{"type":"user_form_response","request_id":"...","answers":[...]}`。
 * 每个 `answers[]` 包含 `question_id`、`selected`、最简 `selected_options`（id/letter/label）、
 * `other_text` 与 `note`；不再重复表单标题、完整题干、描述或推荐理由。
 * 未出现在 [answers] 中的表单问题也会以空答案占位，避免模型从缺失字段臆测。
 */
internal fun formatUserFormAnswerMessage(
    requestId: String,
    spec: UserFormSpec?,
    answers: List<UserFormAnswer>,
): String {
    val answerByQuestion = answers.associateBy { it.questionId }
    val orderedAnswers = buildList {
        val specQuestions = spec?.questions.orEmpty()
        specQuestions.forEach { question ->
            add(question to (answerByQuestion[question.id] ?: UserFormAnswer(questionId = question.id)))
        }
        if (specQuestions.isEmpty()) {
            answers.forEach { answer -> add(null to answer) }
        } else {
            val knownIds = specQuestions.mapTo(mutableSetOf()) { it.id }
            answers.filterNot { it.questionId in knownIds }.forEach { answer ->
                add(null to answer)
            }
        }
    }
    val answerArray = JSONArray()
    orderedAnswers.forEach { (question, answer) ->
        answerArray.put(
            JSONObject()
                .put("question_id", answer.questionId)
                .put("selected", JSONArray(answer.selected))
                .put("selected_options", selectedOptionsJson(question, answer.selected))
                .put("other_text", answer.otherText.takeIf(String::isNotBlank) ?: JSONObject.NULL)
                .put("note", answer.note.takeIf(String::isNotBlank) ?: JSONObject.NULL),
        )
    }
    return JSONObject()
        .put("type", "user_form_response")
        .put("request_id", requestId)
        .put("answers", answerArray)
        .toString()
}

private fun selectedOptionsJson(
    question: UserFormQuestion?,
    selected: List<String>,
): JSONArray {
    val options = JSONArray()
    selected.forEach { optionId ->
        val optionIndex = question?.options?.indexOfFirst { it.id == optionId } ?: -1
        val option = question?.options?.getOrNull(optionIndex)
        options.put(
            JSONObject()
                .put("id", optionId)
                .put("letter", optionIndex.takeIf { it >= 0 }?.let(::userFormOptionLetter) ?: JSONObject.NULL)
                .put("label", option?.label ?: optionId),
        )
    }
    return options
}
