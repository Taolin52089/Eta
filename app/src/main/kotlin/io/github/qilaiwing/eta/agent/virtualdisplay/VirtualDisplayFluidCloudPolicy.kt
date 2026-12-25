package io.github.qilaiwing.eta.agent.virtualdisplay

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import io.github.qilaiwing.eta.agent.runtime.EXECUTION_NOTIFICATION_CHANNEL

/** 流体云（Live Update）可用性快照；测试可直接构造，运行时由系统状态探测。 */
internal data class FluidCloudAvailability(
    val sdkInt: Int,
    val notificationsPermissionGranted: Boolean,
    val notificationsEnabled: Boolean,
    val channelEnabled: Boolean,
    val promotedNotificationsAllowed: Boolean,
) {
    val isAvailable: Boolean
        get() = sdkInt >= MIN_FLUID_CLOUD_SDK &&
            notificationsPermissionGranted &&
            notificationsEnabled &&
            channelEnabled &&
            promotedNotificationsAllowed

    companion object {
        const val MIN_FLUID_CLOUD_SDK: Int = 36
    }
}

/** 虚拟屏显示方式与不可用回退决策的纯函数策略。 */
internal object VirtualDisplayPresentationPolicy {

    /** 当前设置是否允许将虚拟屏呈现为流体云（不含本次会话用户移除标记）。 */
    fun shouldUseFluidCloudMode(
        mode: VirtualDisplayPresentationMode,
        availability: FluidCloudAvailability,
        dismissedForSession: Boolean,
    ): Boolean = mode == VirtualDisplayPresentationMode.FLUID_CLOUD &&
        availability.isAvailable &&
        !dismissedForSession

    /** 活动虚拟屏是否应使用流体云入口并隐藏所有运行时悬浮窗。 */
    fun shouldUseFluidCloudForVirtualDisplay(
        mode: VirtualDisplayPresentationMode,
        virtualDisplayActive: Boolean,
        availability: FluidCloudAvailability,
        dismissedForSession: Boolean,
    ): Boolean = virtualDisplayActive &&
        shouldUseFluidCloudMode(mode, availability, dismissedForSession)

    /**
     * 流体云不可用/被用户移除且虚拟屏仍活动时回退悬浮窗；此时通知应撤销提升，
     * 避免立刻重发 Live Update 与用户对抗。
     */
    fun shouldForcePlainNotificationOnFallback(
        mode: VirtualDisplayPresentationMode,
        virtualDisplayActive: Boolean,
        availability: FluidCloudAvailability,
        dismissedForSession: Boolean,
    ): Boolean = virtualDisplayActive &&
        mode == VirtualDisplayPresentationMode.FLUID_CLOUD &&
        !shouldUseFluidCloudMode(mode, availability, dismissedForSession)

    fun shouldSuppressLiveUpdate(
        mode: VirtualDisplayPresentationMode,
        virtualDisplayActive: Boolean,
        availability: FluidCloudAvailability,
        dismissedForSession: Boolean,
        capsuleVisible: Boolean,
        resultCardVisible: Boolean,
    ): Boolean = when {
        shouldUseFluidCloudForVirtualDisplay(mode, virtualDisplayActive, availability, dismissedForSession) -> false
        shouldForcePlainNotificationOnFallback(mode, virtualDisplayActive, availability, dismissedForSession) -> true
        else -> capsuleVisible || resultCardVisible
    }
}

/** 系统流体云能力探测；测试可替换 [availabilityProvider]。 */
internal object VirtualDisplayFluidCloud {

    @Volatile
    internal var availabilityProvider: (Context) -> FluidCloudAvailability = ::inspectAvailability

    fun availability(context: Context): FluidCloudAvailability =
        runCatching { availabilityProvider(context) }.getOrElse {
            FluidCloudAvailability(
                sdkInt = Build.VERSION.SDK_INT,
                notificationsPermissionGranted = false,
                notificationsEnabled = false,
                channelEnabled = false,
                promotedNotificationsAllowed = false,
            )
        }

    fun inspectAvailability(context: Context): FluidCloudAvailability {
        val appContext = context.applicationContext ?: context
        val manager = appContext.getSystemService(NotificationManager::class.java)
        val permissionGranted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        val notificationsEnabled = runCatching { manager?.areNotificationsEnabled() == true }
            .getOrDefault(false)
        val channel = runCatching { manager?.getNotificationChannel(EXECUTION_NOTIFICATION_CHANNEL) }
            .getOrNull()
        val channelEnabled = channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
        val promotedAllowed = if (Build.VERSION.SDK_INT >= FluidCloudAvailability.MIN_FLUID_CLOUD_SDK) {
            runCatching { manager?.canPostPromotedNotifications() == true }.getOrDefault(false)
        } else {
            false
        }
        return FluidCloudAvailability(
            sdkInt = Build.VERSION.SDK_INT,
            notificationsPermissionGranted = permissionGranted,
            notificationsEnabled = notificationsEnabled,
            channelEnabled = channelEnabled,
            promotedNotificationsAllowed = promotedAllowed,
        )
    }

    internal fun resetForTest() {
        availabilityProvider = ::inspectAvailability
        VirtualDisplayFluidCloudFallbackState.clear()
    }
}

/**
 * 记录“用户主动移除了流体云通知”的本轮虚拟屏会话，直到虚拟屏重启、新 run 或切换设置才清除。
 */
internal object VirtualDisplayFluidCloudFallbackState {

    private var dismissedDisplayId: Int? = null

    @Synchronized
    fun markDismissed(displayId: Int) {
        dismissedDisplayId = displayId
    }

    @Synchronized
    fun isDismissed(snapshot: VirtualDisplaySnapshot): Boolean =
        snapshot.active && dismissedDisplayId == snapshot.displayId

    @Synchronized
    fun clear() {
        dismissedDisplayId = null
    }

    @Synchronized
    internal fun dismissedDisplayIdForTest(): Int? = dismissedDisplayId
}
