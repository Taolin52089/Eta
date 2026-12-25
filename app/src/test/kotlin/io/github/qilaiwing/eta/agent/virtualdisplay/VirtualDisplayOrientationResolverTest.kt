package io.github.qilaiwing.eta.agent.virtualdisplay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayGeometry.OrientationHint
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VirtualDisplayOrientationResolverTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun explicitLaunchActivityLandscapeDeclarationIsDetected() {
        val packageName = "com.example.limbus"
        val className = "$packageName.MainActivity"
        shadowOf(context.packageManager).addOrUpdateActivity(
            activityInfo(packageName, className, ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE),
        )
        val intent = Intent(Intent.ACTION_MAIN).setComponent(ComponentName(packageName, className))
        assertEquals(
            OrientationHint.LANDSCAPE,
            VirtualDisplayOrientationResolver.resolveLaunchOrientationHint(context, intent, packageName),
        )
    }

    @Test
    fun resolvedUriActivityPortraitDeclarationIsDetected() {
        val packageName = "com.example.portrait"
        val className = "$packageName.ViewActivity"
        val info = activityInfo(packageName, className, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        shadowOf(context.packageManager).addOrUpdateActivity(info)
        val uri = Uri.parse("https://example.com/item/1")
        val intent = Intent(Intent.ACTION_VIEW, uri)
        shadowOf(context.packageManager).addResolveInfoForIntent(
            intent,
            ResolveInfo().apply {
                activityInfo = info
            },
        )
        assertEquals(
            OrientationHint.PORTRAIT,
            VirtualDisplayOrientationResolver.resolveLaunchOrientationHint(context, intent, packageName),
        )
    }

    @Test
    fun packageLauncherFallbackUsesDeclaredOrientationAndUnknownStaysUnknown() {
        val landscapePackage = "com.example.package.landscape"
        val landscapeInfo = activityInfo(
            landscapePackage,
            "$landscapePackage.Launcher",
            ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE,
        )
        shadowOf(context.packageManager).addOrUpdateActivity(landscapeInfo)
        val launcherIntent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(landscapePackage)
        shadowOf(context.packageManager).addResolveInfoForIntent(
            launcherIntent,
            ResolveInfo().apply { activityInfo = landscapeInfo },
        )
        assertEquals(
            OrientationHint.LANDSCAPE,
            VirtualDisplayOrientationResolver.resolveLaunchOrientationHint(
                context = context,
                intent = null,
                packageName = landscapePackage,
            ),
        )

        val unknownPackage = "com.example.package.unknown"
        val unknownInfo = activityInfo(
            unknownPackage,
            "$unknownPackage.Launcher",
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
        )
        shadowOf(context.packageManager).addOrUpdateActivity(unknownInfo)
        val unknownLauncher = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(unknownPackage)
        shadowOf(context.packageManager).addResolveInfoForIntent(
            unknownLauncher,
            ResolveInfo().apply { activityInfo = unknownInfo },
        )
        assertEquals(
            OrientationHint.UNKNOWN,
            VirtualDisplayOrientationResolver.resolveLaunchOrientationHint(
                context = context,
                intent = null,
                packageName = unknownPackage,
            ),
        )
    }

    private fun activityInfo(packageName: String, className: String, orientation: Int) =
        ActivityInfo().apply {
            this.packageName = packageName
            name = className
            screenOrientation = orientation
            applicationInfo = ApplicationInfo().apply {
                this.packageName = packageName
            }
        }
}
