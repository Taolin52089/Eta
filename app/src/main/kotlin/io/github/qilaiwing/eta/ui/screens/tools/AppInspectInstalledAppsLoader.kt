/*
 * Eta addition for App Inspector app-list picker (2026-12-25).
 * Loads installed apps (including launchable apps) and icons off the main thread.
 */
package io.github.qilaiwing.eta.ui.screens.tools

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import io.github.qilaiwing.eta.agent.inspect.AppInspectAppEntry
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class AppInspectLoadedApp(
    val entry: AppInspectAppEntry,
    val icon: Bitmap?,
)

internal object AppInspectInstalledAppsLoader {
    private const val ICON_SIZE_PX = 96
    private val iconCache = LruCache<String, Bitmap>(64)

    suspend fun load(
        context: Context,
        allowlistPackages: Set<String> = emptySet(),
    ): Result<List<AppInspectLoadedApp>> = withContext(Dispatchers.IO) {
        runCatching {
            val appContext = context.applicationContext
            val pm = appContext.packageManager
            val entries = ArrayList<AppInspectLoadedApp>()
            val seen = HashSet<String>()

            val installed = pm.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0L))
            for (info in installed) {
                val pkg = info.packageName?.trim().orEmpty()
                if (pkg.isEmpty() || !seen.add(pkg)) continue
                entries += loadedApp(pm, pkg, info)
            }

            // 放行名单中的不可见应用也必须出现在选择器中，便于用户查看并取消选择。
            for (raw in allowlistPackages) {
                val pkg = raw.trim()
                if (pkg.isEmpty() || !seen.add(pkg)) continue
                val info = runCatching {
                    pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
                }.getOrNull()
                entries += loadedApp(pm, pkg, info)
            }
            entries.sortWith(
                compareBy(
                    { it.entry.label.lowercase(Locale.ROOT) },
                    { it.entry.packageName },
                ),
            )
            entries
        }
    }

    private fun loadedApp(
        pm: PackageManager,
        packageName: String,
        info: ApplicationInfo?,
    ): AppInspectLoadedApp {
        val label = info?.let {
            runCatching { it.loadLabel(pm).toString().trim() }.getOrNull()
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
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        setBounds(0, 0, size, size)
        draw(canvas)
        bitmap
    }.getOrNull()
}
