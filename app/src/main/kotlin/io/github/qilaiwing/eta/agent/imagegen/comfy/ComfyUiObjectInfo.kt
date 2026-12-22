package io.github.qilaiwing.eta.agent.imagegen.comfy

import io.github.qilaiwing.eta.agent.imagegen.ImageGenException
import io.github.qilaiwing.eta.agent.imagegen.comfy.ComfyUiHttp.applyComfyAuth
import io.github.qilaiwing.eta.agent.runtime.AgentRunCancelledException
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import io.github.qilaiwing.eta.data.model.ComfyUiAuthMode
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

internal enum class ComfyUiInputKind {
    COMBO,
    INT,
    FLOAT,
    BOOLEAN,
    STRING,
}

internal data class ComfyUiInputSpec(
    val name: String,
    val kind: ComfyUiInputKind,
    val options: List<String> = emptyList(),
    val min: Double? = null,
    val max: Double? = null,
    val step: Double? = null,
    val multiline: Boolean = false,
    val tooltip: String = "",
)

internal data class ComfyUiNodeSpec(
    val classType: String,
    val displayName: String,
    val category: String = "",
    val inputs: Map<String, ComfyUiInputSpec> = emptyMap(),
)

internal data class ComfyUiObjectInfoFetchResult(
    val specs: Map<String, ComfyUiNodeSpec>,
    val unknownClassTypes: Set<String>,
    val online: Boolean,
    val fromCacheCount: Int = 0,
    val fetchedCount: Int = 0,
    val errorMessage: String? = null,
)

/**
 * ComfyUI 节点元数据按需查询器。
 *
 * 严格遵循：
 * - 仅按当前工作流去重后的 `class_type` 逐个请求 `GET /object_info/{class_type}`，绝不拉取全量 `/object_info` 或 `/models/{folder}`；
 * - 复用 [ComfyUiHttp] 的 URL 校验、凭据注入、禁用重定向客户端、8 MiB 有界读取与取消控制；
 * - 同时兼容 ComfyUI 旧版 COMBO (`[[options...], {...}]`) 与 V3 COMBO (`["COMBO", {"options": [...]}]`)，安全跳过 `COMFY_DYNAMICCOMBO_V3`；
 * - 模型路径原样保留（绝不做 `/`、`\` 归一化）；
 * - 进程内内存缓存按 `normalizedBaseUrl + authMode + username` 分桶，10 分钟 TTL，每桶上限 64 个 `class_type`。
 */
internal object ComfyUiObjectInfo {
    const val CACHE_TTL_MS: Long = 10L * 60L * 1000L
    const val MAX_CACHED_CLASS_TYPES: Int = 64

    private data class CacheBucketKey(
        val normalizedBaseUrl: String,
        val authMode: ComfyUiAuthMode,
        val username: String,
    )

    private data class CacheEntry(
        val spec: ComfyUiNodeSpec?,
        val isUnknown: Boolean,
        val cachedAtMs: Long,
    )

    private val cacheLock = Any()
    private val cacheByServer = HashMap<CacheBucketKey, LinkedHashMap<String, CacheEntry>>()

    internal fun clearCache() {
        synchronized(cacheLock) {
            cacheByServer.clear()
        }
    }

    /**
     * 按工作流中出现的 `class_type` 列表逐个拉取 `/object_info/{class_type}`。
     *
     * 当服务器不可达或鉴权失败时，不抛出异常，而是返回 `online = false` 与 `errorMessage`，
     * 供 UI 无缝降级为离线 JSON 标量编辑模式；仅在 [AgentRunCancelledException] 时向上传播取消信号。
     */
    fun fetchForClassTypes(
        rawBaseUrl: String,
        auth: ComfyUiAuthConfig,
        classTypes: Collection<String>,
        forceRefresh: Boolean = false,
        runController: AgentRunController? = null,
        client: OkHttpClient = ComfyUiHttp.httpClient,
        nowMs: Long = System.currentTimeMillis(),
    ): ComfyUiObjectInfoFetchResult {
        runController?.throwIfCancelled()
        val distinctTypes = classTypes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (distinctTypes.isEmpty()) {
            return ComfyUiObjectInfoFetchResult(
                specs = emptyMap(),
                unknownClassTypes = emptySet(),
                online = true,
            )
        }

        val (normalizedBaseUrl, urlErr) = ComfyUiHttp.validateAndNormalizeBaseUrl(rawBaseUrl)
        if (normalizedBaseUrl == null) {
            return ComfyUiObjectInfoFetchResult(
                specs = emptyMap(),
                unknownClassTypes = emptySet(),
                online = false,
                errorMessage = urlErr,
            )
        }
        val baseHttpUrl = normalizedBaseUrl.toHttpUrlOrNull()
            ?: return ComfyUiObjectInfoFetchResult(
                specs = emptyMap(),
                unknownClassTypes = emptySet(),
                online = false,
                errorMessage = urlErr,
            )

        val bucketKey = CacheBucketKey(
            normalizedBaseUrl = normalizedBaseUrl,
            authMode = auth.mode,
            username = if (auth.mode == ComfyUiAuthMode.BASIC) auth.username.trim() else "",
        )

        val specs = LinkedHashMap<String, ComfyUiNodeSpec>()
        val unknown = LinkedHashSet<String>()
        val toFetch = mutableListOf<String>()
        var fromCacheCount = 0

        if (!forceRefresh) {
            for (classType in distinctTypes) {
                val cached = readCacheEntry(bucketKey, classType, nowMs)
                if (cached != null) {
                    fromCacheCount++
                    if (cached.isUnknown || cached.spec == null) {
                        unknown += classType
                    } else {
                        specs[classType] = cached.spec
                    }
                } else {
                    toFetch += classType
                }
            }
        } else {
            toFetch += distinctTypes
        }

        var fetchedCount = 0
        var online = true
        var errorMessage: String? = null

        for (classType in toFetch) {
            runController?.throwIfCancelled()
            val requestUrl = baseHttpUrl.newBuilder()
                .addPathSegment("object_info")
                .addPathSegment(classType)
                .build()
            val request = Request.Builder()
                .url(requestUrl)
                .applyComfyAuth(auth)
                .get()
                .build()
            try {
                val rawJson = ComfyUiHttp.executeJsonRequest(request, runController, client)
                val parsed = parseNodeSpec(classType, rawJson)
                fetchedCount++
                if (parsed == null) {
                    unknown += classType
                    writeCacheEntry(bucketKey, classType, CacheEntry(spec = null, isUnknown = true, cachedAtMs = nowMs))
                } else {
                    specs[classType] = parsed
                    writeCacheEntry(bucketKey, classType, CacheEntry(spec = parsed, isUnknown = false, cachedAtMs = nowMs))
                }
            } catch (cancelled: AgentRunCancelledException) {
                throw cancelled
            } catch (e: ImageGenException) {
                if (e.httpCode == 404) {
                    fetchedCount++
                    unknown += classType
                    writeCacheEntry(bucketKey, classType, CacheEntry(spec = null, isUnknown = true, cachedAtMs = nowMs))
                } else {
                    online = false
                    errorMessage = e.message
                    break
                }
            }
        }

        return ComfyUiObjectInfoFetchResult(
            specs = specs,
            unknownClassTypes = unknown,
            online = online,
            fromCacheCount = fromCacheCount,
            fetchedCount = fetchedCount,
            errorMessage = errorMessage,
        )
    }

    /**
     * 解析单个 `GET /object_info/{class_type}` 返回的 JSON。
     * HTTP 200 `{}` 或不包含目标 `class_type` 时返回 `null`（视作未安装/未知节点）。
     */
    internal fun parseNodeSpec(classType: String, rawJson: String): ComfyUiNodeSpec? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        if (root.length() == 0) return null
        val nodeObj = root.optJSONObject(classType) ?: return null
        val displayName = nodeObj.optString("display_name").trim()
            .ifEmpty { nodeObj.optString("name").trim() }
            .ifEmpty { classType }
        val category = nodeObj.optString("category").trim()
        val inputSection = nodeObj.optJSONObject("input")
        val inputs = LinkedHashMap<String, ComfyUiInputSpec>()
        if (inputSection != null) {
            parseInputGroup(inputSection.optJSONObject("required"), inputs)
            parseInputGroup(inputSection.optJSONObject("optional"), inputs)
        }
        return ComfyUiNodeSpec(
            classType = classType,
            displayName = displayName,
            category = category,
            inputs = inputs,
        )
    }

    private fun parseInputGroup(
        group: JSONObject?,
        out: MutableMap<String, ComfyUiInputSpec>,
    ) {
        if (group == null) return
        val keys = group.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            val def = group.optJSONArray(name) ?: continue
            val spec = parseSingleInputDef(name, def) ?: continue
            out[name] = spec
        }
    }

    private fun parseSingleInputDef(name: String, def: JSONArray): ComfyUiInputSpec? {
        if (def.length() == 0) return null
        val first = def.opt(0) ?: return null
        val config = def.optJSONObject(1)
        val tooltip = config?.optString("tooltip")?.trim().orEmpty()

        // 1. Legacy COMBO: [[opt1, opt2, ...], {default, ...}]
        if (first is JSONArray) {
            val options = extractComboOptions(first) ?: return null
            return ComfyUiInputSpec(
                name = name,
                kind = ComfyUiInputKind.COMBO,
                options = options,
                tooltip = tooltip,
            )
        }

        // 2. Typed input: ["COMBO" | "INT" | "FLOAT" | "BOOLEAN" | "STRING", {...}]
        val typeName = (first as? String)?.trim() ?: return null
        return when (typeName) {
            "COMFY_DYNAMICCOMBO_V3" -> null
            "COMBO" -> {
                val optionsArray = config?.optJSONArray("options") ?: return null
                val options = extractComboOptions(optionsArray) ?: return null
                ComfyUiInputSpec(
                    name = name,
                    kind = ComfyUiInputKind.COMBO,
                    options = options,
                    tooltip = tooltip,
                )
            }
            "INT" -> ComfyUiInputSpec(
                name = name,
                kind = ComfyUiInputKind.INT,
                min = optFiniteDouble(config, "min"),
                max = optFiniteDouble(config, "max"),
                step = optFiniteDouble(config, "step"),
                tooltip = tooltip,
            )
            "FLOAT" -> ComfyUiInputSpec(
                name = name,
                kind = ComfyUiInputKind.FLOAT,
                min = optFiniteDouble(config, "min"),
                max = optFiniteDouble(config, "max"),
                step = optFiniteDouble(config, "step"),
                tooltip = tooltip,
            )
            "BOOLEAN" -> ComfyUiInputSpec(
                name = name,
                kind = ComfyUiInputKind.BOOLEAN,
                tooltip = tooltip,
            )
            "STRING" -> ComfyUiInputSpec(
                name = name,
                kind = ComfyUiInputKind.STRING,
                multiline = config?.optBoolean("multiline", false) == true,
                tooltip = tooltip,
            )
            else -> null
        }
    }

    /**
     * 提取 COMBO 选项列表：
     * - 遇到对象数组（如 `COMFY_DYNAMICCOMBO_V3` 或结构化选项）直接返回 `null` 安全跳过；
     * - 非字符串标量（如数值、布尔）转为字符串；
     * - 字符串原样保留，绝不做路径分隔符归一化。
     */
    private fun extractComboOptions(array: JSONArray): List<String>? {
        val result = ArrayList<String>(array.length())
        for (i in 0 until array.length()) {
            val item = array.opt(i) ?: continue
            if (item == JSONObject.NULL) continue
            if (item is JSONObject || item is JSONArray) {
                return null
            }
            result += when (item) {
                is String -> item
                else -> item.toString()
            }
        }
        return result
    }

    private fun optFiniteDouble(obj: JSONObject?, key: String): Double? {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return null
        val raw = obj.opt(key) ?: return null
        val num = when (raw) {
            is Number -> raw.toDouble()
            is String -> raw.trim().toDoubleOrNull()
            else -> null
        } ?: return null
        return num.takeIf { it.isFinite() }
    }

    private fun readCacheEntry(
        bucketKey: CacheBucketKey,
        classType: String,
        nowMs: Long,
    ): CacheEntry? = synchronized(cacheLock) {
        val bucket = cacheByServer[bucketKey] ?: return null
        val entry = bucket[classType] ?: return null
        if (nowMs - entry.cachedAtMs >= CACHE_TTL_MS || nowMs < entry.cachedAtMs) {
            bucket.remove(classType)
            return null
        }
        entry
    }

    private fun writeCacheEntry(
        bucketKey: CacheBucketKey,
        classType: String,
        entry: CacheEntry,
    ) {
        synchronized(cacheLock) {
            val bucket = cacheByServer.getOrPut(bucketKey) {
                object : LinkedHashMap<String, CacheEntry>(MAX_CACHED_CLASS_TYPES + 1, 0.75f, true) {
                    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
                        size > MAX_CACHED_CLASS_TYPES
                }
            }
            bucket[classType] = entry
        }
    }
}
