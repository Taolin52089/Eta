package io.github.qilaiwing.eta.ui.components.chat.dock.library

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.FileProvider
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.imagegen.GeneratedImageStore
import io.github.qilaiwing.eta.agent.terminal.TerminalPrivateStorage
import io.github.qilaiwing.eta.agent.terminal.TerminalRuntime
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 资源库对文件的唯一访问层。
 *
 * 安全边界：
 * - 只读取结构化工具载荷里出现过的绝对路径，不遍历目录、不猜测路径；
 * - 分享/打开一律通过已有 `EtaFileProvider`（`${applicationId}.fileprovider`）授权，
 *   不把真实路径写进 Intent，也不附带任何文本；
 * - 外发来源仅限受管生成图目录、Eta 工作区与公共共享存储，私有路径不参与外发；
 * - 导出文件名只取基名并清洗非法字符，避免把私有目录结构带进下载目录。
 */
internal object LibraryArtifactFiles {
    private const val SHARED_CACHE_DIR = "shared_images"
    private const val DOWNLOAD_RELATIVE_PATH = "Download/Eta"
    private const val COPY_PREFIX = "library_"
    private const val MAX_CACHED_COPIES = 8
    private const val MAX_NAME_CHARS = 96

    suspend fun inspect(context: Context, resources: List<LibraryResource>): Map<String, LibraryFileState> =
        withContext(Dispatchers.IO) {
            val managedRoot = managedRoot(context)
            val workspaceRoots = workspaceRoots(context)
            resources.associate { resource ->
                resource.id to inspectOne(resource, managedRoot, workspaceRoots)
            }
        }

    suspend fun saveToDevice(context: Context, resource: LibraryResource): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                requireExportable(context, resource)
                if (resource.kind == LibraryResourceKind.Image) {
                    GeneratedImageStore.saveToSystemGallery(context, resource.absolutePath).getOrThrow()
                } else {
                    saveToDownloads(context, resource)
                }
            }
        }

    suspend fun share(context: Context, resource: LibraryResource): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                requireExportable(context, resource)
                val appContext = context.applicationContext
                val shareFile = prepareShareableCopy(appContext, resource, prefix = "share")
                val uri = FileProvider.getUriForFile(appContext, authority(appContext), shareFile)
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = resource.mimeType.ifBlank { "application/octet-stream" }
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(
                    sendIntent,
                    context.getString(R.string.dock_library_share_chooser),
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
        }

    suspend fun open(context: Context, resource: LibraryResource): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                requireExportable(context, resource)
                val appContext = context.applicationContext
                val target = prepareShareableCopy(appContext, resource, prefix = "view")
                val uri = FileProvider.getUriForFile(appContext, authority(appContext), target)
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, resource.mimeType.ifBlank { "application/octet-stream" })
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(viewIntent)
            }
        }

    /**
     * 与项目既有边界一致：受管生成图、Eta 工作区、公共共享存储可外发；
     * 其他私有路径即使能读，也不交给分享面板、外部应用或下载目录。
     */
    private fun requireExportable(context: Context, resource: LibraryResource) {
        val source = File(resource.absolutePath)
        if (!source.isFile) throw IOException("library source missing")
        val canonical = runCatching { source.canonicalPath }.getOrElse { source.absolutePath }
        val scope = libraryExportScope(
            canonicalPath = canonical,
            managedRoot = managedRoot(context),
            workspaceRoots = workspaceRoots(context),
        )
        if (scope == LibraryExportScope.Restricted) {
            throw SecurityException("library export restricted")
        }
    }

    private fun managedRoot(context: Context): String {
        val directory = GeneratedImageStore.storageDir(context.applicationContext)
        return runCatching { directory.canonicalPath }.getOrElse { directory.absolutePath }
    }

    private fun workspaceRoots(context: Context): List<String> {
        val filesDir = context.applicationContext.filesDir
        return buildList {
            // App 身份工作区（新版与旧版目录都可能存在）。
            runCatching { TerminalPrivateStorage.workspace(filesDir).canonicalPath }.getOrNull()?.let(::add)
            runCatching { File(filesDir, "terminal/workspace").canonicalPath }.getOrNull()?.let(::add)
            // Root 身份默认工作区，也是 chroot Linux 的 /workspace 宿主目录。
            runCatching { File(TerminalRuntime.ROOT_WORKSPACE_PATH).canonicalPath }.getOrNull()?.let(::add)
        }
    }

    private fun inspectOne(
        resource: LibraryResource,
        managedRoot: String,
        workspaceRoots: List<String>,
    ): LibraryFileState {
        if (resource.environment == LibraryResourceProjection.LINUX_ENVIRONMENT) {
            return LibraryFileState.Remote
        }
        return try {
            val file = File(resource.absolutePath)
            if (!file.isFile) {
                LibraryFileState.Missing
            } else {
                val canonical = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
                val exportable = libraryExportScope(canonical, managedRoot, workspaceRoots) !=
                    LibraryExportScope.Restricted
                LibraryFileState.Available(
                    sizeBytes = file.length(),
                    modifiedAt = file.lastModified(),
                    exportable = exportable,
                )
            }
        } catch (_: SecurityException) {
            LibraryFileState.Unreadable
        } catch (_: RuntimeException) {
            LibraryFileState.Unreadable
        }
    }

    private fun saveToDownloads(context: Context, resource: LibraryResource): Uri {
        val source = File(resource.absolutePath)
        if (!source.isFile) throw IOException("library source missing")
        val resolver = context.applicationContext.contentResolver
        val values = ContentValues().apply {
            put(
                MediaStore.Downloads.DISPLAY_NAME,
                sanitizedBaseName(resource.displayName, resource.extension),
            )
            put(
                MediaStore.Downloads.MIME_TYPE,
                resource.mimeType.ifBlank { "application/octet-stream" },
            )
            put(MediaStore.Downloads.RELATIVE_PATH, DOWNLOAD_RELATIVE_PATH)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("library download insert failed")
        try {
            resolver.openOutputStream(uri)?.use { output ->
                source.inputStream().use { input -> input.copyTo(output) }
            } ?: throw IOException("library download stream failed")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } catch (throwable: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw throwable
        }
    }

    /**
     * FileProvider 只暴露 `generated_images/` 与 `shared_images/` 两个目录，
     * 其余产出先按「路径 + 大小 + mtime」缓存到 `shared_images/` 再授权。
     */
    private fun prepareShareableCopy(
        context: Context,
        resource: LibraryResource,
        prefix: String,
    ): File {
        val source = File(resource.absolutePath)
        if (!source.isFile) throw IOException("library source missing")
        val canonical = source.canonicalFile
        if (GeneratedImageStore.isManagedGeneratedFile(context, canonical)) return canonical

        val cacheRoot = File(context.cacheDir, SHARED_CACHE_DIR).apply { mkdirs() }
        if (canonical.path.startsWith(cacheRoot.canonicalPath + File.separator)) return canonical

        val token = buildString {
            append(Integer.toHexString(canonical.path.hashCode()))
            append('_')
            append(canonical.length())
            append('_')
            append(canonical.lastModified())
        }
        val extension = resource.extension.ifBlank { extensionForMime(resource.mimeType) }
        val fileName = buildString {
            append(COPY_PREFIX)
            append(prefix)
            append('_')
            append(token)
            if (extension.isNotBlank()) {
                append('.')
                append(extension)
            }
        }
        val target = File(cacheRoot, fileName)
        if (!target.isFile || target.length() != canonical.length()) {
            canonical.copyTo(target, overwrite = true)
        }
        pruneCache(cacheRoot)
        return target
    }

    private fun pruneCache(root: File) {
        runCatching {
            root.listFiles()
                ?.filter { it.isFile && it.name.startsWith(COPY_PREFIX) }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(MAX_CACHED_COPIES)
                ?.forEach { it.delete() }
        }
    }

    private fun authority(context: Context): String = "${context.packageName}.fileprovider"

    private fun sanitizedBaseName(displayName: String, extension: String): String {
        val raw = displayName.trim().substringAfterLast('/').substringAfterLast('\\')
        val cleaned = buildString {
            raw.forEach { char ->
                append(if (char.isISOControl() || char in ILLEGAL_NAME_CHARS) '_' else char)
            }
        }.trim().trimEnd('.', ' ')
        val source = cleaned.ifBlank { "eta_${System.currentTimeMillis()}" }
        val dot = source.lastIndexOf('.')
        val hasExtension = dot in 1 until source.lastIndex
        val stem = if (hasExtension) source.substring(0, dot) else source
        val suffix = when {
            hasExtension -> source.substring(dot)
            extension.isNotBlank() -> ".$extension"
            else -> ""
        }
        val maxStem = (MAX_NAME_CHARS - suffix.length).coerceAtLeast(8)
        return stem.take(maxStem).ifBlank { "eta" } + suffix
    }

    private fun extensionForMime(mimeType: String): String = when (mimeType.trim().lowercase()) {
        "image/png" -> "png"
        "image/jpeg" -> "jpg"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "application/pdf" -> "pdf"
        "text/plain" -> "txt"
        "text/markdown" -> "md"
        "audio/mpeg" -> "mp3"
        "audio/wav" -> "wav"
        "audio/mp4" -> "m4a"
        "video/mp4" -> "mp4"
        "application/zip" -> "zip"
        else -> ""
    }

    private val ILLEGAL_NAME_CHARS = charArrayOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')
}
