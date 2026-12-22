package io.github.qilaiwing.eta.ui.components.chat.dock.library

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.imagegen.GeneratedImageActivityPayload
import io.github.qilaiwing.eta.agent.imagegen.ImageGenToolCatalog
import io.github.qilaiwing.eta.agent.terminal.files.FileActivityPayload
import io.github.qilaiwing.eta.ui.model.AgentChatMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi

/**
 * 会话资源库的数据投影：只认当前会话里“助手确实产出过”的结构化载荷。
 *
 * 数据来源（均为聊天时间线上已有的真实字段，不新增数据库列、不扫盘、不解析自由文本）：
 * - `generate_image` 工具的 [GeneratedImageActivityPayload.images]（落盘原图路径与尺寸）；
 * - `write_file` 工具的 [FileActivityPayload.path]（助手写入的文档、图片、音视频与其他文件）。
 *
 * 明确排除：用户自己上传的图片/附件、`read_file`/`edit_file` 等只读或改动既有文件的操作、
 * 失败或进行中的工具调用、非绝对路径与任何从回复正文里猜出来的路径。
 */
internal enum class LibraryResourceKind {
    Document,
    Image,
    AudioVideo,
    Other,
}

internal enum class LibraryCategory(val kind: LibraryResourceKind?) {
    All(null),
    Documents(LibraryResourceKind.Document),
    Images(LibraryResourceKind.Image),
    AudioVideo(LibraryResourceKind.AudioVideo),
    Other(LibraryResourceKind.Other);

    companion object {
        fun fromName(name: String?): LibraryCategory = entries.firstOrNull { it.name == name } ?: All
    }
}

@StringRes
internal fun LibraryCategory.labelRes(): Int = when (this) {
    LibraryCategory.All -> R.string.dock_library_filter_all
    LibraryCategory.Documents -> R.string.dock_library_filter_documents
    LibraryCategory.Images -> R.string.dock_library_filter_images
    LibraryCategory.AudioVideo -> R.string.dock_library_filter_media
    LibraryCategory.Other -> R.string.dock_library_filter_other
}

@StringRes
internal fun LibraryResourceKind.labelRes(): Int = when (this) {
    LibraryResourceKind.Document -> R.string.dock_library_kind_document
    LibraryResourceKind.Image -> R.string.dock_library_kind_image
    LibraryResourceKind.AudioVideo -> R.string.dock_library_kind_media
    LibraryResourceKind.Other -> R.string.dock_library_kind_other
}

/** 文件在设备上的可达状态；只在面板内用于禁用不可执行的操作。 */
@Immutable
internal sealed interface LibraryFileState {
    data object Checking : LibraryFileState

    /**
     * [exportable] 表示该路径落在项目既有允许外发的范围（受管生成图、工作区、公共共享存储）；
     * 私有目录里的文件不能分享、另存或交给外部应用打开。
     */
    data class Available(
        val sizeBytes: Long,
        val modifiedAt: Long,
        val exportable: Boolean = true,
    ) : LibraryFileState

    data object Missing : LibraryFileState

    /** 文件位于 Linux 容器内，Android 侧无法直接读取。 */
    data object Remote : LibraryFileState

    data object Unreadable : LibraryFileState
}

internal fun LibraryFileState.isUsable(): Boolean = when (this) {
    is LibraryFileState.Available, LibraryFileState.Checking -> true
    LibraryFileState.Missing, LibraryFileState.Remote, LibraryFileState.Unreadable -> false
}

internal fun LibraryFileState.isExportable(): Boolean =
    this is LibraryFileState.Available && this.exportable

/** 文件外发范围；对齐 `GeneratedImageStore`、工作区与公共共享存储三条既有通道。 */
internal enum class LibraryExportScope {
    Managed,
    Workspace,
    Public,
    Restricted,
}

/**
 * 纯字符串策略：只有受管生成图目录、Eta 工作区或公共共享存储可以分享/另存/外部打开。
 * 其余私有路径（其他应用数据、/proc、/sys、/root 等）一律拒绝，避免仅凭绝对路径绕开既有边界。
 */
internal fun libraryExportScope(
    canonicalPath: String,
    managedRoot: String,
    workspaceRoots: List<String>,
): LibraryExportScope {
    val path = normalizeDataAlias(canonicalPath.trim())
    if (!path.startsWith('/')) return LibraryExportScope.Restricted
    val managed = normalizeDataAlias(managedRoot.trimEnd('/'))
    if (managed.isNotBlank() && path.isUnderDirectory(managed)) {
        return LibraryExportScope.Managed
    }
    val inWorkspace = workspaceRoots.any { root ->
        val normalized = normalizeDataAlias(root.trimEnd('/'))
        normalized.isNotBlank() && path.isUnderDirectory(normalized)
    }
    if (inWorkspace) return LibraryExportScope.Workspace
    if (PRIVATE_PATH_PREFIXES.any { path.startsWith(it) }) {
        return LibraryExportScope.Restricted
    }
    if (PUBLIC_STORAGE_PREFIXES.any { path.startsWith(it) }) {
        return LibraryExportScope.Public
    }
    return LibraryExportScope.Restricted
}

/** `/data/user/0/...` 与 `/data/data/...` 在 Android 上指向同一位置，比较前先折叠。 */
private fun normalizeDataAlias(path: String): String =
    if (path.startsWith("/data/user/0/")) {
        "/data/data/" + path.removePrefix("/data/user/0/")
    } else {
        path
    }

private fun String.isUnderDirectory(root: String): Boolean {
    val normalizedRoot = root.trimEnd('/')
    return this == normalizedRoot || startsWith("$normalizedRoot/")
}

private val PRIVATE_PATH_PREFIXES = listOf("/data/", "/proc/", "/sys/", "/root/")

private val PUBLIC_STORAGE_PREFIXES = listOf(
    "/storage/emulated/",
    "/storage/self/primary/",
    "/sdcard/",
    "/mnt/sdcard/",
)

/** 重新引用到输入框时交给宿主的请求；按真实内容类型区分图片附件与文件引用。 */
internal sealed interface LibraryReference {
    val resourceId: String
    val messageId: String

    data class Image(
        override val resourceId: String,
        override val messageId: String,
        val uri: String,
    ) : LibraryReference

    data class File(
        override val resourceId: String,
        override val messageId: String,
        val absolutePath: String,
    ) : LibraryReference
}

@Immutable
internal data class LibraryResource(
    /** 会话内稳定键：环境 + 规范化绝对路径；同一路径重复产出会合并。 */
    val id: String,
    val kind: LibraryResourceKind,
    val displayName: String,
    val extension: String,
    val absolutePath: String,
    /** `android` 或 `linux`；用于区分同一路径在不同环境下的文件。 */
    val environment: String,
    val mimeType: String,
    val sizeBytes: Long?,
    val width: Int,
    val height: Int,
    /** 产出该文件的那条工具消息 id，可直接用于跳回原消息。 */
    val messageId: String,
    /** 消息在会话时间线上的序号，越大越新；列表按此倒序。 */
    val order: Int,
    val toolName: String,
    /** 生图提示词，仅图片资源可能非空。 */
    val prompt: String,
    /** 同一路径在会话里被产出/覆写的次数。 */
    val occurrences: Int = 1,
)

internal fun LibraryResource.toReference(): LibraryReference = when (kind) {
    LibraryResourceKind.Image -> LibraryReference.Image(
        resourceId = id,
        messageId = messageId,
        uri = absolutePath,
    )

    else -> LibraryReference.File(
        resourceId = id,
        messageId = messageId,
        absolutePath = absolutePath,
    )
}

internal object LibraryResourceProjection {
    private const val WRITE_FILE_TOOL = "write_file"
    private const val LOCAL_ENVIRONMENT = "android"
    const val LINUX_ENVIRONMENT = "linux"

    fun collect(messages: List<AgentChatMessageUi>): List<LibraryResource> {
        if (messages.isEmpty()) return emptyList()
        val merged = LinkedHashMap<String, LibraryResource>()
        messages.forEachIndexed { index, message ->
            val tool = message as? ToolActivityMessageUi ?: return@forEachIndexed
            if (tool.status != ToolActivityStatusUi.Success) return@forEachIndexed
            when (tool.toolName) {
                in ImageGenToolCatalog.names -> collectGeneratedImages(tool, index, merged)
                WRITE_FILE_TOOL -> collectWrittenFile(tool, index, merged)
            }
        }
        return merged.values.sortedWith(
            compareByDescending<LibraryResource> { it.order }.thenBy { it.id },
        )
    }

    private fun collectGeneratedImages(
        tool: ToolActivityMessageUi,
        index: Int,
        target: MutableMap<String, LibraryResource>,
    ) {
        val payload = GeneratedImageActivityPayload.decode(tool.command) ?: return
        val prompt = payload.prompt.trim().take(MAX_PROMPT_CHARS)
        payload.images.forEach { image ->
            val path = normalizePath(image.filePath) ?: return@forEach
            val mimeType = image.mimeType.trim().lowercase()
            if (!mimeType.startsWith("image/")) return@forEach
            val name = path.substringAfterLast('/')
            merge(
                target,
                LibraryResource(
                    id = resourceKey(LOCAL_ENVIRONMENT, path),
                    kind = LibraryResourceKind.Image,
                    displayName = name.ifBlank { path },
                    extension = name.substringAfterLast('.', "").lowercase(),
                    absolutePath = path,
                    environment = LOCAL_ENVIRONMENT,
                    mimeType = mimeType,
                    sizeBytes = null,
                    width = image.width,
                    height = image.height,
                    messageId = tool.id,
                    order = index,
                    toolName = tool.toolName,
                    prompt = prompt,
                ),
            )
        }
    }

    private fun collectWrittenFile(
        tool: ToolActivityMessageUi,
        index: Int,
        target: MutableMap<String, LibraryResource>,
    ) {
        val payload = FileActivityPayload.decode(tool.command) ?: return
        if (payload.tool != WRITE_FILE_TOOL) return
        val path = normalizePath(payload.path) ?: return
        val environment = normalizeEnvironment(payload.environment)
        val name = path.substringAfterLast('/').ifBlank { path }
        val extension = name.substringAfterLast('.', "").lowercase()
        val kind = libraryKindForExtension(extension)
        merge(
            target,
            LibraryResource(
                id = resourceKey(environment, path),
                kind = kind,
                displayName = name,
                extension = extension,
                absolutePath = path,
                environment = environment,
                mimeType = libraryMimeTypeFor(extension),
                sizeBytes = payload.bytes?.takeIf { it > 0L },
                width = 0,
                height = 0,
                messageId = tool.id,
                order = index,
                toolName = payload.tool,
                prompt = "",
            ),
        )
    }

    /** 同一路径后一次产出覆盖前一次的展示元数据，但保留累计次数并沿用最新消息标识。 */
    private fun merge(target: MutableMap<String, LibraryResource>, candidate: LibraryResource) {
        val existing = target[candidate.id]
        target[candidate.id] = if (existing == null) {
            candidate
        } else {
            candidate.copy(occurrences = existing.occurrences + 1)
        }
    }

    /**
     * 去重键只做 Android 用户目录别名折叠：`/data/user/0/...` 与 `/data/data/...` 指向同一文件
     * （生图载荷给前者，文件工具 canonical 化后给后者）。展示与访问仍保留原始绝对路径。
     */
    private fun resourceKey(environment: String, path: String): String {
        val keyPath = if (environment == LOCAL_ENVIRONMENT) normalizeDataAlias(path) else path
        return "$environment|$keyPath"
    }

    private fun normalizeEnvironment(raw: String): String = when (raw.trim().lowercase()) {
        "", LOCAL_ENVIRONMENT -> LOCAL_ENVIRONMENT
        else -> raw.trim().lowercase()
    }

    /**
     * 只接受明确的绝对路径。含控制字符、相对路径或异常长度的内容一律丢弃，
     * 避免把正文里碰巧像路径的文本当成文件资源。
     */
    internal fun normalizePath(raw: String): String? {
        val trimmed = raw.trim().removePrefix("file://").trimEnd('/')
        if (trimmed.length < 2 || trimmed.length > MAX_PATH_CHARS) return null
        if (!trimmed.startsWith('/')) return null
        if (trimmed.any { it == '\u0000' || it == '\r' || it == '\n' || it.isISOControl() }) return null
        return trimmed
    }

    private const val MAX_PATH_CHARS = 1024
    private const val MAX_PROMPT_CHARS = 400
}

internal fun List<LibraryResource>.filterLibrary(
    category: LibraryCategory,
    query: String,
): List<LibraryResource> {
    val trimmed = query.trim()
    return filter { resource ->
        (category.kind == null || resource.kind == category.kind) &&
            (
                trimmed.isEmpty() ||
                    resource.displayName.contains(trimmed, ignoreCase = true) ||
                    resource.prompt.contains(trimmed, ignoreCase = true)
                )
    }
}

internal fun List<LibraryResource>.countFor(category: LibraryCategory): Int =
    if (category.kind == null) size else count { it.kind == category.kind }

internal fun libraryKindForExtension(extension: String): LibraryResourceKind =
    when (extension.trim().lowercase()) {
        in DOCUMENT_EXTENSIONS -> LibraryResourceKind.Document
        in IMAGE_EXTENSIONS -> LibraryResourceKind.Image
        in MEDIA_EXTENSIONS -> LibraryResourceKind.AudioVideo
        else -> LibraryResourceKind.Other
    }

internal fun libraryMimeTypeFor(extension: String): String = when (extension.trim().lowercase()) {
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    "bmp" -> "image/bmp"
    "heic", "heif" -> "image/heic"
    "avif" -> "image/avif"
    "svg" -> "image/svg+xml"
    "pdf" -> "application/pdf"
    "md", "markdown" -> "text/markdown"
    "txt", "log" -> "text/plain"
    "csv" -> "text/csv"
    "tsv" -> "text/tab-separated-values"
    "json" -> "application/json"
    "xml" -> "application/xml"
    "yaml", "yml" -> "application/yaml"
    "html", "htm" -> "text/html"
    "zip" -> "application/zip"
    "7z" -> "application/x-7z-compressed"
    "tar" -> "application/x-tar"
    "gz" -> "application/gzip"
    "doc" -> "application/msword"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "xls" -> "application/vnd.ms-excel"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "ppt" -> "application/vnd.ms-powerpoint"
    "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    "epub" -> "application/epub+zip"
    "rtf" -> "application/rtf"
    "odt" -> "application/vnd.oasis.opendocument.text"
    "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
    "odp" -> "application/vnd.oasis.opendocument.presentation"
    "mp3" -> "audio/mpeg"
    "wav" -> "audio/wav"
    "m4a" -> "audio/mp4"
    "aac" -> "audio/aac"
    "ogg" -> "audio/ogg"
    "opus" -> "audio/opus"
    "flac" -> "audio/flac"
    "amr" -> "audio/amr"
    "mp4" -> "video/mp4"
    "webm" -> "video/webm"
    "mkv" -> "video/x-matroska"
    "mov" -> "video/quicktime"
    "3gp" -> "video/3gpp"
    "m4v" -> "video/x-m4v"
    "avi" -> "video/x-msvideo"
    else -> "application/octet-stream"
}

private val DOCUMENT_EXTENSIONS = setOf(
    "md", "markdown", "txt", "log", "pdf", "doc", "docx", "ppt", "pptx",
    "xls", "xlsx", "csv", "tsv", "rtf", "odt", "ods", "odp", "epub", "tex",
    "pages", "numbers", "key",
)

// SVG 交给系统应用打开：BitmapFactory 无法解码，也不应作为位图导出到相册。
private val IMAGE_EXTENSIONS = setOf(
    "png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif", "avif",
)

private val MEDIA_EXTENSIONS = setOf(
    "mp3", "wav", "m4a", "aac", "ogg", "opus", "flac", "amr",
    "mp4", "webm", "mkv", "mov", "3gp", "m4v", "avi", "ts",
)
