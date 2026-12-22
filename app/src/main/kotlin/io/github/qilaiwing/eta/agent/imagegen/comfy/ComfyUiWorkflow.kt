package io.github.qilaiwing.eta.agent.imagegen.comfy

import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.imagegen.ImageGenException
import io.github.qilaiwing.eta.core.AppStrings
import io.github.qilaiwing.eta.data.model.ComfyUiFieldBinding
import io.github.qilaiwing.eta.data.model.ComfyUiImageConfig
import io.github.qilaiwing.eta.data.model.ComfyUiPlaceholderRole
import io.github.qilaiwing.eta.data.model.ComfyUiWorkflowTemplate
import io.github.qilaiwing.eta.data.model.ImageGenAspectRatio
import io.github.qilaiwing.eta.data.model.ImageGenResolution
import java.security.SecureRandom
import org.json.JSONArray
import org.json.JSONObject

internal data class ComfyUiInputCandidate(
    val nodeId: String,
    val classType: String,
    val nodeTitle: String,
    val inputKey: String,
    val currentValuePreview: String,
    val originalValue: String,
    val originalValueType: String,
    val suggestedRole: ComfyUiPlaceholderRole?,
    val alreadyTagged: Boolean,
)

internal data class ComfyUiWorkflowInspection(
    val normalizedPromptJson: String,
    val nodeCount: Int,
    val candidates: List<ComfyUiInputCandidate>,
    val suggestedBindings: List<ComfyUiFieldBinding>,
)

internal data class ComfyUiCompileParams(
    val prompt: String,
    val negativePrompt: String = "",
    val seed: Long,
    val width: Int,
    val height: Int,
    val batchSize: Int = 1,
    val uploadedImageNames: List<String> = emptyList(),
)

internal data class ComfyUiCompiledWorkflow(
    val promptGraph: JSONObject,
    val resolvedSeed: Long?,
    val width: Int,
    val height: Int,
)

internal data class ComfyUiNativeSize(
    val width: Int?,
    val height: Int?,
    val widthBound: Boolean,
    val heightBound: Boolean,
)

/**
 * ComfyUI API 工作流导入校验、节点确定性识别、打标与对象级安全编译。
 *
 * 严格遵循：
 * 1. 所有节点 ID 均按字符串处理，支持子图节点 ID（例如 `"6005:5996"`）；
 * 2. 仅通过 [JSONObject] 遍历 `prompt.<nodeId>.inputs.*` 注入，跳过 [JSONArray] 链接数组；
 * 3. 绝不做整串原始字符串替换，绝不对注入结果二次扫描。
 */
internal object ComfyUiWorkflow {
    /** JavaScript / JSON 双精度精确整数上限 (2^53 - 1)。 */
    const val MAX_SAFE_SEED: Long = (1L shl 53) - 1L
    private const val MIN_NATIVE_DIMENSION = 1
    private const val MAX_NATIVE_DIMENSION = 16384
    private const val MAX_TRAVERSAL_DEPTH = 10
    private val secureRandom = SecureRandom()
    private val numericStringRegex = Regex("""^[+-]?\d+(?:\.\d+)?$""")
    private val textPlaceholderRegex = Regex(
        "${Regex.escape(ComfyUiPlaceholderRole.PROMPT.token)}|${Regex.escape(ComfyUiPlaceholderRole.NEGATIVE.token)}",
    )

    private val SAMPLER_CLASS_TYPES = setOf(
        "KSampler",
        "KSamplerAdvanced",
        "SamplerCustom",
        "SamplerCustomAdvanced",
        "KSamplerSelect",
    )

    private val TEXT_ENCODE_KEYS = listOf("text", "prompt", "text_g", "text_l", "clip_l", "t5xxl", "string", "value")
    private val CONDITIONING_PASSTHROUGH_KEYS = listOf(
        "conditioning",
        "conditioning_1",
        "conditioning_2",
        "positive",
        "negative",
        "cond",
        "guider",
    )
    private val SEED_KEYS = listOf("noise_seed", "seed")

    fun nextRandomSeed(): Long {
        // 均匀落在 [0, 2^53)
        return (secureRandom.nextLong() ushr 11)
    }

    /** 解析并验证 API 工作流 JSON，自动解包顶层 `{"prompt": {...}}`，拒绝 UI 工作流与超限 JSON。 */
    fun parseApiPromptGraph(rawJson: String): JSONObject {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            throw ImageGenException(
                "COMFYUI_EMPTY_WORKFLOW",
                AppStrings.get(R.string.comfyui_error_workflow_empty, "工作流 JSON 不能为空"),
            )
        }
        // UTF-8 单字符至少占 1 字节，先按 length 粗判避免超大粘贴内容触发 toByteArray OOM
        if (trimmed.length > ComfyUiImageConfig.MAX_WORKFLOW_BYTES) {
            throw ImageGenException(
                "COMFYUI_WORKFLOW_TOO_LARGE",
                AppStrings.get(
                    R.string.comfyui_error_workflow_too_large,
                    "工作流 JSON 体积超过 128 KiB 限制",
                ),
            )
        }
        val utf8Bytes = trimmed.toByteArray(Charsets.UTF_8).size
        if (utf8Bytes > ComfyUiImageConfig.MAX_WORKFLOW_BYTES) {
            throw ImageGenException(
                "COMFYUI_WORKFLOW_TOO_LARGE",
                AppStrings.get(
                    R.string.comfyui_error_workflow_too_large,
                    "工作流 JSON 体积超过 128 KiB 限制",
                ),
            )
        }
        val root = try {
            JSONObject(trimmed)
        } catch (_: Exception) {
            throw ImageGenException(
                "COMFYUI_INVALID_WORKFLOW_JSON",
                AppStrings.get(R.string.comfyui_error_workflow_invalid_json, "工作流内容不是合法的 JSON 对象"),
            )
        }
        if (isUiWorkflowJson(root)) {
            throw ImageGenException(
                "COMFYUI_UI_WORKFLOW_NOT_API",
                AppStrings.get(
                    R.string.comfyui_error_ui_workflow_detected,
                    "检测到的是 ComfyUI 界面工作流，请在 ComfyUI 菜单中使用「导出 (API)」后重新导入",
                ),
            )
        }
        val unwrapped = unwrapPromptWrapper(root)
        val validNodeCount = countApiNodes(unwrapped)
        if (validNodeCount <= 0) {
            throw ImageGenException(
                "COMFYUI_NO_API_NODES",
                AppStrings.get(
                    R.string.comfyui_error_workflow_no_nodes,
                    "工作流中未找到有效的 ComfyUI API 节点（缺少 class_type / inputs 结构）",
                ),
            )
        }
        return unwrapped
    }

    /** 导入时对工作流做确定性节点识别，返回全部可绑定标量字段候选与推荐角色。 */
    fun inspectWorkflow(rawJson: String): ComfyUiWorkflowInspection {
        val graph = parseApiPromptGraph(rawJson)
        val nodeIds = orderedNodeIds(graph)
        val nodes = nodeIds.associateWith { graph.getJSONObject(it) }

        val assignedRoles = LinkedHashMap<Pair<String, String>, ComfyUiPlaceholderRole>()
        val usedRoles = LinkedHashSet<ComfyUiPlaceholderRole>()

        fun assign(nodeId: String, inputKey: String, role: ComfyUiPlaceholderRole) {
            val pair = nodeId to inputKey
            if (pair in assignedRoles) return
            if (role !in listOf(ComfyUiPlaceholderRole.PROMPT, ComfyUiPlaceholderRole.NEGATIVE) && role in usedRoles) {
                return
            }
            assignedRoles[pair] = role
            usedRoles += role
        }

        // 1. 优先识别已有占位符（重新编辑已打标模板或用户手动预埋占位符）
        for (nodeId in nodeIds) {
            val inputs = nodes[nodeId]?.optJSONObject("inputs") ?: continue
            for (inputKey in orderedKeys(inputs)) {
                val value = inputs.opt(inputKey)
                if (value !is String) continue
                val exact = ComfyUiPlaceholderRole.fromExactToken(value)
                if (exact != null) {
                    assign(nodeId, inputKey, exact)
                    continue
                }
                if (value.contains(ComfyUiPlaceholderRole.PROMPT.token)) {
                    assign(nodeId, inputKey, ComfyUiPlaceholderRole.PROMPT)
                } else if (value.contains(ComfyUiPlaceholderRole.NEGATIVE.token)) {
                    assign(nodeId, inputKey, ComfyUiPlaceholderRole.NEGATIVE)
                }
            }
        }

        // 2. 从采样器节点确定性追踪 Seed / Positive / Negative / Latent 尺寸
        val samplerIds = nodeIds.filter { id ->
            val cls = nodes[id]?.optString("class_type").orEmpty()
            isSamplerClass(cls)
        }

        // 2a. Seed 识别（含 KSampler.seed、KSamplerAdvanced.noise_seed、SamplerCustomAdvanced -> noise -> RandomNoise.noise_seed）
        if (ComfyUiPlaceholderRole.SEED !in usedRoles) {
            detectSeedBinding(nodeIds, samplerIds, nodes)?.let { (nId, key) ->
                assign(nId, key, ComfyUiPlaceholderRole.SEED)
            }
        }

        // 2b. Positive / Negative Prompt 识别
        if (ComfyUiPlaceholderRole.PROMPT !in usedRoles || ComfyUiPlaceholderRole.NEGATIVE !in usedRoles) {
            detectPromptBindings(nodeIds, samplerIds, nodes).forEach { (role, target) ->
                if (role !in usedRoles) {
                    assign(target.first, target.second, role)
                }
            }
        }

        // 2c. Width / Height / Batch 识别
        if (ComfyUiPlaceholderRole.WIDTH !in usedRoles ||
            ComfyUiPlaceholderRole.HEIGHT !in usedRoles ||
            ComfyUiPlaceholderRole.BATCH !in usedRoles
        ) {
            detectLatentSizeBindings(nodeIds, samplerIds, nodes).forEach { (role, target) ->
                if (role !in usedRoles) {
                    assign(target.first, target.second, role)
                }
            }
        }

        // 2d. LoadImage 参考图节点识别（按节点顺序分配 IMAGE_1..IMAGE_4）
        detectLoadImageBindings(nodeIds, nodes, usedRoles).forEach { (role, target) ->
            assign(target.first, target.second, role)
        }

        // 3. 收集全部可供用户下拉修正的标量输入候选（跳过链接数组），将推荐项排在前面
        val candidates = mutableListOf<ComfyUiInputCandidate>()
        for (nodeId in nodeIds) {
            val node = nodes[nodeId] ?: continue
            val classType = node.optString("class_type").trim()
            if (classType.isEmpty()) continue
            val nodeTitle = extractNodeTitle(node, classType)
            val inputs = node.optJSONObject("inputs") ?: continue
            for (inputKey in orderedKeys(inputs)) {
                val rawValue = inputs.opt(inputKey) ?: continue
                if (rawValue is JSONArray || rawValue is JSONObject) continue
                val role = assignedRoles[nodeId to inputKey]
                if (role == null && !isCandidateEditableField(classType, inputKey, rawValue)) continue
                val (serializedValue, valueType) = serializeOriginalValue(rawValue)
                val alreadyTagged = rawValue is String && (
                    ComfyUiPlaceholderRole.fromExactToken(rawValue) != null ||
                        rawValue.contains(ComfyUiPlaceholderRole.PROMPT.token) ||
                        rawValue.contains(ComfyUiPlaceholderRole.NEGATIVE.token)
                    )
                candidates += ComfyUiInputCandidate(
                    nodeId = nodeId,
                    classType = classType,
                    nodeTitle = nodeTitle,
                    inputKey = inputKey,
                    currentValuePreview = buildValuePreview(rawValue),
                    originalValue = serializedValue,
                    originalValueType = valueType,
                    suggestedRole = role,
                    alreadyTagged = alreadyTagged,
                )
            }
        }

        val sortedCandidates = candidates.sortedWith(
            compareBy<ComfyUiInputCandidate> { it.suggestedRole == null }
                .thenBy { it.suggestedRole?.ordinal ?: Int.MAX_VALUE },
        )

        val suggestedBindings = sortedCandidates.mapNotNull { candidate ->
            val role = candidate.suggestedRole ?: return@mapNotNull null
            ComfyUiFieldBinding(
                nodeId = candidate.nodeId,
                inputKey = candidate.inputKey,
                role = role,
                classType = candidate.classType,
                nodeTitle = candidate.nodeTitle,
                originalValue = candidate.originalValue,
                originalValueType = candidate.originalValueType,
            )
        }

        return ComfyUiWorkflowInspection(
            normalizedPromptJson = graph.toString(),
            nodeCount = nodeIds.size,
            candidates = sortedCandidates,
            suggestedBindings = suggestedBindings,
        )
    }

    /**
     * 将用户确认的节点角色绑定写入打标工作流 JSON，并保留各 binding 的 `originalValue`（≤ 4 KiB）。
     */
    fun applyBindings(
        rawWorkflowJson: String,
        bindings: List<ComfyUiFieldBinding>,
        sourceName: String = "",
        previousBindings: List<ComfyUiFieldBinding> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
    ): ComfyUiWorkflowTemplate {
        val graph = parseApiPromptGraph(rawWorkflowJson)
        val previousMap = previousBindings.associateBy { it.nodeId to it.inputKey }
        val activeBindingKeys = bindings.map { it.nodeId to it.inputKey }.toSet()
        val normalizedBindings = mutableListOf<ComfyUiFieldBinding>()

        // P0：对已被用户解绑的旧字段，若当前仍为占位符则必须还原其原始值与类型，防止残留 token
        for (prev in previousBindings) {
            val pair = prev.nodeId to prev.inputKey
            if (pair in activeBindingKeys) continue
            val inputs = graph.optJSONObject(prev.nodeId)?.optJSONObject("inputs") ?: continue
            if (!inputs.has(prev.inputKey)) continue
            val currentVal = inputs.opt(prev.inputKey)
            if (currentVal is JSONArray || currentVal is JSONObject) continue
            if (containsAnyPlaceholder(currentVal)) {
                val origHasPlaceholder = ComfyUiNodeEditor.containsPlaceholderToken(prev.originalValue)
                val restored = if (origHasPlaceholder) {
                    ""
                } else {
                    restoreOriginalValue(prev.originalValue, prev.originalValueType)
                }
                inputs.put(prev.inputKey, restored)
            }
        }

        for (binding in bindings) {
            val node = graph.optJSONObject(binding.nodeId) ?: continue
            val inputs = node.optJSONObject("inputs") ?: continue
            if (!inputs.has(binding.inputKey)) continue
            val currentVal = inputs.opt(binding.inputKey)
            if (currentVal is JSONArray || currentVal is JSONObject) continue

            val prev = previousMap[binding.nodeId to binding.inputKey]
            val currentIsPlaceholder = containsAnyPlaceholder(currentVal)
            val (rawOrigVal, rawOrigType) = if (currentIsPlaceholder && prev != null) {
                truncateUtf8(prev.originalValue, ComfyUiImageConfig.MAX_ORIGINAL_VALUE_BYTES) to prev.originalValueType
            } else if (binding.originalValue.isNotEmpty() && currentIsPlaceholder) {
                truncateUtf8(binding.originalValue, ComfyUiImageConfig.MAX_ORIGINAL_VALUE_BYTES) to binding.originalValueType
            } else {
                serializeOriginalValue(currentVal)
            }
            val (origVal, origType) = if (ComfyUiNodeEditor.containsPlaceholderToken(rawOrigVal)) {
                "" to ComfyUiFieldBinding.VALUE_TYPE_STRING
            } else {
                rawOrigVal to rawOrigType
            }

            val nextValue = when {
                binding.role == ComfyUiPlaceholderRole.PROMPT &&
                    currentVal is String &&
                    currentVal.contains(ComfyUiPlaceholderRole.PROMPT.token) -> currentVal
                binding.role == ComfyUiPlaceholderRole.NEGATIVE &&
                    currentVal is String &&
                    currentVal.contains(ComfyUiPlaceholderRole.NEGATIVE.token) -> currentVal
                else -> binding.role.token
            }
            inputs.put(binding.inputKey, nextValue)

            val classType = binding.classType.ifBlank { node.optString("class_type").trim() }
            val nodeTitle = binding.nodeTitle.ifBlank { extractNodeTitle(node, classType) }
            normalizedBindings += ComfyUiFieldBinding(
                nodeId = binding.nodeId,
                inputKey = binding.inputKey,
                role = binding.role,
                classType = classType,
                nodeTitle = nodeTitle,
                originalValue = origVal,
                originalValueType = origType,
            )
        }

        val taggedJson = graph.toString()
        if (taggedJson.length > ComfyUiImageConfig.MAX_WORKFLOW_BYTES ||
            taggedJson.toByteArray(Charsets.UTF_8).size > ComfyUiImageConfig.MAX_WORKFLOW_BYTES
        ) {
            throw ImageGenException(
                "COMFYUI_WORKFLOW_TOO_LARGE",
                AppStrings.get(
                    R.string.comfyui_error_workflow_too_large,
                    "工作流 JSON 体积超过 128 KiB 限制",
                ),
            )
        }
        return ComfyUiWorkflowTemplate(
            taggedWorkflowJson = taggedJson,
            bindings = normalizedBindings,
            sourceName = sourceName.trim(),
            updatedAt = nowMs,
        )
    }

    /**
     * 对象级安全编译：
     * - 仅遍历 `prompt.<nodeId>.inputs.*`；
     * - 严格跳过 [JSONArray] 节点连接数组；
     * - 数值占位符严格写入 JSON 数值；
     * - 文本占位符单遍替换，绝不对注入后的内容二次扫描；
     * - 负向提示词留空时回退到对应 binding 的 `originalValue`。
     */
    fun compile(
        template: ComfyUiWorkflowTemplate,
        params: ComfyUiCompileParams,
    ): ComfyUiCompiledWorkflow {
        val graph = parseApiPromptGraph(template.taggedWorkflowJson)
        val negativeOriginalByKey = template.bindings
            .filter { it.role == ComfyUiPlaceholderRole.NEGATIVE }
            .associate { (it.nodeId to it.inputKey) to it.originalValue }

        // 先收集工作流中实际使用的图片角色并按角色序压缩索引，确保跳号绑定（如 IMAGE_1 + IMAGE_3）
        // 与 countImagePlaceholders 及上传参考图顺序完全一致
        val presentImageRoles = collectImageRoles(graph)
        val imageIndexByRole = presentImageRoles
            .sortedBy { it.ordinal }
            .withIndex()
            .associate { (idx, role) -> role to idx }
        var seedInjected = false

        for (nodeId in orderedNodeIds(graph)) {
            val inputs = graph.optJSONObject(nodeId)?.optJSONObject("inputs") ?: continue
            for (inputKey in orderedKeys(inputs)) {
                // 严禁改动链接数组 [nodeId, slot] 或非字符串值
                val rawValue = inputs.opt(inputKey) as? String ?: continue

                when (rawValue) {
                    ComfyUiPlaceholderRole.SEED.token -> {
                        inputs.put(inputKey, params.seed)
                        seedInjected = true
                    }
                    ComfyUiPlaceholderRole.WIDTH.token -> {
                        inputs.put(inputKey, params.width)
                    }
                    ComfyUiPlaceholderRole.HEIGHT.token -> {
                        inputs.put(inputKey, params.height)
                    }
                    ComfyUiPlaceholderRole.BATCH.token -> {
                        inputs.put(inputKey, params.batchSize)
                    }
                    ComfyUiPlaceholderRole.IMAGE_1.token,
                    ComfyUiPlaceholderRole.IMAGE_2.token,
                    ComfyUiPlaceholderRole.IMAGE_3.token,
                    ComfyUiPlaceholderRole.IMAGE_4.token,
                    -> {
                        val role = ComfyUiPlaceholderRole.fromExactToken(rawValue)!!
                        val slotIdx = imageIndexByRole[role] ?: 0
                        inputs.put(inputKey, requireUploadedImage(params.uploadedImageNames, slotIdx))
                    }
                    else -> {
                        val hasPrompt = rawValue.contains(ComfyUiPlaceholderRole.PROMPT.token)
                        val hasNegative = rawValue.contains(ComfyUiPlaceholderRole.NEGATIVE.token)
                        if (hasPrompt || hasNegative) {
                            val effectiveNegative = params.negativePrompt.trim().ifEmpty {
                                negativeOriginalByKey[nodeId to inputKey]
                                    ?.takeUnless { it.contains(ComfyUiPlaceholderRole.NEGATIVE.token) }
                                    .orEmpty()
                            }
                            // 单遍扫描原始模板串，不对注入值二次扫描
                            val replaced = textPlaceholderRegex.replace(rawValue) { match ->
                                when (match.value) {
                                    ComfyUiPlaceholderRole.PROMPT.token -> params.prompt
                                    ComfyUiPlaceholderRole.NEGATIVE.token -> effectiveNegative
                                    else -> match.value
                                }
                            }
                            inputs.put(inputKey, replaced)
                        }
                    }
                }
            }
        }

        return ComfyUiCompiledWorkflow(
            promptGraph = graph,
            resolvedSeed = if (seedInjected) params.seed else null,
            width = params.width,
            height = params.height,
        )
    }

    /** 统计已打标模板中实际包含的 `__ETA_IMAGE*` 槽位数量（0..4）。 */
    fun countImagePlaceholders(taggedWorkflowJson: String): Int {
        if (taggedWorkflowJson.isBlank()) return 0
        val graph = runCatching { parseApiPromptGraph(taggedWorkflowJson) }.getOrNull() ?: return 0
        return collectImageRoles(graph).size.coerceIn(0, 4)
    }

    /**
     * 单边独立解析工作流原生尺寸（有效范围 1..16384）：
     * 1. 若 bindings 中存在 WIDTH / HEIGHT，优先解析其 originalValue；
     * 2. 若无绑定或 originalValue 不可解析，则扫描 taggedWorkflowJson（优先 Empty*Latent* 节点，
     *    其次任意含数值 width / height 输入的节点，跳过连线数组、非数值与 __ETA_* 占位符）；
     * 3. 仍无法确定则对应维度返回 null。
     */
    fun resolveNativeSize(template: ComfyUiWorkflowTemplate): ComfyUiNativeSize {
        val widthBindings = template.bindings.filter { it.role == ComfyUiPlaceholderRole.WIDTH }
        val heightBindings = template.bindings.filter { it.role == ComfyUiPlaceholderRole.HEIGHT }
        val graph = if (template.taggedWorkflowJson.isNotBlank()) {
            runCatching { parseApiPromptGraph(template.taggedWorkflowJson) }.getOrNull()
        } else {
            null
        }
        val nodeIds = if (graph != null) orderedNodeIds(graph) else emptyList()

        var graphHasWidthToken = false
        var graphHasHeightToken = false
        if (graph != null) {
            for (nodeId in nodeIds) {
                val inputs = graph.optJSONObject(nodeId)?.optJSONObject("inputs") ?: continue
                for (inputKey in orderedKeys(inputs)) {
                    val value = inputs.opt(inputKey) as? String ?: continue
                    if (value == ComfyUiPlaceholderRole.WIDTH.token) graphHasWidthToken = true
                    if (value == ComfyUiPlaceholderRole.HEIGHT.token) graphHasHeightToken = true
                }
            }
        }

        val width = widthBindings.firstNotNullOfOrNull { parseNativeDimension(it.originalValue) }
            ?: resolveNativeDimensionFromGraph(graph, nodeIds, "width")
        val height = heightBindings.firstNotNullOfOrNull { parseNativeDimension(it.originalValue) }
            ?: resolveNativeDimensionFromGraph(graph, nodeIds, "height")

        return ComfyUiNativeSize(
            width = width,
            height = height,
            widthBound = widthBindings.isNotEmpty() || graphHasWidthToken,
            heightBound = heightBindings.isNotEmpty() || graphHasHeightToken,
        )
    }

    private fun resolveNativeDimensionFromGraph(
        graph: JSONObject?,
        nodeIds: List<String>,
        inputKey: String,
    ): Int? {
        if (graph == null) return null
        // 优先扫描 Empty*Latent* 节点
        for (nodeId in nodeIds) {
            val node = graph.optJSONObject(nodeId) ?: continue
            val cls = node.optString("class_type")
            if (!cls.contains("Empty", ignoreCase = true) || !cls.contains("Latent", ignoreCase = true)) {
                continue
            }
            val inputs = node.optJSONObject("inputs") ?: continue
            if (!inputs.has(inputKey)) continue
            parseNativeDimension(inputs.opt(inputKey))?.let { return it }
        }
        // 其次扫描任意含数值 width / height 输入的节点
        for (nodeId in nodeIds) {
            val inputs = graph.optJSONObject(nodeId)?.optJSONObject("inputs") ?: continue
            if (!inputs.has(inputKey)) continue
            parseNativeDimension(inputs.opt(inputKey))?.let { return it }
        }
        return null
    }

    private fun parseNativeDimension(raw: Any?): Int? = when (raw) {
        null, JSONObject.NULL, is JSONArray, is JSONObject, is Boolean -> null
        is Int -> raw.takeIf { it in MIN_NATIVE_DIMENSION..MAX_NATIVE_DIMENSION }
        is Long -> raw.takeIf { it in MIN_NATIVE_DIMENSION.toLong()..MAX_NATIVE_DIMENSION.toLong() }?.toInt()
        is Number -> {
            val d = raw.toDouble()
            if (d.isFinite() && d == kotlin.math.floor(d) &&
                d >= MIN_NATIVE_DIMENSION.toDouble() && d <= MAX_NATIVE_DIMENSION.toDouble()
            ) {
                d.toInt()
            } else {
                null
            }
        }
        is String -> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty() ||
                ComfyUiNodeEditor.containsPlaceholderToken(trimmed) ||
                !numericStringRegex.matches(trimmed)
            ) {
                null
            } else {
                val asLong = trimmed.toLongOrNull()
                if (asLong != null) {
                    asLong.takeIf { it in MIN_NATIVE_DIMENSION.toLong()..MAX_NATIVE_DIMENSION.toLong() }?.toInt()
                } else {
                    val d = trimmed.toDoubleOrNull()
                    if (d != null && d.isFinite() && d == kotlin.math.floor(d) &&
                        d >= MIN_NATIVE_DIMENSION.toDouble() && d <= MAX_NATIVE_DIMENSION.toDouble()
                    ) {
                        d.toInt()
                    } else {
                        null
                    }
                }
            }
        }
        else -> null
    }

    private fun collectImageRoles(graph: JSONObject): Set<ComfyUiPlaceholderRole> {
        val found = LinkedHashSet<ComfyUiPlaceholderRole>()
        for (nodeId in orderedNodeIds(graph)) {
            val inputs = graph.optJSONObject(nodeId)?.optJSONObject("inputs") ?: continue
            for (inputKey in orderedKeys(inputs)) {
                val rawValue = inputs.opt(inputKey) as? String ?: continue
                val role = ComfyUiPlaceholderRole.fromExactToken(rawValue)
                if (role != null && role.isImageRole) {
                    found += role
                }
            }
        }
        return found
    }

    private fun containsAnyPlaceholder(value: Any?): Boolean {
        if (value !is String) return false
        return ComfyUiPlaceholderRole.fromExactToken(value) != null ||
            value.contains(ComfyUiPlaceholderRole.PROMPT.token) ||
            value.contains(ComfyUiPlaceholderRole.NEGATIVE.token)
    }

    /** 按比例与清晰度档位映射 64 像素对齐宽高（当工作流未绑定宽高占位符时不会生效）。 */
    fun resolveDimensions(
        aspectRatio: ImageGenAspectRatio,
        resolution: ImageGenResolution,
    ): Pair<Int, Int> = when (resolution) {
        ImageGenResolution.R_1K -> when (aspectRatio) {
            ImageGenAspectRatio.AUTO, ImageGenAspectRatio.RATIO_1_1 -> 1024 to 1024
            ImageGenAspectRatio.RATIO_16_9 -> 1344 to 768
            ImageGenAspectRatio.RATIO_9_16 -> 768 to 1344
            ImageGenAspectRatio.RATIO_4_3 -> 1152 to 896
            ImageGenAspectRatio.RATIO_3_4 -> 896 to 1152
            ImageGenAspectRatio.RATIO_3_2 -> 1216 to 832
            ImageGenAspectRatio.RATIO_2_3 -> 832 to 1216
        }
        ImageGenResolution.R_2K -> when (aspectRatio) {
            ImageGenAspectRatio.AUTO, ImageGenAspectRatio.RATIO_1_1 -> 1536 to 1536
            ImageGenAspectRatio.RATIO_16_9 -> 1920 to 1088
            ImageGenAspectRatio.RATIO_9_16 -> 1088 to 1920
            ImageGenAspectRatio.RATIO_4_3 -> 1728 to 1280
            ImageGenAspectRatio.RATIO_3_4 -> 1280 to 1728
            ImageGenAspectRatio.RATIO_3_2 -> 1792 to 1216
            ImageGenAspectRatio.RATIO_2_3 -> 1216 to 1792
        }
        ImageGenResolution.R_4K -> when (aspectRatio) {
            ImageGenAspectRatio.AUTO, ImageGenAspectRatio.RATIO_1_1 -> 2048 to 2048
            ImageGenAspectRatio.RATIO_16_9 -> 2688 to 1536
            ImageGenAspectRatio.RATIO_9_16 -> 1536 to 2688
            ImageGenAspectRatio.RATIO_4_3 -> 2304 to 1728
            ImageGenAspectRatio.RATIO_3_4 -> 1728 to 2304
            ImageGenAspectRatio.RATIO_3_2 -> 2432 to 1664
            ImageGenAspectRatio.RATIO_2_3 -> 1664 to 2432
        }
    }

    // -------------------------------------------------------------------------
    // 内部识别与追踪辅助
    // -------------------------------------------------------------------------

    private fun requireUploadedImage(names: List<String>, index: Int): String =
        names.getOrNull(index)?.takeIf { it.isNotBlank() }
            ?: throw ImageGenException(
                "COMFYUI_MISSING_REFERENCE_IMAGE",
                AppStrings.get(
                    R.string.comfyui_error_missing_reference_image,
                    "图生图工作流需要第 %1\$d 张参考图，但本次仅提供了 %2\$d 张",
                    index + 1,
                    names.size,
                ),
            )

    private fun isUiWorkflowJson(root: JSONObject): Boolean {
        val hasUiArrays = root.optJSONArray("nodes") != null && root.optJSONArray("links") != null
        if (!hasUiArrays) return false
        return countApiNodes(root) == 0 && root.optJSONObject("prompt") == null
    }

    private fun unwrapPromptWrapper(root: JSONObject): JSONObject {
        val wrapped = root.optJSONObject("prompt")
        if (wrapped != null && countApiNodes(wrapped) > 0 && countApiNodes(root) == 0) {
            return wrapped
        }
        return root
    }

    private fun countApiNodes(obj: JSONObject): Int {
        var count = 0
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val child = obj.optJSONObject(k) ?: continue
            if (child.optString("class_type").isNotBlank() && child.optJSONObject("inputs") != null) {
                count++
            }
        }
        return count
    }

    private fun orderedNodeIds(graph: JSONObject): List<String> {
        val out = mutableListOf<String>()
        val keys = graph.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val node = graph.optJSONObject(k) ?: continue
            if (node.optString("class_type").isNotBlank() && node.optJSONObject("inputs") != null) {
                out += k
            }
        }
        // 统一自然序排序，避免 JVM/Android org.json 内部 Map 遍历顺序差异导致识别不确定
        out.sortWith { a, b -> compareNodeIds(a, b) }
        return out
    }

    private fun compareNodeIds(a: String, b: String): Int {
        val partsA = a.split(':')
        val partsB = b.split(':')
        val limit = minOf(partsA.size, partsB.size)
        for (i in 0 until limit) {
            val numA = partsA[i].toLongOrNull()
            val numB = partsB[i].toLongOrNull()
            val cmp = when {
                numA != null && numB != null -> numA.compareTo(numB)
                else -> partsA[i].compareTo(partsB[i])
            }
            if (cmp != 0) return cmp
        }
        return partsA.size.compareTo(partsB.size)
    }

    private fun orderedKeys(obj: JSONObject): List<String> {
        val out = mutableListOf<String>()
        val keys = obj.keys()
        while (keys.hasNext()) out += keys.next()
        out.sort()
        return out
    }

    private fun isSamplerClass(classType: String): Boolean {
        if (classType in SAMPLER_CLASS_TYPES) return true
        return classType.contains("KSampler", ignoreCase = true) ||
            classType.contains("SamplerCustom", ignoreCase = true)
    }

    private fun extractLinkedNodeId(value: Any?): String? {
        val arr = value as? JSONArray ?: return null
        if (arr.length() < 2) return null
        val rawId = arr.opt(0) ?: return null
        if (rawId === JSONObject.NULL) return null
        val idStr = rawId.toString().trim()
        return idStr.takeIf { it.isNotEmpty() }
    }

    private fun isScalarNumericOrToken(value: Any?): Boolean =
        value is Number || (value is String && ComfyUiPlaceholderRole.fromExactToken(value) != null)

    private fun isScalarString(value: Any?): Boolean = value is String

    private fun detectSeedBinding(
        nodeIds: List<String>,
        samplerIds: List<String>,
        nodes: Map<String, JSONObject>,
    ): Pair<String, String>? {
        for (samplerId in samplerIds) {
            val sampler = nodes[samplerId] ?: continue
            val classType = sampler.optString("class_type")
            val inputs = sampler.optJSONObject("inputs") ?: continue

            // SamplerCustomAdvanced / SamplerCustom: 沿 inputs.noise 反查上游 RandomNoise.noise_seed
            if (inputs.has("noise")) {
                val noiseUpstream = extractLinkedNodeId(inputs.opt("noise"))
                if (noiseUpstream != null) {
                    traceUpstreamSeed(noiseUpstream, nodes, LinkedHashSet(), 0)?.let { return it }
                }
            }

            // KSamplerAdvanced -> noise_seed; KSampler -> seed
            val preferredKeys = if (classType.contains("Advanced", ignoreCase = true)) {
                listOf("noise_seed", "seed")
            } else {
                listOf("seed", "noise_seed")
            }
            for (key in preferredKeys) {
                if (!inputs.has(key)) continue
                val raw = inputs.opt(key)
                if (isScalarNumericOrToken(raw)) return samplerId to key
                val linked = extractLinkedNodeId(raw)
                if (linked != null) {
                    traceUpstreamSeed(linked, nodes, LinkedHashSet(), 0)?.let { return it }
                }
            }
        }

        // 兜底：独立 RandomNoise 节点
        for (nodeId in nodeIds) {
            val node = nodes[nodeId] ?: continue
            val classType = node.optString("class_type")
            if (classType == "RandomNoise" || classType.contains("Noise", ignoreCase = true)) {
                val inputs = node.optJSONObject("inputs") ?: continue
                for (key in SEED_KEYS) {
                    val raw = inputs.opt(key)
                    if (isScalarNumericOrToken(raw)) return nodeId to key
                }
            }
        }
        return null
    }

    private fun traceUpstreamSeed(
        nodeId: String,
        nodes: Map<String, JSONObject>,
        visited: MutableSet<String>,
        depth: Int,
    ): Pair<String, String>? {
        if (depth > MAX_TRAVERSAL_DEPTH || !visited.add(nodeId)) return null
        val node = nodes[nodeId] ?: return null
        val inputs = node.optJSONObject("inputs") ?: return null
        val candidateKeys = listOf("noise_seed", "seed", "value", "int", "number")
        for (key in candidateKeys) {
            if (!inputs.has(key)) continue
            val raw = inputs.opt(key)
            if (isScalarNumericOrToken(raw)) return nodeId to key
            val upstream = extractLinkedNodeId(raw)
            if (upstream != null) {
                traceUpstreamSeed(upstream, nodes, visited, depth + 1)?.let { return it }
            }
        }
        // 穿透 noise / seed 封装节点
        for (key in listOf("noise", "input")) {
            val upstream = extractLinkedNodeId(inputs.opt(key)) ?: continue
            traceUpstreamSeed(upstream, nodes, visited, depth + 1)?.let { return it }
        }
        return null
    }

    private fun detectPromptBindings(
        nodeIds: List<String>,
        samplerIds: List<String>,
        nodes: Map<String, JSONObject>,
    ): Map<ComfyUiPlaceholderRole, Pair<String, String>> {
        val result = LinkedHashMap<ComfyUiPlaceholderRole, Pair<String, String>>()

        for (samplerId in samplerIds) {
            val inputs = nodes[samplerId]?.optJSONObject("inputs") ?: continue
            // 直接 positive / negative 链路
            if (ComfyUiPlaceholderRole.PROMPT !in result) {
                extractLinkedNodeId(inputs.opt("positive"))?.let { upId ->
                    traceUpstreamText(upId, nodes, LinkedHashSet(), 0)?.let {
                        result[ComfyUiPlaceholderRole.PROMPT] = it
                    }
                }
            }
            if (ComfyUiPlaceholderRole.NEGATIVE !in result) {
                extractLinkedNodeId(inputs.opt("negative"))?.let { upId ->
                    traceUpstreamText(upId, nodes, LinkedHashSet(), 0)?.let {
                        if (it != result[ComfyUiPlaceholderRole.PROMPT]) {
                            result[ComfyUiPlaceholderRole.NEGATIVE] = it
                        }
                    }
                }
            }
            // SamplerCustomAdvanced -> guider -> CFGGuider / DualCFGGuider / BasicGuider
            extractLinkedNodeId(inputs.opt("guider"))?.let { guiderId ->
                val guiderInputs = nodes[guiderId]?.optJSONObject("inputs")
                if (guiderInputs != null) {
                    if (ComfyUiPlaceholderRole.PROMPT !in result) {
                        val posUp = extractLinkedNodeId(guiderInputs.opt("positive"))
                            ?: extractLinkedNodeId(guiderInputs.opt("conditioning"))
                            ?: extractLinkedNodeId(guiderInputs.opt("cond1"))
                        if (posUp != null) {
                            traceUpstreamText(posUp, nodes, LinkedHashSet(), 0)?.let {
                                result[ComfyUiPlaceholderRole.PROMPT] = it
                            }
                        }
                    }
                    if (ComfyUiPlaceholderRole.NEGATIVE !in result) {
                        val negUp = extractLinkedNodeId(guiderInputs.opt("negative"))
                            ?: extractLinkedNodeId(guiderInputs.opt("cond2"))
                        if (negUp != null) {
                            traceUpstreamText(negUp, nodes, LinkedHashSet(), 0)?.let {
                                if (it != result[ComfyUiPlaceholderRole.PROMPT]) {
                                    result[ComfyUiPlaceholderRole.NEGATIVE] = it
                                }
                            }
                        }
                    }
                }
            }
        }

        // 兜底：直接扫描文本编码节点
        if (ComfyUiPlaceholderRole.PROMPT !in result || ComfyUiPlaceholderRole.NEGATIVE !in result) {
            val textNodes = mutableListOf<Triple<String, String, String>>() // nodeId, inputKey, titleLower
            for (nodeId in nodeIds) {
                val node = nodes[nodeId] ?: continue
                val cls = node.optString("class_type")
                if (!isTextEncodeClass(cls)) continue
                val inputs = node.optJSONObject("inputs") ?: continue
                val key = TEXT_ENCODE_KEYS.firstOrNull { isScalarString(inputs.opt(it)) } ?: continue
                val titleLower = extractNodeTitle(node, cls).lowercase()
                textNodes += Triple(nodeId, key, titleLower)
            }
            if (ComfyUiPlaceholderRole.PROMPT !in result) {
                val pos = textNodes.firstOrNull { (_, _, title) ->
                    title.contains("positive") || title.contains("正向") || title.contains("正面")
                } ?: textNodes.firstOrNull { (id, key, title) ->
                    !(title.contains("negative") || title.contains("负向") || title.contains("负面")) &&
                        (id to key) != result[ComfyUiPlaceholderRole.NEGATIVE]
                } ?: textNodes.firstOrNull()
                if (pos != null) {
                    result[ComfyUiPlaceholderRole.PROMPT] = pos.first to pos.second
                }
            }
            if (ComfyUiPlaceholderRole.NEGATIVE !in result) {
                val neg = textNodes.firstOrNull { (id, key, title) ->
                    (id to key) != result[ComfyUiPlaceholderRole.PROMPT] &&
                        (title.contains("negative") || title.contains("负向") || title.contains("负面"))
                } ?: textNodes.firstOrNull { (id, key, _) ->
                    (id to key) != result[ComfyUiPlaceholderRole.PROMPT]
                }
                if (neg != null) {
                    result[ComfyUiPlaceholderRole.NEGATIVE] = neg.first to neg.second
                }
            }
        }
        return result
    }

    private fun traceUpstreamText(
        nodeId: String,
        nodes: Map<String, JSONObject>,
        visited: MutableSet<String>,
        depth: Int,
    ): Pair<String, String>? {
        if (depth > MAX_TRAVERSAL_DEPTH || !visited.add(nodeId)) return null
        val node = nodes[nodeId] ?: return null
        val classType = node.optString("class_type")
        val inputs = node.optJSONObject("inputs") ?: return null

        // 若本节点包含文本输入字段（标量或链接到上游字符串节点）
        if (isTextEncodeClass(classType) || classType.contains("String", ignoreCase = true) ||
            classType.contains("Primitive", ignoreCase = true)
        ) {
            for (key in TEXT_ENCODE_KEYS) {
                if (!inputs.has(key)) continue
                val raw = inputs.opt(key)
                if (isScalarString(raw)) return nodeId to key
                val up = extractLinkedNodeId(raw)
                if (up != null) {
                    traceUpstreamText(up, nodes, visited, depth + 1)?.let { return it }
                }
            }
        }

        // 穿透中间 conditioning / guidance 节点
        for (key in CONDITIONING_PASSTHROUGH_KEYS) {
            val up = extractLinkedNodeId(inputs.opt(key)) ?: continue
            traceUpstreamText(up, nodes, visited, depth + 1)?.let { return it }
        }
        return null
    }

    private fun isTextEncodeClass(classType: String): Boolean {
        val lower = classType.lowercase()
        return lower.contains("cliptextencode") ||
            lower.contains("textencode") ||
            lower.contains("prompt")
    }

    private fun detectLatentSizeBindings(
        nodeIds: List<String>,
        samplerIds: List<String>,
        nodes: Map<String, JSONObject>,
    ): Map<ComfyUiPlaceholderRole, Pair<String, String>> {
        val result = LinkedHashMap<ComfyUiPlaceholderRole, Pair<String, String>>()

        fun collectFromNode(nodeId: String): Boolean {
            val inputs = nodes[nodeId]?.optJSONObject("inputs") ?: return false
            val hasW = isScalarNumericOrToken(inputs.opt("width"))
            val hasH = isScalarNumericOrToken(inputs.opt("height"))
            if (!hasW && !hasH) return false
            if (hasW) result.putIfAbsent(ComfyUiPlaceholderRole.WIDTH, nodeId to "width")
            if (hasH) result.putIfAbsent(ComfyUiPlaceholderRole.HEIGHT, nodeId to "height")
            if (isScalarNumericOrToken(inputs.opt("batch_size"))) {
                result.putIfAbsent(ComfyUiPlaceholderRole.BATCH, nodeId to "batch_size")
            }
            return true
        }

        for (samplerId in samplerIds) {
            val inputs = nodes[samplerId]?.optJSONObject("inputs") ?: continue
            val latentUp = extractLinkedNodeId(inputs.opt("latent_image"))
                ?: extractLinkedNodeId(inputs.opt("latent"))
            if (latentUp != null) {
                if (traceUpstreamLatent(latentUp, nodes, LinkedHashSet(), 0, ::collectFromNode)) {
                    return result
                }
            }
        }

        for (nodeId in nodeIds) {
            val cls = nodes[nodeId]?.optString("class_type").orEmpty()
            if (cls.contains("Empty", ignoreCase = true) && cls.contains("Latent", ignoreCase = true)) {
                if (collectFromNode(nodeId)) return result
            }
        }
        return result
    }

    private fun traceUpstreamLatent(
        nodeId: String,
        nodes: Map<String, JSONObject>,
        visited: MutableSet<String>,
        depth: Int,
        collector: (String) -> Boolean,
    ): Boolean {
        if (depth > MAX_TRAVERSAL_DEPTH || !visited.add(nodeId)) return false
        val node = nodes[nodeId] ?: return false
        val cls = node.optString("class_type")
        if ((cls.contains("Latent", ignoreCase = true) || cls.contains("Size", ignoreCase = true)) &&
            collector(nodeId)
        ) {
            return true
        }
        val inputs = node.optJSONObject("inputs") ?: return false
        for (key in listOf("samples", "latent", "latent_image", "pixels")) {
            val up = extractLinkedNodeId(inputs.opt(key)) ?: continue
            if (traceUpstreamLatent(up, nodes, visited, depth + 1, collector)) return true
        }
        return false
    }

    private fun detectLoadImageBindings(
        nodeIds: List<String>,
        nodes: Map<String, JSONObject>,
        usedRoles: Set<ComfyUiPlaceholderRole>,
    ): List<Pair<ComfyUiPlaceholderRole, Pair<String, String>>> {
        val availableSlots = ComfyUiPlaceholderRole.IMAGE_ROLES.filterNot { it in usedRoles }
        if (availableSlots.isEmpty()) return emptyList()
        val found = mutableListOf<Pair<ComfyUiPlaceholderRole, Pair<String, String>>>()
        var slotIdx = 0
        for (nodeId in nodeIds) {
            if (slotIdx >= availableSlots.size) break
            val node = nodes[nodeId] ?: continue
            val cls = node.optString("class_type")
            if (cls != "LoadImage" && cls != "LoadImageOutput") continue
            val inputs = node.optJSONObject("inputs") ?: continue
            val raw = inputs.opt("image")
            if (raw !is String) continue
            if (ComfyUiPlaceholderRole.fromExactToken(raw)?.isImageRole == true) continue
            found += availableSlots[slotIdx++] to (nodeId to "image")
        }
        return found
    }

    private fun isCandidateEditableField(classType: String, inputKey: String, rawValue: Any): Boolean {
        val keyLower = inputKey.lowercase()
        if (keyLower in setOf(
                "text", "prompt", "text_g", "text_l", "clip_l", "t5xxl",
                "seed", "noise_seed", "width", "height", "batch_size", "image",
            )
        ) {
            return true
        }
        if (classType.contains("Primitive", ignoreCase = true) && (rawValue is String || rawValue is Number)) {
            return true
        }
        return false
    }

    private fun extractNodeTitle(node: JSONObject, fallbackClassType: String): String {
        val metaTitle = node.optJSONObject("_meta")?.optString("title")?.trim().orEmpty()
        return metaTitle.ifEmpty { fallbackClassType }
    }

    private fun serializeOriginalValue(rawValue: Any?): Pair<String, String> = when (rawValue) {
        null, JSONObject.NULL -> "" to ComfyUiFieldBinding.VALUE_TYPE_NULL
        is Boolean -> rawValue.toString() to ComfyUiFieldBinding.VALUE_TYPE_BOOLEAN
        is Int, is Long -> rawValue.toString() to ComfyUiFieldBinding.VALUE_TYPE_LONG
        is Number -> rawValue.toString() to ComfyUiFieldBinding.VALUE_TYPE_DOUBLE
        else -> truncateUtf8(rawValue.toString(), ComfyUiImageConfig.MAX_ORIGINAL_VALUE_BYTES) to
            ComfyUiFieldBinding.VALUE_TYPE_STRING
    }

    private fun restoreOriginalValue(originalValue: String, valueType: String): Any = when (valueType) {
        ComfyUiFieldBinding.VALUE_TYPE_LONG -> originalValue.toLongOrNull() ?: originalValue
        ComfyUiFieldBinding.VALUE_TYPE_DOUBLE -> originalValue.toDoubleOrNull() ?: originalValue
        ComfyUiFieldBinding.VALUE_TYPE_BOOLEAN -> originalValue.toBooleanStrictOrNull() ?: originalValue
        ComfyUiFieldBinding.VALUE_TYPE_NULL -> JSONObject.NULL
        else -> originalValue
    }

    private fun buildValuePreview(rawValue: Any?): String {
        val text = when (rawValue) {
            null, JSONObject.NULL -> "null"
            else -> rawValue.toString().replace(Regex("[\\r\\n\\t]+"), " ").trim()
        }
        return if (text.length > 64) text.take(64) + "…" else text
    }

    internal fun truncateUtf8(text: String, maxBytes: Int): String {
        if (maxBytes <= 0) return ""
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return text
        var end = maxBytes
        // 回退 UTF-8 续字节 (10xxxxxx) 防止截断多字节字符
        while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) {
            end--
        }
        return String(bytes, 0, end, Charsets.UTF_8)
    }
}
