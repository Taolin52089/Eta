package io.github.qilaiwing.eta.agent.imagegen

import android.content.Context
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import io.github.qilaiwing.eta.data.db.EtaDatabase
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONArray

/**
 * `generate_image` 专用的参考图解析器：
 * 严格按当前会话可见历史解析授权用户附件、受管生成资产（按资产 ID 验证 canonical path）或公共相册图片，
 * 统一处理隐私/路径校验逻辑。
 */
internal class ImageGenReferenceResolver(
    context: Context,
    private val conversationId: String?,
    private val sessionKey: String,
    private val currentTurnUserImages: () -> List<AgentModelClient.ModelImage>,
    private val runController: AgentRunController,
) {
    private val appContext = context.applicationContext

    fun resolve(
        array: JSONArray?,
        supportsEdit: Boolean,
        maxReferenceImages: Int,
        editUnsupportedMessage: String = "当前生图模型不支持图生图编辑，无法使用参考图",
        tooManyMessage: (Int) -> String = { "当前生图模型最多支持 $it 张参考图，请减少参考图数量" },
    ): List<ImageGenInputImage> {
        if (array == null || array.length() == 0) return emptyList()
        if (!supportsEdit) {
            throw ImageGenException("IMAGE_GEN_EDIT_UNSUPPORTED", editUnsupportedMessage)
        }
        val resolved = mutableListOf<ImageGenInputImage>()
        for (i in 0 until array.length()) {
            runController.throwIfCancelled()
            val raw = array.optString(i).trim()
            if (raw.isEmpty()) continue
            if (raw.startsWith("data:", ignoreCase = true)) {
                throw ImageGenException("UNSUPPORTED_REFERENCE_FORMAT", "参考图请传 latest_user_image、latest_generated_image、图片 ID 或有效本地路径，不要内联 data URL")
            }
            when (raw.lowercase()) {
                "latest_user_image", "user_image", "latest_user_images" -> {
                    val userImgs = loadLatestConversationUserImages()
                    if (userImgs.isEmpty()) {
                        throw ImageGenException("REFERENCE_IMAGE_NOT_FOUND", "当前会话中未找到用户发送的图片，请先发送图片后再编辑")
                    }
                    resolved += userImgs
                }
                "latest_generated_image", "previous_generated_image", "last_generated_image" -> {
                    val record = loadLatestConversationGeneratedRecord()
                        ?: throw ImageGenException("REFERENCE_IMAGE_NOT_FOUND", "当前会话中未找到最近生成的图片，请先生成图片或指定图片 ID")
                    resolved += decodeAllowedLocalImage(record.filePath)
                }
                else -> {
                    val targetPath = if (raw.startsWith("img_")) {
                        GeneratedImageStore.findById(appContext, raw)?.filePath
                            ?: throw ImageGenException("REFERENCE_IMAGE_NOT_FOUND", "找不到指定的生成图片资产（$raw）")
                    } else {
                        raw
                    }
                    resolved += decodeAllowedLocalImage(targetPath)
                }
            }
            if (resolved.size > maxReferenceImages) {
                throw ImageGenException("TOO_MANY_REFERENCE_IMAGES", tooManyMessage(maxReferenceImages))
            }
        }
        if (resolved.isEmpty()) {
            throw ImageGenException("REFERENCE_IMAGE_NOT_FOUND", "未能解析到有效的参考图片")
        }
        return resolved
    }

    /** 优先取本轮用户主动附的图，否则定向查询当前会话 Room 中最近一条含图用户消息，不限消息条数。 */
    private fun loadLatestConversationUserImages(): List<ImageGenInputImage> {
        val currentTurn = currentTurnUserImages()
        if (currentTurn.isNotEmpty()) {
            return currentTurn.mapNotNull { attachment ->
                val ref = attachment.reference.trim()
                val decoded = if (ref.startsWith("data:image/", ignoreCase = true)) {
                    GeneratedImageStore.decodeSourceBytes(ref)
                } else {
                    null
                }
                if (decoded != null) {
                    ImageGenClient.prepareReferenceImage(decoded.first, decoded.second)
                } else {
                    runCatching { decodeAllowedLocalImage(ref) }.getOrNull()
                }
            }
        }
        val convId = conversationId?.takeIf { it.isNotBlank() } ?: return emptyList()
        val latestUserWithImages = runBlocking {
            runCatching {
                EtaDatabase.get(appContext).conversationDao().latestUserMessageWithImages(convId)
            }.getOrNull()
        } ?: return emptyList()
        val arr = runCatching { JSONArray(latestUserWithImages.imagesJson) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<ImageGenInputImage>()
        for (i in 0 until arr.length()) {
            runController.throwIfCancelled()
            val ref = arr.optString(i).trim()
            if (ref.isEmpty()) continue
            if (ref.startsWith("data:image/", ignoreCase = true)) {
                val decoded = GeneratedImageStore.decodeSourceBytes(ref) ?: continue
                out += ImageGenClient.prepareReferenceImage(decoded.first, decoded.second)
            } else {
                // 防止备份导入伪造私有目录路径：非 data URL 历史引用必须经过白名单路径校验。
                runCatching { decodeAllowedLocalImage(ref) }.getOrNull()?.let { out += it }
            }
        }
        return out
    }

    /**
     * 解析当前会话最近生成的受管资产：
     * - 主聊天会话（有 conversationId）直接以 Room 当前可见历史为唯一事实源，避免重生成裁剪后命中过期缓存；
     * - 无 Room 会话 ID 的入口（助手浮层/定时任务）按稳定 sessionKey 查找；
     * - 始终通过资产 ID 走 `GeneratedImageStore.findById` 校验 canonical path，不信任载荷里的任意路径字符串。
     */
    private fun loadLatestConversationGeneratedRecord(): GeneratedImageRecord? {
        val convId = conversationId?.takeIf { it.isNotBlank() }
        if (convId != null) {
            val latestTool = runBlocking {
                runCatching {
                    EtaDatabase.get(appContext).conversationDao()
                        .latestSuccessfulToolMessage(convId, ImageGenToolCatalog.TOOL_NAME)
                }.getOrNull()
            } ?: return null
            val payload = GeneratedImageActivityPayload.decode(latestTool.content) ?: return null
            for (item in payload.images.asReversed()) {
                val managed = GeneratedImageStore.findById(appContext, item.id)
                if (managed != null) return managed
            }
            return null
        }
        val sessionLatestId = GeneratedImageStore.latestGeneratedId(sessionKey) ?: return null
        return GeneratedImageStore.findById(appContext, sessionLatestId)
    }

    /** 每次读取均验证 canonical path：仅允许受管生成图目录或公共外部存储里的合法图片文件。 */
    private fun decodeAllowedLocalImage(path: String): ImageGenInputImage {
        val file = File(path.removePrefix("file://").trim())
        if (!file.isFile || !file.canRead()) {
            throw ImageGenException("REFERENCE_IMAGE_NOT_FOUND", "找不到指定的参考图片文件")
        }
        val canonical = runCatching { file.canonicalFile }.getOrNull()
            ?: throw ImageGenException("REFERENCE_IMAGE_NOT_FOUND", "参考图片路径无效")
        val managed = GeneratedImageStore.isManagedGeneratedFile(appContext, canonical)
        val inPublicStorage = isPublicSharedStoragePath(canonical.path)
        if (!managed && !inPublicStorage) {
            throw ImageGenException("REFERENCE_PATH_FORBIDDEN", "出于隐私保护，不允许将应用私有目录文件作为参考图上传")
        }
        if (canonical.length() <= 0L || canonical.length() > MAX_LOCAL_REF_BYTES) {
            throw ImageGenException("REFERENCE_IMAGE_TOO_LARGE", "参考图片体积超出限制（最大 20MB）")
        }
        val bytes = runCatching { canonical.readBytes() }.getOrNull()
            ?: throw ImageGenException("REFERENCE_IMAGE_UNREADABLE", "读取参考图片失败")
        return ImageGenClient.prepareReferenceImage(bytes, "image/png")
    }

    private fun isPublicSharedStoragePath(canonicalPath: String): Boolean {
        val normalized = canonicalPath.trim()
        if (normalized.startsWith("/data/") || normalized.startsWith("/proc/") || normalized.startsWith("/sys/")) {
            return false
        }
        return normalized.startsWith("/storage/emulated/") ||
            normalized.startsWith("/sdcard/") ||
            normalized.startsWith("/mnt/sdcard/")
    }

    companion object {
        private const val MAX_LOCAL_REF_BYTES = 20L * 1024L * 1024L
    }
}
