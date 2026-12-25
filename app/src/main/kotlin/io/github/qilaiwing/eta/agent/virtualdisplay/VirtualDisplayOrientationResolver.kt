package io.github.qilaiwing.eta.agent.virtualdisplay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayGeometry.OrientationHint

/**
 * 启动前解析目标 Activity 的声明方向，用于在创建/复用虚拟屏之前决定自然宽高与初始快照方向。
 * 只把明确横屏/竖屏声明的 Activity 作为强提示，unspecified/sensor/fullSensor 等返回 UNKNOWN，
 * 交给系统旋转与运行时内容带检测兜底。
 */
internal object VirtualDisplayOrientationResolver {

    fun classifyScreenOrientation(screenOrientation: Int): OrientationHint =
        VirtualDisplayGeometry.classifyScreenOrientation(screenOrientation)

    fun resolveOrientationHint(screenOrientations: List<Int>): OrientationHint =
        screenOrientations.asSequence()
            .map(::classifyScreenOrientation)
            .firstOrNull { it != OrientationHint.UNKNOWN }
            ?: OrientationHint.UNKNOWN

    fun resolveLaunchOrientationHint(
        context: Context,
        intent: Intent?,
        packageName: String = "",
    ): OrientationHint {
        val pm = context.packageManager
        val component = intent?.component
        if (component != null) {
            getActivityInfoCompat(pm, component)?.let { info ->
                return classifyScreenOrientation(info.screenOrientation)
            }
        }
        if (intent != null) {
            resolveActivityInfoCompat(pm, intent)?.let { info ->
                return classifyScreenOrientation(info.screenOrientation)
            }
        }
        val pkg = packageName.trim().ifEmpty { intent?.`package`?.trim().orEmpty() }
        if (pkg.isNotEmpty()) {
            val launchIntent = runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull()
            if (launchIntent != null) {
                launchIntent.component?.let { launchComponent ->
                    getActivityInfoCompat(pm, launchComponent)?.let { info ->
                        return classifyScreenOrientation(info.screenOrientation)
                    }
                }
                resolveActivityInfoCompat(pm, launchIntent)?.let { info ->
                    return classifyScreenOrientation(info.screenOrientation)
                }
            }
            val launcherIntent = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(pkg)
            val launcherOrientations = queryActivityOrientationsCompat(pm, launcherIntent)
            val launcherHint = resolveOrientationHint(launcherOrientations)
            if (launcherHint != OrientationHint.UNKNOWN) return launcherHint
        }
        if (intent != null) {
            val intentOrientations = queryActivityOrientationsCompat(pm, intent)
            return resolveOrientationHint(intentOrientations)
        }
        return OrientationHint.UNKNOWN
    }

    /**
     * Android 13+ 的 ComponentInfoFlags/ResolveInfoFlags 重载在部分 ROM 或 Robolectric
     * ShadowPackageManager 中可能未实现/返回 null，失败或空结果时回退旧 int flags 重载。
     */
    @Suppress("DEPRECATION")
    private fun getActivityInfoCompat(pm: PackageManager, component: ComponentName): ActivityInfo? {
        val modern = runCatching {
            pm.getActivityInfo(component, PackageManager.ComponentInfoFlags.of(0L))
        }.getOrNull()
        if (modern != null) return modern
        return runCatching { pm.getActivityInfo(component, 0) }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun resolveActivityInfoCompat(pm: PackageManager, intent: Intent): ActivityInfo? {
        val modern = runCatching {
            pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0L))
        }.getOrNull()?.activityInfo
        if (modern != null) return modern
        return runCatching { pm.resolveActivity(intent, 0) }.getOrNull()?.activityInfo
    }

    @Suppress("DEPRECATION")
    private fun queryActivityOrientationsCompat(pm: PackageManager, intent: Intent): List<Int> {
        val modern = runCatching {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        }.getOrNull()?.takeIf { it.isNotEmpty() }
        val infos = modern ?: runCatching { pm.queryIntentActivities(intent, 0) }.getOrNull()
        return infos?.mapNotNull { it.activityInfo?.screenOrientation }.orEmpty()
    }
}
