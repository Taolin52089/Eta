package io.github.qilaiwing.eta.agent.userform

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/**
 * 工具参数解析与答案校验。
 *
 * - 模型输入使用 snake_case，未知字段忽略；
 * - 题目与选项文本先 trim 再计入长度上限；
 * - 单选固定 max=1，无选项时必须允许其他输入；
 * - 失败抛出 [UserFormValidationException]，执行器转换为 INVALID_ARGUMENT。
 */
internal object UserFormCodec {
    const val VERSION = 1

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = false
    }

    private val payloadJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = false
    }

    fun encodeSpec(spec: UserFormSpec): String = json.encodeToString(spec)

    fun decodeSpec(raw: String): UserFormSpec? =
        runCatching { json.decodeFromString<UserFormSpec>(raw) }.getOrNull()

    fun encodeAnswers(answers: List<UserFormAnswer>): String = json.encodeToString(answers)

    fun encodePayload(payload: UserFormActivityPayload): String = payloadJson.encodeToString(payload)

    fun decodePayload(raw: String): UserFormActivityPayload? =
        runCatching { payloadJson.decodeFromString<UserFormActivityPayload>(raw) }.getOrNull()

    // ── 参数解析 ───────────────────────────────────────────────────────────

    fun parseSpec(argumentsJson: String): UserFormSpec {
        val raw = argumentsJson.trim()
        if (raw.isEmpty()) throw UserFormValidationException("questions 不能为空")
        val root = runCatching { payloadJson.parseToJsonElement(raw) }.getOrNull()
            ?: throw UserFormValidationException("参数不是合法的 JSON")
        val obj = root as? JsonObject ?: throw UserFormValidationException("参数必须是 JSON 对象")
        val allowSkip = obj.bool("allow_skip", default = true)
        val title = obj.optionalText("title", UserFormLimits.MAX_TITLE_CHARS, "title")
        val description = obj.optionalText("description", UserFormLimits.MAX_DESCRIPTION_CHARS, "description")
        val submitLabel = obj.optionalText("submit_label", UserFormLimits.MAX_SUBMIT_LABEL_CHARS, "submit_label")
        val questionsElement = obj["questions"]
            ?: throw UserFormValidationException("缺少 questions")
        val questionsArray = questionsElement as? JsonArray
            ?: throw UserFormValidationException("questions 必须是数组")
        if (questionsArray.isEmpty()) throw UserFormValidationException("questions 不能为空")
        if (questionsArray.size > UserFormLimits.MAX_QUESTIONS) {
            throw UserFormValidationException("questions 最多 ${UserFormLimits.MAX_QUESTIONS} 个")
        }
        val seenQuestionIds = mutableSetOf<String>()
        val questions = questionsArray.mapIndexed { index, element ->
            val item = element as? JsonObject
                ?: throw UserFormValidationException("questions[$index] 必须是对象")
            val id = item.requiredId("id", "questions[$index].id")
            if (!seenQuestionIds.add(id)) {
                throw UserFormValidationException("question id 重复：$id")
            }
            val header = item.optionalText("header", UserFormLimits.MAX_HEADER_CHARS, "questions[$index].header") ?: ""
            val questionText = item.requiredText(
                "question",
                UserFormLimits.MAX_QUESTION_CHARS,
                "questions[$index].question",
            )
            val questionDescription = item.optionalText(
                "description",
                UserFormLimits.MAX_QUESTION_DESCRIPTION_CHARS,
                "questions[$index].description",
            ) ?: ""
            val options = parseOptions(item["options"], index)
            val multiSelect = item.bool("multi_select", default = false)
            val allowOther = item.bool("allow_other", default = true)
            val allowNote = item.bool("allow_note", default = false)
            val required = item.bool("required", default = true)
            if (options.isEmpty() && !allowOther) {
                throw UserFormValidationException("questions[$index] 没有选项时必须允许其他输入（allow_other=true）")
            }
            val rawMin = item.optionalInt("min_selections", "questions[$index].min_selections")
            val rawMax = item.optionalInt("max_selections", "questions[$index].max_selections")
            val minSelections: Int
            val maxSelections: Int
            if (!multiSelect) {
                if (rawMax != null && rawMax != 1) {
                    throw UserFormValidationException("questions[$index] 单选 max_selections 必须为 1")
                }
                minSelections = rawMin ?: 0
                if (minSelections !in 0..1) {
                    throw UserFormValidationException("questions[$index] 单选 min_selections 必须在 0..1 之间")
                }
                maxSelections = 1
            } else {
                val maxOptionSelections = options.size
                if (rawMax != null && rawMax !in 0..maxOptionSelections) {
                    throw UserFormValidationException(
                        "questions[$index] max_selections 必须在 0..$maxOptionSelections 之间",
                    )
                }
                if (rawMin != null && rawMin !in 0..maxOptionSelections) {
                    throw UserFormValidationException(
                        "questions[$index] min_selections 必须在 0..$maxOptionSelections 之间",
                    )
                }
                minSelections = rawMin ?: 0
                maxSelections = rawMax ?: maxOptionSelections
                if (minSelections > maxSelections) {
                    throw UserFormValidationException("questions[$index] min_selections 不能大于 max_selections")
                }
            }
            val recommendedOptionId = item.optionalText(
                "recommended_option_id",
                UserFormLimits.MAX_ID_CHARS,
                "questions[$index].recommended_option_id",
            )?.also { optionId ->
                if (!UserFormLimits.ID_REGEX.matches(optionId)) {
                    throw UserFormValidationException(
                        "questions[$index].recommended_option_id 仅允许 [A-Za-z0-9_-]，长度 1..${UserFormLimits.MAX_ID_CHARS}",
                    )
                }
            }
            val recommendationReason = item.optionalText(
                "recommendation_reason",
                UserFormLimits.MAX_RECOMMENDATION_REASON_CHARS,
                "questions[$index].recommendation_reason",
            ) ?: ""
            if (recommendedOptionId != null) {
                if (options.none { it.id == recommendedOptionId }) {
                    throw UserFormValidationException(
                        "questions[$index].recommended_option_id 不存在于 options：$recommendedOptionId",
                    )
                }
                if (multiSelect && maxSelections < 1) {
                    throw UserFormValidationException(
                        "questions[$index] 未允许选择任何选项时不能设置 recommended_option_id",
                    )
                }
            } else if (recommendationReason.isNotBlank()) {
                throw UserFormValidationException(
                    "questions[$index].recommendation_reason 需要同时设置 recommended_option_id",
                )
            }
            UserFormQuestion(
                id = id,
                header = header,
                question = questionText,
                description = questionDescription,
                options = options,
                multiSelect = multiSelect,
                allowOther = allowOther,
                allowNote = allowNote,
                required = required,
                minSelections = minSelections,
                maxSelections = maxSelections,
                recommendedOptionId = recommendedOptionId,
                recommendationReason = recommendationReason,
            )
        }
        val spec = UserFormSpec(
            title = title,
            description = description,
            submitLabel = submitLabel,
            allowSkip = allowSkip,
            questions = questions,
        )
        val serialized = encodeSpec(spec)
        if (serialized.length > UserFormLimits.MAX_SPEC_CHARS) {
            throw UserFormValidationException("表单定义过长（${serialized.length} 字符，上限 ${UserFormLimits.MAX_SPEC_CHARS}）")
        }
        return spec
    }

    private fun parseOptions(element: JsonElement?, questionIndex: Int): List<UserFormOption> {
        if (element == null || element is JsonNull) return emptyList()
        val array = element as? JsonArray
            ?: throw UserFormValidationException("questions[$questionIndex].options 必须是数组")
        if (array.size > UserFormLimits.MAX_OPTIONS) {
            throw UserFormValidationException(
                "questions[$questionIndex].options 最多 ${UserFormLimits.MAX_OPTIONS} 个",
            )
        }
        val seenOptionIds = mutableSetOf<String>()
        return array.mapIndexed { optionIndex, item ->
            val obj = item as? JsonObject
                ?: throw UserFormValidationException("questions[$questionIndex].options[$optionIndex] 必须是对象")
            val path = "questions[$questionIndex].options[$optionIndex]"
            val id = obj.requiredId("id", "$path.id")
            if (!seenOptionIds.add(id)) {
                throw UserFormValidationException("questions[$questionIndex] option id 重复：$id")
            }
            val label = obj.requiredText("label", UserFormLimits.MAX_OPTION_LABEL_CHARS, "$path.label")
            val description = obj.optionalText(
                "description",
                UserFormLimits.MAX_OPTION_DESCRIPTION_CHARS,
                "$path.description",
            ) ?: ""
            UserFormOption(id = id, label = label, description = description)
        }
    }

    // ── 答案校验 ───────────────────────────────────────────────────────────

    fun validateAnswers(spec: UserFormSpec, rawAnswers: List<UserFormAnswer>): List<UserFormAnswer> {
        val byQuestionId = LinkedHashMap<String, UserFormAnswer>()
        rawAnswers.forEachIndexed { index, answer ->
            val questionId = answer.questionId.trim()
            if (questionId.isEmpty()) {
                throw UserFormValidationException("answers[$index].question_id 不能为空")
            }
            if (spec.questions.none { it.id == questionId }) {
                throw UserFormValidationException("未知问题：$questionId")
            }
            if (byQuestionId.put(questionId, answer.copy(questionId = questionId)) != null) {
                throw UserFormValidationException("问题重复回答：$questionId")
            }
        }
        val normalized = spec.questions.map { question ->
            val raw = byQuestionId[question.id] ?: UserFormAnswer(questionId = question.id)
            val optionIds = question.options.mapTo(mutableSetOf()) { it.id }
            val selected = raw.selected.map { it.trim() }
            val distinctSelected = LinkedHashSet<String>()
            selected.forEach { optionId ->
                if (optionId.isEmpty()) throw UserFormValidationException("${question.id} 选项不能为空")
                if (optionId !in optionIds) {
                    throw UserFormValidationException("${question.id} 不存在选项：$optionId")
                }
                if (!distinctSelected.add(optionId)) {
                    throw UserFormValidationException("${question.id} 选项重复：$optionId")
                }
            }
            if (!question.multiSelect && distinctSelected.size > 1) {
                throw UserFormValidationException("${question.id} 是单选题，最多选择 1 项")
            }
            if (distinctSelected.size > question.maxSelections) {
                throw UserFormValidationException(
                    "${question.id} 最多选择 ${question.maxSelections} 项",
                )
            }
            if (distinctSelected.size < question.minSelections) {
                throw UserFormValidationException(
                    "${question.id} 至少选择 ${question.minSelections} 项",
                )
            }
            val otherText = raw.otherText.trim()
            if (!question.allowOther && otherText.isNotEmpty()) {
                throw UserFormValidationException("${question.id} 不允许其他输入")
            }
            val note = raw.note.trim()
            if (!question.allowNote && note.isNotEmpty()) {
                throw UserFormValidationException("${question.id} 不允许备注")
            }
            if (otherText.length + note.length > UserFormLimits.MAX_FREE_TEXT_PER_QUESTION) {
                throw UserFormValidationException(
                    "${question.id} 自由输入超过 ${UserFormLimits.MAX_FREE_TEXT_PER_QUESTION} 字符上限",
                )
            }
            if (question.required && distinctSelected.isEmpty() && otherText.isEmpty()) {
                throw UserFormValidationException("${question.id} 为必填问题")
            }
            UserFormAnswer(
                questionId = question.id,
                selected = distinctSelected.toList(),
                otherText = otherText,
                note = note,
            )
        }
        val totalAnswerChars = normalized.sumOf { answer ->
            answer.selected.sumOf { it.length } + answer.otherText.length + answer.note.length
        }
        if (totalAnswerChars > UserFormLimits.MAX_TOTAL_ANSWER_CHARS) {
            throw UserFormValidationException("总答案超过 ${UserFormLimits.MAX_TOTAL_ANSWER_CHARS} 字符上限")
        }
        val encodedAnswers = encodeAnswers(normalized)
        if (encodedAnswers.length > UserFormLimits.MAX_ANSWERS_JSON_CHARS) {
            throw UserFormValidationException("答案 JSON 超过 ${UserFormLimits.MAX_ANSWERS_JSON_CHARS} 字符上限")
        }
        return normalized
    }

    // ── Json 辅助 ──────────────────────────────────────────────────────────

    private fun JsonObject.requiredId(key: String, field: String): String {
        val value = requiredText(key, UserFormLimits.MAX_ID_CHARS, field)
        if (!UserFormLimits.ID_REGEX.matches(value)) {
            throw UserFormValidationException("$field 仅允许 [A-Za-z0-9_-]，长度 1..${UserFormLimits.MAX_ID_CHARS}")
        }
        return value
    }

    private fun JsonObject.requiredText(key: String, maxChars: Int, field: String): String {
        val text = optionalText(key, maxChars, field)
        if (text.isNullOrEmpty()) throw UserFormValidationException("$field 不能为空")
        return text
    }

    private fun JsonObject.optionalText(key: String, maxChars: Int, field: String): String? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive
            ?: throw UserFormValidationException("$field 必须是字符串")
        if (!primitive.isString) throw UserFormValidationException("$field 必须是字符串")
        val text = primitive.content.trim()
        if (text.length > maxChars) {
            throw UserFormValidationException("$field 超过 $maxChars 字符上限")
        }
        return text.ifEmpty { null }
    }

    private fun JsonObject.bool(key: String, default: Boolean): Boolean {
        val element = this[key] ?: return default
        if (element is JsonNull) return default
        val primitive = element as? JsonPrimitive
            ?: throw UserFormValidationException("$key 必须是布尔值")
        if (primitive.isString) throw UserFormValidationException("$key 必须是布尔值")
        return primitive.booleanOrNull ?: throw UserFormValidationException("$key 必须是布尔值")
    }

    private fun JsonObject.optionalInt(key: String, field: String): Int? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive
            ?: throw UserFormValidationException("$field 必须是整数")
        if (primitive.isString) throw UserFormValidationException("$field 必须是整数")
        return primitive.intOrNull ?: throw UserFormValidationException("$field 必须是整数")
    }
}
