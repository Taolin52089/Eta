/*
 * Eta addition for App Inspector app-list picker (2026-12-25).
 * Loads installed apps (including launchable apps) and icons off the main thread.
 * Icons are downsampled to a bounded square and cached in a byte-bounded LruCache.
 */
package io.github.qilaiwing.eta.ui.screens.tools

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.core.graphics.createBitmap
import io.github.qilaiwing.eta.agent.inspect.AppInspectAppEntry
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class AppInspectLoadedApp(
    val entry: AppInspectAppEntry,
    val icon: Bitmap?,
)

internal object AppInspectInstalledAppsLoader {
    /** 128px 覆盖 48dp@2.67x / 64dp@2x，避免为列表行解码全尺寸原图。 */
    internal const val ICON_SIZE_PX = 128
    private const val ICON_CACHE_MAX_BYTES = 8 * 1024 * 1024

    private val iconCache = object : LruCache<String, Bitmap>(ICON_CACHE_MAX_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
    }

    suspend fun load(
        context: Context,
        allowlistPackages: Set<String> = emptySet(),
    ): Result<List<AppInspectLoadedApp>> = withContext(Dispatchers.IO) {
        try {
            val appContext = context.applicationContext
            val pm = appContext.packageManager
            val entries = ArrayList<AppInspectLoadedApp>()
            val seen = HashSet<String>()

            val installed = pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L)).orEmpty()
            for (info in installed) {
                coroutineContext.ensureActive()
                val pkg = runCatching { info.packageName?.trim().orEmpty() }.getOrDefault("")
                if (pkg.isEmpty() || !seen.add(pkg)) continue
                // 单个应用的 label/icon 读取异常不应拖垮整个列表。
                runCatching { loadedApp(pm, pkg, info) }
                    .getOrNull()
                    ?.let { entries += it }
                    ?: entries.add(fallbackApp(pkg))
            }

            // 放行名单中的不可见应用也必须出现在选择器中，便于用户查看并取消选择。
            for (raw in allowlistPackages) {
                coroutineContext.ensureActive()
                val pkg = raw.trim()
                if (pkg.isEmpty() || !seen.add(pkg)) continue
                val info = runCatching {
                    pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
                }.getOrNull()
                entries += runCatching { loadedApp(pm, pkg, info) }.getOrElse { fallbackApp(pkg) }
            }
            entries.sortWith(
                compareBy(
                    { it.entry.label.lowercase(Locale.ROOT) },
                    { it.entry.packageName },
                ),
            )
            Result.success(entries)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            Result.failure(error)
        }
    }

    private fun fallbackApp(packageName: String) = AppInspectLoadedApp(
        entry = AppInspectAppEntry(packageName = packageName, label = packageName, isSystem = false),
        icon = null,
    )

    private fun loadedApp(
        pm: PackageManager,
        packageName: String,
        info: ApplicationInfo?,
    ): AppInspectLoadedApp {
        val label = info?.let {
            runCatching { it.loadLabel(pm)?.toString()?.trim().orEmpty() }.getOrDefault("")
        }.orEmpty().ifBlank { packageName }
        val isSystem = info != null && (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val icon = loadIcon(pm, packageName, info)
        return AppInspectLoadedApp(
            entry = AppInspectAppEntry(
                packageName = packageName,
                label = label,
                isSystem = isSystem,
            ),
            icon = icon,
        )
    }

    private fun loadIcon(
        pm: PackageManager,
        packageName: String,
        info: ApplicationInfo?,
    ): Bitmap? {
        synchronized(iconCache) { iconCache.get(packageName) }?.let { return it }
        val drawable = runCatching {
            info?.loadIcon(pm) ?: pm.getApplicationIcon(packageName)
        }.getOrNull() ?: return null
        val bitmap = drawable.toSquareBitmap(ICON_SIZE_PX) ?: return null
        synchronized(iconCache) { iconCache.put(packageName, bitmap) }
        return bitmap
    }

    private fun Drawable.toSquareBitmap(size: Int): Bitmap? = runCatching {
        val bitmap = createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        setBounds(0, 0, size, size)
        draw(canvas)
        bitmap
    }.getOrNull()
}
