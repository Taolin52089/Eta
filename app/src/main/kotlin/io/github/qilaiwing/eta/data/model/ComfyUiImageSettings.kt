package io.github.qilaiwing.eta.data.model

import kotlinx.serialization.Serializable

@Serializable
internal enum class ComfyUiAuthMode {
    NONE,
    BEARER,
    BASIC,
}

@Serializable
internal enum class ComfyUiSeedMode {
    RANDOM,
    FIXED,
}

@Serializable
internal enum class ComfyUiPlaceholderRole(val token: String) {
    PROMPT("__ETA_PROMPT__"),
    NEGATIVE("__ETA_NEGATIVE__"),
    SEED("__ETA_SEED__"),
    WIDTH("__ETA_WIDTH__"),
    HEIGHT("__ETA_HEIGHT__"),
    BATCH("__ETA_BATCH__"),
    IMAGE_1("__ETA_IMAGE__"),
    IMAGE_2("__ETA_IMAGE_2__"),
    IMAGE_3("__ETA_IMAGE_3__"),
    IMAGE_4("__ETA_IMAGE_4__");

    val isImageRole: Boolean
        get() = this == IMAGE_1 || this == IMAGE_2 || this == IMAGE_3 || this == IMAGE_4

    val isNumericRole: Boolean
        get() = this == SEED || this == WIDTH || this == HEIGHT || this == BATCH

    val isTextRole: Boolean
        get() = this == PROMPT || this == NEGATIVE

    companion object {
        val IMAGE_ROLES: List<ComfyUiPlaceholderRole> = listOf(IMAGE_1, IMAGE_2, IMAGE_3, IMAGE_4)

        fun fromExactToken(value: String): ComfyUiPlaceholderRole? =
            entries.firstOrNull { it.token == value }
    }
}

/**
 * 节点输入与占位符的绑定记录。
 *
 * [nodeId] 严格按字符串存储，完整兼容 ComfyUI 子图节点 ID（例如 `"6005:5996"`）。
 * [originalValue] 保留原始值（≤ 4 KiB），用于解绑还原与默认负向词回退。
 */
@Serializable
internal data class ComfyUiFieldBinding(
    val nodeId: String,
    val inputKey: String,
    val role: ComfyUiPlaceholderRole,
    val classType: String = "",
    val nodeTitle: String = "",
    val originalValue: String = "",
    val originalValueType: String = VALUE_TYPE_STRING,
) {
    companion object {
        const val VALUE_TYPE_STRING = "string"
        const val VALUE_TYPE_LONG = "long"
        const val VALUE_TYPE_DOUBLE = "double"
        const val VALUE_TYPE_BOOLEAN = "boolean"
        const val VALUE_TYPE_NULL = "null"
    }
}

@Serializable
internal data class ComfyUiWorkflowTemplate(
    val taggedWorkflowJson: String = "",
    val bindings: List<ComfyUiFieldBinding> = emptyList(),
    val sourceName: String = "",
    val updatedAt: Long = 0L,
) {
    val isConfigured: Boolean
        get() = taggedWorkflowJson.isNotBlank()
}

@Serializable
internal data class ComfyUiWorkflowProfile(
    val id: String = DEFAULT_PROFILE_ID,
    val name: String = DEFAULT_PROFILE_NAME,
    val txt2img: ComfyUiWorkflowTemplate = ComfyUiWorkflowTemplate(),
    val img2img: ComfyUiWorkflowTemplate = ComfyUiWorkflowTemplate(),
    val seedMode: ComfyUiSeedMode = ComfyUiSeedMode.RANDOM,
    val fixedSeed: Long = DEFAULT_FIXED_SEED,
    val defaultNegativePrompt: String = "",
    val defaultAspectRatio: ImageGenAspectRatio = ImageGenAspectRatio.AUTO,
    val defaultResolution: ImageGenResolution = ImageGenResolution.R_1K,
    val customWidth: Int = 0,
    val customHeight: Int = 0,
    val followWorkflowSize: Boolean = false,
) {
    val hasCustomResolution: Boolean
        get() = customWidth > 0 && customHeight > 0

    fun normalized(): ComfyUiWorkflowProfile {
        val (normW, normH) = normalizeCustomDimensions(customWidth, customHeight)
        val normSeed = fixedSeed.coerceIn(0L, MAX_SAFE_SEED)
        val normFollow = if (normW > 0 && normH > 0) false else followWorkflowSize
        return if (normW == customWidth &&
            normH == customHeight &&
            normSeed == fixedSeed &&
            normFollow == followWorkflowSize
        ) {
            this
        } else {
            copy(
                fixedSeed = normSeed,
                customWidth = normW,
                customHeight = normH,
                followWorkflowSize = normFollow,
            )
        }
    }

    companion object {
        const val DEFAULT_PROFILE_ID = "default"
        const val DEFAULT_PROFILE_NAME = "ComfyUI"
        const val DEFAULT_FIXED_SEED = 42L
        const val MIN_CUSTOM_DIMENSION = 64
        const val MAX_CUSTOM_DIMENSION = 4096
        const val DIMENSION_STEP = 8
        const val DEFAULT_CUSTOM_DIMENSION = 1024
        const val MAX_CUSTOM_PIXELS: Long = 4096L * 4096L
        private const val MAX_SAFE_SEED: Long = (1L shl 53) - 1L

        /** 创建全新预设（默认启用「跟随工作流」尺寸模式，而反序列化缺省仍为 false 以兼容老配置）。 */
        fun newProfile(
            id: String = DEFAULT_PROFILE_ID,
            name: String = DEFAULT_PROFILE_NAME,
        ): ComfyUiWorkflowProfile = ComfyUiWorkflowProfile(
            id = id,
            name = name,
            followWorkflowSize = true,
        )

        /**
         * 校验自定义宽高：
         * - 仅当宽高同时 > 0 才视为启用，否则同时归零；
         * - 每边限制在 [MIN_CUSTOM_DIMENSION]..[MAX_CUSTOM_DIMENSION] 并按 8 的倍数对齐；
         * - 若像素总数超出 [maxPixels]，按比例缩放到上限内并重新按 8 的倍数向下对齐。
         */
        fun normalizeCustomDimensions(
            width: Int,
            height: Int,
            maxPixels: Long = MAX_CUSTOM_PIXELS,
        ): Pair<Int, Int> {
            if (width <= 0 || height <= 0) return 0 to 0
            var w = alignToStep(width.coerceIn(MIN_CUSTOM_DIMENSION, MAX_CUSTOM_DIMENSION))
            var h = alignToStep(height.coerceIn(MIN_CUSTOM_DIMENSION, MAX_CUSTOM_DIMENSION))
            if (maxPixels > 0L && w.toLong() * h.toLong() > maxPixels) {
                val scale = kotlin.math.sqrt(maxPixels.toDouble() / (w.toDouble() * h.toDouble()))
                w = floorToStep((w * scale).toInt()).coerceIn(MIN_CUSTOM_DIMENSION, MAX_CUSTOM_DIMENSION)
                h = floorToStep((h * scale).toInt()).coerceIn(MIN_CUSTOM_DIMENSION, MAX_CUSTOM_DIMENSION)
                while (w.toLong() * h.toLong() > maxPixels &&
                    (w > MIN_CUSTOM_DIMENSION || h > MIN_CUSTOM_DIMENSION)
                ) {
                    if (w >= h && w > MIN_CUSTOM_DIMENSION) {
                        w = (w - DIMENSION_STEP).coerceAtLeast(MIN_CUSTOM_DIMENSION)
                    } else if (h > MIN_CUSTOM_DIMENSION) {
                        h = (h - DIMENSION_STEP).coerceAtLeast(MIN_CUSTOM_DIMENSION)
                    } else {
                        break
                    }
                }
            }
            return w to h
        }

        private fun alignToStep(value: Int): Int =
            (((value + DIMENSION_STEP / 2) / DIMENSION_STEP) * DIMENSION_STEP)
                .coerceIn(MIN_CUSTOM_DIMENSION, MAX_CUSTOM_DIMENSION)

        private fun floorToStep(value: Int): Int =
            ((value / DIMENSION_STEP) * DIMENSION_STEP)
                .coerceIn(MIN_CUSTOM_DIMENSION, MAX_CUSTOM_DIMENSION)
    }
}

@Serializable
internal data class ComfyUiImageConfig(
    val baseUrl: String = "",
    val authMode: ComfyUiAuthMode = ComfyUiAuthMode.NONE,
    val basicUsername: String = "",
    val timeoutSeconds: Int = DEFAULT_TIMEOUT_SECONDS,
    val activeProfileId: String = ComfyUiWorkflowProfile.DEFAULT_PROFILE_ID,
    val profiles: List<ComfyUiWorkflowProfile> = listOf(ComfyUiWorkflowProfile.newProfile()),
    // 向后兼容旧版顶层参数：读取后自动回退迁移至当前预设，保存时自动清零
    val defaultNegativePrompt: String? = null,
    val seedMode: ComfyUiSeedMode? = null,
    val fixedSeed: Long? = null,
    val txt2img: ComfyUiWorkflowTemplate? = null,
    val img2img: ComfyUiWorkflowTemplate? = null,
) {
    /**
     * 规范化预设列表并完成旧版顶层字段向当前预设的兼容迁移：
     * - 保证至少存在 1 个预设且 `activeProfileId` 有效；
     * - 仅当目标预设对应字段为空或仍为默认值时，才回退使用旧版顶层字段，绝不覆盖已在预设中配置的值。
     */
    fun normalized(): ComfyUiImageConfig {
        val structural = normalizedStructureOnly()
        return structural.copy(
            timeoutSeconds = structural.timeoutSeconds.coerceIn(MIN_TIMEOUT_SECONDS, MAX_TIMEOUT_SECONDS),
            profiles = structural.profiles.map { it.normalized() },
        )
    }

    /** 仅规范化预设结构与旧版顶层兼容字段，不提前裁剪草稿编辑中的自定义分辨率输入。 */
    fun normalizedStructureOnly(): ComfyUiImageConfig {
        val deduped = LinkedHashMap<String, ComfyUiWorkflowProfile>()
        profiles.forEach { profile ->
            val key = profile.id.trim().ifEmpty { ComfyUiWorkflowProfile.DEFAULT_PROFILE_ID }
            if (key !in deduped) {
                deduped[key] = if (profile.id == key) profile else profile.copy(id = key)
            }
        }
        val baseList = deduped.values.toList().ifEmpty { listOf(ComfyUiWorkflowProfile.newProfile()) }
        val resolvedActiveId = baseList.firstOrNull { it.id == activeProfileId }?.id ?: baseList.first().id

        val hasLegacy = !defaultNegativePrompt.isNullOrBlank() ||
            seedMode != null ||
            fixedSeed != null ||
            txt2img?.isConfigured == true ||
            img2img?.isConfigured == true

        val migratedList = if (!hasLegacy) {
            baseList
        } else {
            baseList.map { profile ->
                if (profile.id != resolvedActiveId) {
                    profile
                } else {
                    profile.copy(
                        txt2img = if (!profile.txt2img.isConfigured && txt2img?.isConfigured == true) {
                            txt2img
                        } else {
                            profile.txt2img
                        },
                        img2img = if (!profile.img2img.isConfigured && img2img?.isConfigured == true) {
                            img2img
                        } else {
                            profile.img2img
                        },
                        defaultNegativePrompt = if (
                            profile.defaultNegativePrompt.isBlank() && !defaultNegativePrompt.isNullOrBlank()
                        ) {
                            defaultNegativePrompt
                        } else {
                            profile.defaultNegativePrompt
                        },
                        seedMode = if (
                            profile.seedMode == ComfyUiSeedMode.RANDOM &&
                            seedMode != null &&
                            seedMode != ComfyUiSeedMode.RANDOM
                        ) {
                            seedMode
                        } else {
                            profile.seedMode
                        },
                        fixedSeed = if (
                            profile.fixedSeed == ComfyUiWorkflowProfile.DEFAULT_FIXED_SEED &&
                            fixedSeed != null
                        ) {
                            fixedSeed.coerceIn(0L, MAX_SAFE_SEED)
                        } else {
                            profile.fixedSeed
                        },
                    )
                }
            }
        }

        return copy(
            activeProfileId = resolvedActiveId,
            profiles = migratedList,
            defaultNegativePrompt = null,
            seedMode = null,
            fixedSeed = null,
            txt2img = null,
            img2img = null,
        )
    }

    fun effectiveProfiles(): List<ComfyUiWorkflowProfile> = normalizedStructureOnly().profiles

    fun activeProfile(): ComfyUiWorkflowProfile {
        val norm = normalizedStructureOnly()
        return norm.profiles.firstOrNull { it.id == norm.activeProfileId } ?: norm.profiles.first()
    }

    fun updateActiveProfile(
        transform: (ComfyUiWorkflowProfile) -> ComfyUiWorkflowProfile,
    ): ComfyUiImageConfig {
        val norm = normalizedStructureOnly()
        val updated = norm.profiles.map { profile ->
            if (profile.id == norm.activeProfileId) transform(profile) else profile
        }
        return norm.copy(profiles = updated)
    }

    fun selectProfile(profileId: String): ComfyUiImageConfig {
        val norm = normalized()
        if (norm.profiles.none { it.id == profileId }) return norm
        return norm.copy(activeProfileId = profileId)
    }

    fun createProfile(
        name: String,
        id: String = nextProfileId(normalized().profiles),
    ): ComfyUiImageConfig {
        val norm = normalized()
        val existingIds = norm.profiles.map { it.id }.toSet()
        val uniqueId = if (id.isNotBlank() && id !in existingIds) id else nextProfileId(norm.profiles)
        val cleanName = name.trim().ifEmpty { ComfyUiWorkflowProfile.DEFAULT_PROFILE_NAME }
        val newProfile = ComfyUiWorkflowProfile.newProfile(id = uniqueId, name = cleanName)
        return norm.copy(
            activeProfileId = uniqueId,
            profiles = norm.profiles + newProfile,
        )
    }

    fun deleteProfile(profileId: String): ComfyUiImageConfig {
        val norm = normalized()
        if (norm.profiles.size <= 1) return norm
        val removeIndex = norm.profiles.indexOfFirst { it.id == profileId }
        if (removeIndex < 0) return norm
        val remaining = norm.profiles.filterIndexed { idx, _ -> idx != removeIndex }
        val nextActiveId = if (norm.activeProfileId == profileId) {
            remaining[removeIndex.coerceAtMost(remaining.lastIndex)].id
        } else {
            norm.activeProfileId
        }
        return norm.copy(
            activeProfileId = nextActiveId,
            profiles = remaining,
        )
    }

    fun clearActiveTxt2Img(): ComfyUiImageConfig =
        updateActiveProfile { it.copy(txt2img = ComfyUiWorkflowTemplate()) }

    fun clearActiveImg2Img(): ComfyUiImageConfig =
        updateActiveProfile { it.copy(img2img = ComfyUiWorkflowTemplate()) }

    fun nextDefaultProfileName(formatter: (Int) -> String): String {
        val existingNames = effectiveProfiles().map { it.name.trim() }.toSet()
        var index = (existingNames.size + 1).coerceAtLeast(2)
        while (formatter(index) in existingNames) {
            index++
        }
        return formatter(index)
    }

    companion object {
        const val DEFAULT_TIMEOUT_SECONDS = 900
        const val MIN_TIMEOUT_SECONDS = 30
        const val MAX_TIMEOUT_SECONDS = 3600
        const val MAX_WORKFLOW_BYTES = 128 * 1024
        const val MAX_ORIGINAL_VALUE_BYTES = 4 * 1024
        private const val MAX_SAFE_SEED: Long = (1L shl 53) - 1L

        private fun nextProfileId(existing: List<ComfyUiWorkflowProfile>): String {
            val used = existing.map { it.id }.toSet()
            var index = existing.size + 1
            while ("profile_$index" in used) {
                index++
            }
            return "profile_$index"
        }
    }
}
