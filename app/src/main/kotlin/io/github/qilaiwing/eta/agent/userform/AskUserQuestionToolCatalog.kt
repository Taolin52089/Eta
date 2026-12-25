package io.github.qilaiwing.eta.agent.userform

import io.github.qilaiwing.eta.agent.model.catalog.AgentToolSchema
import org.json.JSONArray
import org.json.JSONObject

/** 向用户提问工具 Schema：模型可提交 1–5 个结构化问题，由客户端聊天卡片收集答案。 */
internal object AskUserQuestionToolCatalog {
    const val TOOL_NAME = "ask_user_question"

    fun schema(): JSONObject {
        val optionProperties = JSONObject()
            .put(
                "id",
                JSONObject()
                    .put("type", "string")
                    .put("pattern", UserFormLimits.ID_REGEX.pattern)
                    .put("description", "选项唯一标识，仅 [A-Za-z0-9_-]，最长 ${UserFormLimits.MAX_ID_CHARS} 字符"),
            )
            .put(
                "label",
                JSONObject()
                    .put("type", "string")
                    .put("minLength", 1)
                    .put("maxLength", UserFormLimits.MAX_OPTION_LABEL_CHARS)
                    .put("description", "选项标签"),
            )
            .put(
                "description",
                JSONObject()
                    .put("type", "string")
                    .put("maxLength", UserFormLimits.MAX_OPTION_DESCRIPTION_CHARS)
                    .put("description", "可选的选项说明"),
            )
        val questionProperties = JSONObject()
            .put(
                "id",
                JSONObject()
                    .put("type", "string")
                    .put("pattern", UserFormLimits.ID_REGEX.pattern)
                    .put("description", "问题唯一标识，仅 [A-Za-z0-9_-]，最长 ${UserFormLimits.MAX_ID_CHARS} 字符"),
            )
            .put(
                "header",
                JSONObject()
                    .put("type", "string")
                    .put("maxLength", UserFormLimits.MAX_HEADER_CHARS)
                    .put("description", "可选短标题（≤${UserFormLimits.MAX_HEADER_CHARS} 字符）"),
            )
            .put(
                "question",
                JSONObject()
                    .put("type", "string")
                    .put("minLength", 1)
                    .put("maxLength", UserFormLimits.MAX_QUESTION_CHARS)
                    .put("description", "题干"),
            )
            .put(
                "description",
                JSONObject()
                    .put("type", "string")
                    .put("maxLength", UserFormLimits.MAX_QUESTION_DESCRIPTION_CHARS)
                    .put("description", "可选的题干补充说明（建议写清背景、目标与约束）"),
            )
            .put(
                "recommended_option_id",
                JSONObject()
                    .put("type", "string")
                    .put("pattern", UserFormLimits.ID_REGEX.pattern)
                    .put("description", "可选推荐选项 id，必须指向本问题已有 options 的 id；仅作提示，不会自动替用户选中"),
            )
            .put(
                "recommendation_reason",
                JSONObject()
                    .put("type", "string")
                    .put("maxLength", UserFormLimits.MAX_RECOMMENDATION_REASON_CHARS)
                    .put("description", "可选推荐理由：说明为什么推荐该方案、其他方案为什么不优先或适用条件；设置时必须同时设置 recommended_option_id"),
            )
            .put(
                "options",
                JSONObject()
                    .put("type", "array")
                    .put("maxItems", UserFormLimits.MAX_OPTIONS)
                    .put("description", "可选项（0–${UserFormLimits.MAX_OPTIONS} 个）；无选项时必须允许其他输入")
                    .put(
                        "items",
                        JSONObject()
                            .put("type", "object")
                            .put("properties", optionProperties)
                            .put("required", JSONArray(listOf("id", "label"))),
                    ),
            )
            .put(
                "multi_select",
                JSONObject()
                    .put("type", "boolean")
                    .put("default", false)
                    .put("description", "是否多选；默认 false（单选 max=1）"),
            )
            .put(
                "allow_other",
                JSONObject()
                    .put("type", "boolean")
                    .put("default", true)
                    .put("description", "是否允许自由输入（其他）；无 options 时必须为 true"),
            )
            .put(
                "allow_note",
                JSONObject()
                    .put("type", "boolean")
                    .put("default", false)
                    .put("description", "是否允许附加备注"),
            )
            .put(
                "required",
                JSONObject()
                    .put("type", "boolean")
                    .put("default", true)
                    .put("description", "是否必填；必填题需至少选择一项或填写其他"),
            )
            .put(
                "min_selections",
                JSONObject()
                    .put("type", "integer")
                    .put("minimum", 0)
                    .put("maximum", UserFormLimits.MAX_OPTIONS)
                    .put("description", "最少选择数（默认 0；单选 0–1）"),
            )
            .put(
                "max_selections",
                JSONObject()
                    .put("type", "integer")
                    .put("minimum", 0)
                    .put("maximum", UserFormLimits.MAX_OPTIONS)
                    .put("description", "最多选择数；单选固定为 1，多选默认等于选项数"),
            )
        val properties = JSONObject()
            .put(
                "title",
                JSONObject()
                    .put("type", "string")
                    .put("maxLength", UserFormLimits.MAX_TITLE_CHARS)
                    .put("description", "可选卡片标题"),
            )
            .put(
                "description",
                JSONObject()
                    .put("type", "string")
                    .put("maxLength", UserFormLimits.MAX_DESCRIPTION_CHARS)
                    .put("description", "可选补充说明"),
            )
            .put(
                "submit_label",
                JSONObject()
                    .put("type", "string")
                    .put("maxLength", UserFormLimits.MAX_SUBMIT_LABEL_CHARS)
                    .put("description", "可选提交按钮文案"),
            )
            .put(
                "allow_skip",
                JSONObject()
                    .put("type", "boolean")
                    .put("default", true)
                    .put("description", "是否允许用户跳过；默认 true"),
            )
            .put(
                "questions",
                JSONObject()
                    .put("type", "array")
                    .put("minItems", 1)
                    .put("maxItems", UserFormLimits.MAX_QUESTIONS)
                    .put("description", "问题列表（1–${UserFormLimits.MAX_QUESTIONS} 个）")
                    .put(
                        "items",
                        JSONObject()
                            .put("type", "object")
                            .put("properties", questionProperties)
                            .put("required", JSONArray(listOf("id", "question"))),
                    ),
            )
        return AgentToolSchema.function(
            name = TOOL_NAME,
            description = "在当前聊天中登记结构化选择卡片并立即返回 awaiting_user；表单会在当前回答结束后展示，" +
                "用户答案将作为下一条用户消息发送，而不是阻塞等待工具结果。" +
                "需要方案选择时用 2–5 个清晰方案（界面自动标 A/B/C…），在选项 description 写清差异、优缺点与为什么不选其他方案，" +
                "有明确更优默认时设置 recommended_option_id 与 recommendation_reason。" +
                "仅当确实缺少用户偏好/选择或关键信息有歧义时使用；能自行判断或已有上下文时不要询问。" +
                "同一轮把相关问题合并为一次调用（最多 ${UserFormLimits.MAX_QUESTIONS} 题），避免连续追问；" +
                "调用后应结束当前轮次并简短说明，不要编造或替用户选择答案，也不要重复调用同一表单；" +
                "不要用于敏感授权、密码、验证码或支付确认；" +
                "用户跳过或取消后应尊重结果，不要重复追问同一问题。",
            parameters = JSONObject()
                .put("type", "object")
                .put("properties", properties)
                .put("required", JSONArray(listOf("questions"))),
        )
    }

    fun appendTo(target: JSONArray) {
        target.put(schema())
    }
}
