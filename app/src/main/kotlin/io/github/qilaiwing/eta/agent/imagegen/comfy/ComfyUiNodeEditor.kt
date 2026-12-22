package io.github.qilaiwing.eta.agent.imagegen.comfy

import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.imagegen.ImageGenException
import io.github.qilaiwing.eta.core.AppStrings
import io.github.qilaiwing.eta.data.model.ComfyUiImageConfig
import io.github.qilaiwing.eta.data.model.ComfyUiPlaceholderRole
import io.github.qilaiwing.eta.data.model.ComfyUiWorkflowTemplate
import java.math.BigDecimal
import org.json.JSONArray
import org.json.JSONObject

internal enum class ComfyUiEditableFieldType {
    COMBO,
    INT,
    FLOAT,
    BOOLEAN,
    STRING,
}

internal data class ComfyUiEditableField(
    val nodeId: String,
    val classType: String,
    val nodeTitle: String,
    val inputKey: String,
    val type: ComfyUiEditableFieldType,
    val rawValue: Any,
    val displayValue: String,
    val options: List<String> = emptyList(),
    val min: Double? = null,
    val max: Double? = null,
    val step: Double? = null,
    val multiline: Boolean = false,
    val isBound: Boolean = false,
    val boundRole: ComfyUiPlaceholderRole? = null,
    val valueMissingOnServer: Boolean = false,
)

internal data class ComfyUiEditableNode(
    val nodeId: String,
    val classType: String,
    val nodeTitle: String,
    val isCommon: Boolean,
    val specUnknown: Boolean,
    val fields: List<ComfyUiEditableField>,
)

internal data class ComfyUiNodeEditScan(
    val nodes: List<ComfyUiEditableNode>,
    val distinctClassTypes: List<String>,
)

internal sealed interface ComfyUiFieldValueEdit {
    data class StringValue(val value: String) : ComfyUiFieldValueEdit
    data class IntValue(val value: Long) : ComfyUiFieldValueEdit
    data class FloatValue(val value: Double) : ComfyUiFieldValueEdit
    data class BoolValue(val value: Boolean) : ComfyUiFieldValueEdit
}

/**
 * ComfyUI 工作流节点静态参数扫描与安全回写引擎。
 *
 * 严格遵循：
 * - 所有节点 ID 按字符串处理（完整支持子图节点 ID 如 `"6005:5996"`）；
 * - 跳过 [JSONArray] 节点连线与 [JSONObject] 嵌套值，只暴露标量输入；
 * - 已绑定角色或值包含 `__ETA_*` 占位符的字段标记为 `isBound = true`（只读），回写时强制拒绝修改；
 * - 严格保留 JSON 值类型（`Long` / `Double` / `Boolean` / 原始 `String`，绝不做路径分隔符归一化）；
 * - 强制执行 128 KiB 工作流体积上限，并保留原有 `bindings` 与 `sourceName`。
 */
internal object ComfyUiNodeEditor {
    private const val PLACEHOLDER_PREFIX = "__ETA_"

    fun extractDistinctClassTypes(template: ComfyUiWorkflowTemplate): List<String> {
        if (!template.isConfigured) return emptyList()
        val graph = runCatching { ComfyUiWorkflow.parseApiPromptGraph(template.taggedWorkflowJson) }
            .getOrNull() ?: return emptyList()
        val nodeIds = orderedNodeIds(graph)
        val result = LinkedHashSet<String>()
        for (nodeId in nodeIds) {
            val classType = graph.optJSONObject(nodeId)?.optString("class_type")?.trim().orEmpty()
            if (classType.isNotEmpty()) {
                result += classType
            }
        }
        return result.toList()
    }

    /**
     * 扫描工作流中的节点标量参数。
     *
     * 在线传入 [specs] 时使用节点元数据（COMBO 候选与数值范围），
     * 离线或节点在服务端不存在时自动回退至 JSON 原值类型。
     */
    fun scan(
        template: ComfyUiWorkflowTemplate,
        specs: Map<String, ComfyUiNodeSpec> = emptyMap(),
        unknownClassTypes: Set<String> = emptySet(),
    ): ComfyUiNodeEditScan {
        if (!template.isConfigured) {
            return ComfyUiNodeEditScan(nodes = emptyList(), distinctClassTypes = emptyList())
        }
        val graph = ComfyUiWorkflow.parseApiPromptGraph(template.taggedWorkflowJson)
        val nodeIds = orderedNodeIds(graph)
        val bindingsByKey = template.bindings.associateBy { it.nodeId to it.inputKey }
        val distinctClassTypes = LinkedHashSet<String>()
        val editableNodes = mutableListOf<ComfyUiEditableNode>()

        for (nodeId in nodeIds) {
            val node = graph.optJSONObject(nodeId) ?: continue
            val classType = node.optString("class_type").trim()
            if (classType.isEmpty()) continue
            distinctClassTypes += classType

            val inputs = node.optJSONObject("inputs") ?: continue
            val nodeSpec = specs[classType]
            val nodeTitle = extractNodeTitle(node, nodeSpec?.displayName?.ifBlank { classType } ?: classType)
            val fields = mutableListOf<ComfyUiEditableField>()

            for (inputKey in orderedKeys(inputs)) {
                val rawValue = inputs.opt(inputKey) ?: continue
                if (rawValue == JSONObject.NULL || rawValue is JSONArray || rawValue is JSONObject) {
                    continue
                }
                val binding = bindingsByKey[nodeId to inputKey]
                val hasPlaceholder = containsPlaceholderToken(rawValue)
                val isBound = binding != null || hasPlaceholder
                val boundRole = binding?.role ?: detectPlaceholderRole(rawValue)
                val inputSpec = nodeSpec?.inputs?.get(inputKey)

                val field = buildEditableField(
                    nodeId = nodeId,
                    classType = classType,
                    nodeTitle = nodeTitle,
                    inputKey = inputKey,
                    rawValue = rawValue,
                    inputSpec = inputSpec,
                    isBound = isBound,
                    boundRole = boundRole,
                )
                fields += field
            }

            if (fields.isNotEmpty()) {
                editableNodes += ComfyUiEditableNode(
                    nodeId = nodeId,
                    classType = classType,
                    nodeTitle = nodeTitle,
                    isCommon = isCommonClassType(classType),
                    specUnknown = classType in unknownClassTypes,
                    fields = fields,
                )
            }
        }

        val sortedNodes = editableNodes.sortedWith(
            compareByDescending<ComfyUiEditableNode> { it.isCommon }
                .thenBy { commonCategoryRank(it.classType) }
                .thenBy { nodeIdSortKey(it.nodeId).first }
                .thenBy { nodeIdSortKey(it.nodeId).second },
        )

        return ComfyUiNodeEditScan(
            nodes = sortedNodes,
            distinctClassTypes = distinctClassTypes.toList(),
        )
    }

    /**
     * 将用户编辑后的静态参数安全写回 [template.taggedWorkflowJson]，完整保留 `bindings` 与 `sourceName`。
     */
    fun applyStaticEdits(
        template: ComfyUiWorkflowTemplate,
        edits: Map<Pair<String, String>, ComfyUiFieldValueEdit>,
        nowMs: Long = System.currentTimeMillis(),
    ): ComfyUiWorkflowTemplate {
        if (edits.isEmpty()) return template
        val graph = ComfyUiWorkflow.parseApiPromptGraph(template.taggedWorkflowJson)
        val boundKeys = template.bindings.map { it.nodeId to it.inputKey }.toSet()

        for ((targetKey, edit) in edits) {
            val (nodeId, inputKey) = targetKey
            if (targetKey in boundKeys) {
                throw ImageGenException(
                    "COMFYUI_FIELD_BOUND_READONLY",
                    AppStrings.get(
                        R.string.comfyui_error_edit_bound_field,
                        "字段 %1\$s.%2\$s 由占位符自动注入，不能作为静态参数修改",
                        nodeId,
                        inputKey,
                    ),
                )
            }
            val node = graph.optJSONObject(nodeId)
                ?: throw ImageGenException(
                    "COMFYUI_NODE_FIELD_NOT_FOUND",
                    AppStrings.get(
                        R.string.comfyui_error_edit_field_missing,
                        "工作流中未找到节点字段 %1\$s.%2\$s",
                        nodeId,
                        inputKey,
                    ),
                )
            val inputs = node.optJSONObject("inputs")
            if (inputs == null || !inputs.has(inputKey)) {
                throw ImageGenException(
                    "COMFYUI_NODE_FIELD_NOT_FOUND",
                    AppStrings.get(
                        R.string.comfyui_error_edit_field_missing,
                        "工作流中未找到节点字段 %1\$s.%2\$s",
                        nodeId,
                        inputKey,
                    ),
                )
            }
            val currentVal = inputs.opt(inputKey)
            if (currentVal is JSONArray || currentVal is JSONObject) {
                throw ImageGenException(
                    "COMFYUI_FIELD_LINK_READONLY",
                    AppStrings.get(
                        R.string.comfyui_error_edit_link_field,
                        "字段 %1\$s.%2\$s 是节点连线或对象值，禁止覆盖",
                        nodeId,
                        inputKey,
                    ),
                )
            }
            if (containsPlaceholderToken(currentVal)) {
                throw ImageGenException(
                    "COMFYUI_FIELD_PLACEHOLDER_READONLY",
                    AppStrings.get(
                        R.string.comfyui_error_edit_bound_field,
                        "字段 %1\$s.%2\$s 由占位符自动注入，不能作为静态参数修改",
                        nodeId,
                        inputKey,
                    ),
                )
            }

            when (edit) {
                is ComfyUiFieldValueEdit.StringValue -> {
                    if (containsPlaceholderToken(edit.value)) {
                        throw ImageGenException(
                            "COMFYUI_FIELD_PLACEHOLDER_FORBIDDEN",
                            AppStrings.get(
                                R.string.comfyui_error_edit_placeholder_forbidden,
                                "静态参数不能包含 __ETA_* 占位符",
                            ),
                        )
                    }
                    inputs.put(inputKey, edit.value)
                }
                is ComfyUiFieldValueEdit.IntValue -> inputs.put(inputKey, edit.value)
                is ComfyUiFieldValueEdit.FloatValue -> {
                    if (!edit.value.isFinite()) {
                        throw ImageGenException(
                            "COMFYUI_INVALID_NUMBER",
                            AppStrings.get(R.string.comfyui_params_invalid_number, "请输入有效数字"),
                        )
                    }
                    inputs.put(inputKey, edit.value)
                }
                is ComfyUiFieldValueEdit.BoolValue -> inputs.put(inputKey, edit.value)
            }
        }

        val updatedJson = graph.toString()
        if (updatedJson.toByteArray(Charsets.UTF_8).size > ComfyUiImageConfig.MAX_WORKFLOW_BYTES) {
            throw ImageGenException(
                "COMFYUI_WORKFLOW_TOO_LARGE",
                AppStrings.get(R.string.comfyui_error_workflow_too_large, "工作流 JSON 体积超过 128 KiB 限制"),
            )
        }

        return template.copy(
            taggedWorkflowJson = updatedJson,
            updatedAt = nowMs,
        )
    }

    /**
     * 对表单中的文本草稿进行类型与边界校验，返回可回写的精确类型或错误文案。
     */
    fun parseAndValidateNumericInput(
        field: ComfyUiEditableField,
        rawText: String,
    ): Pair<ComfyUiFieldValueEdit?, String?> {
        val trimmed = rawText.trim()
        return when (field.type) {
            ComfyUiEditableFieldType.INT -> {
                val parsed = trimmed.toLongOrNull()
                    ?: return null to AppStrings.get(R.string.comfyui_params_invalid_integer, "请输入有效整数")
                val min = field.min
                val max = field.max
                if ((min != null && parsed.toDouble() < min) || (max != null && parsed.toDouble() > max)) {
                    return null to formatRangeError(min, max, isInteger = true)
                }
                ComfyUiFieldValueEdit.IntValue(parsed) to null
            }
            ComfyUiEditableFieldType.FLOAT -> {
                val parsed = trimmed.toDoubleOrNull()?.takeIf { it.isFinite() }
                    ?: return null to AppStrings.get(R.string.comfyui_params_invalid_number, "请输入有效数字")
                val min = field.min
                val max = field.max
                if ((min != null && parsed < min) || (max != null && parsed > max)) {
                    return null to formatRangeError(min, max, isInteger = false)
                }
                ComfyUiFieldValueEdit.FloatValue(parsed) to null
            }
            ComfyUiEditableFieldType.STRING,
            ComfyUiEditableFieldType.COMBO,
            -> ComfyUiFieldValueEdit.StringValue(rawText) to null
            ComfyUiEditableFieldType.BOOLEAN -> {
                val parsed = trimmed.toBooleanStrictOrNull()
                    ?: return null to AppStrings.get(R.string.comfyui_params_invalid_number, "请输入有效数字")
                ComfyUiFieldValueEdit.BoolValue(parsed) to null
            }
        }
    }

    internal fun isCommonClassType(classType: String): Boolean {
        val lower = classType.lowercase()
        return lower.contains("loader") ||
            lower.startsWith("ksampler") ||
            lower.startsWith("samplercustom") ||
            (lower.contains("empty") && lower.contains("latent")) ||
            lower.contains("encode")
    }

    internal fun containsPlaceholderToken(rawValue: Any?): Boolean {
        if (rawValue !is String) return false
        if (rawValue.contains(PLACEHOLDER_PREFIX)) return true
        return ComfyUiPlaceholderRole.entries.any { rawValue.contains(it.token) }
    }

    private fun detectPlaceholderRole(rawValue: Any?): ComfyUiPlaceholderRole? {
        if (rawValue !is String) return null
        ComfyUiPlaceholderRole.fromExactToken(rawValue)?.let { return it }
        return ComfyUiPlaceholderRole.entries.firstOrNull { rawValue.contains(it.token) }
    }

    private fun buildEditableField(
        nodeId: String,
        classType: String,
        nodeTitle: String,
        inputKey: String,
        rawValue: Any,
        inputSpec: ComfyUiInputSpec?,
        isBound: Boolean,
        boundRole: ComfyUiPlaceholderRole?,
    ): ComfyUiEditableField {
        val displayValue = formatScalarForDisplay(rawValue)
        if (inputSpec != null) {
            return when (inputSpec.kind) {
                ComfyUiInputKind.COMBO -> {
                    val comboValue = when {
                        rawValue is String -> rawValue
                        rawValue.toString() in inputSpec.options -> rawValue.toString()
                        else -> displayValue
                    }
                    val missingOnServer = !isBound &&
                        inputSpec.options.isNotEmpty() &&
                        comboValue !in inputSpec.options
                    ComfyUiEditableField(
                        nodeId = nodeId,
                        classType = classType,
                        nodeTitle = nodeTitle,
                        inputKey = inputKey,
                        type = ComfyUiEditableFieldType.COMBO,
                        rawValue = rawValue,
                        displayValue = comboValue,
                        options = inputSpec.options,
                        isBound = isBound,
                        boundRole = boundRole,
                        valueMissingOnServer = missingOnServer,
                    )
                }
                ComfyUiInputKind.INT -> ComfyUiEditableField(
                    nodeId = nodeId,
                    classType = classType,
                    nodeTitle = nodeTitle,
                    inputKey = inputKey,
                    type = ComfyUiEditableFieldType.INT,
                    rawValue = rawValue,
                    displayValue = displayValue,
                    min = inputSpec.min,
                    max = inputSpec.max,
                    step = inputSpec.step,
                    isBound = isBound,
                    boundRole = boundRole,
                )
                ComfyUiInputKind.FLOAT -> ComfyUiEditableField(
                    nodeId = nodeId,
                    classType = classType,
                    nodeTitle = nodeTitle,
                    inputKey = inputKey,
                    type = ComfyUiEditableFieldType.FLOAT,
                    rawValue = rawValue,
                    displayValue = displayValue,
                    min = inputSpec.min,
                    max = inputSpec.max,
                    step = inputSpec.step,
                    isBound = isBound,
                    boundRole = boundRole,
                )
                ComfyUiInputKind.BOOLEAN -> ComfyUiEditableField(
                    nodeId = nodeId,
                    classType = classType,
                    nodeTitle = nodeTitle,
                    inputKey = inputKey,
                    type = ComfyUiEditableFieldType.BOOLEAN,
                    rawValue = rawValue,
                    displayValue = displayValue,
                    isBound = isBound,
                    boundRole = boundRole,
                )
                ComfyUiInputKind.STRING -> ComfyUiEditableField(
                    nodeId = nodeId,
                    classType = classType,
                    nodeTitle = nodeTitle,
                    inputKey = inputKey,
                    type = ComfyUiEditableFieldType.STRING,
                    rawValue = rawValue,
                    displayValue = displayValue,
                    multiline = inputSpec.multiline || displayValue.contains('\n'),
                    isBound = isBound,
                    boundRole = boundRole,
                )
            }
        }

        // 离线或未知节点：回退至 JSON 原值类型
        val fallbackType = when (rawValue) {
            is Boolean -> ComfyUiEditableFieldType.BOOLEAN
            is Int, is Long -> ComfyUiEditableFieldType.INT
            is Number -> ComfyUiEditableFieldType.FLOAT
            else -> ComfyUiEditableFieldType.STRING
        }
        return ComfyUiEditableField(
            nodeId = nodeId,
            classType = classType,
            nodeTitle = nodeTitle,
            inputKey = inputKey,
            type = fallbackType,
            rawValue = rawValue,
            displayValue = displayValue,
            multiline = fallbackType == ComfyUiEditableFieldType.STRING &&
                (displayValue.contains('\n') || displayValue.length > 60),
            isBound = isBound,
            boundRole = boundRole,
        )
    }

    private fun commonCategoryRank(classType: String): Int {
        val lower = classType.lowercase()
        return when {
            lower.contains("loader") -> 0
            lower.startsWith("ksampler") || lower.startsWith("samplercustom") -> 1
            lower.contains("empty") && lower.contains("latent") -> 2
            lower.contains("encode") -> 3
            else -> 4
        }
    }

    private fun formatScalarForDisplay(rawValue: Any): String = when (rawValue) {
        is String -> rawValue
        is Boolean -> rawValue.toString()
        is Int, is Long -> rawValue.toString()
        is Double -> formatCleanDouble(rawValue)
        is Float -> formatCleanDouble(rawValue.toDouble())
        else -> rawValue.toString()
    }

    internal fun formatCleanDouble(value: Double): String {
        if (!value.isFinite()) return value.toString()
        val bd = BigDecimal.valueOf(value).stripTrailingZeros()
        val plain = bd.toPlainString()
        return if (plain == "-0") "0" else plain
    }

    private fun formatRangeError(min: Double?, max: Double?, isInteger: Boolean): String {
        fun fmt(v: Double): String = if (isInteger) v.toLong().toString() else formatCleanDouble(v)
        return when {
            min != null && max != null -> AppStrings.get(
                R.string.comfyui_params_out_of_range_both,
                "数值需在 %1\$s 到 %2\$s 之间",
                fmt(min),
                fmt(max),
            )
            min != null -> AppStrings.get(
                R.string.comfyui_params_out_of_range_min,
                "数值不能小于 %1\$s",
                fmt(min),
            )
            max != null -> AppStrings.get(
                R.string.comfyui_params_out_of_range_max,
                "数值不能大于 %1\$s",
                fmt(max),
            )
            else -> AppStrings.get(R.string.comfyui_params_invalid_number, "请输入有效数字")
        }
    }

    private fun extractNodeTitle(node: JSONObject, fallback: String): String {
        val metaTitle = node.optJSONObject("_meta")?.optString("title")?.trim().orEmpty()
        return metaTitle.ifEmpty { fallback }
    }

    private fun orderedNodeIds(graph: JSONObject): List<String> {
        val ids = mutableListOf<String>()
        val iter = graph.keys()
        while (iter.hasNext()) {
            val id = iter.next()
            val node = graph.optJSONObject(id) ?: continue
            if (node.optString("class_type").isNotBlank() && node.optJSONObject("inputs") != null) {
                ids += id
            }
        }
        return ids.sortedWith(compareBy({ nodeIdSortKey(it).first }, { nodeIdSortKey(it).second }))
    }

    private fun nodeIdSortKey(id: String): Pair<Long, String> {
        val numeric = id.toLongOrNull()
        return if (numeric != null) numeric to id else Long.MAX_VALUE to id
    }

    private fun orderedKeys(obj: JSONObject): List<String> {
        val keys = mutableListOf<String>()
        val iter = obj.keys()
        while (iter.hasNext()) {
            keys += iter.next()
        }
        return keys.sorted()
    }
}
