package io.github.qilaiwing.eta.agent.virtualdisplay

import android.view.Display
import android.view.Surface
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap

/**
 * 虚拟屏画布内的微距触控视觉反馈。
 * 坐标全部归一化到 [0f, 1f]，与画布当前渲染尺寸解耦，在微缩镜与画廊视窗中均可精确绘制。
 */
@Immutable
internal sealed interface VirtualTouchEffect {
    val sequence: Long
    val createdAtMs: Long

    @Immutable
    data class Tap(
        override val sequence: Long,
        override val createdAtMs: Long,
        val normalizedX: Float,
        val normalizedY: Float,
        val longPress: Boolean = false,
        val durationMs: Int = 600,
    ) : VirtualTouchEffect

    @Immutable
    data class Swipe(
        override val sequence: Long,
        override val createdAtMs: Long,
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val durationMs: Int = 420,
        val isScrollAction: Boolean = false,
    ) : VirtualTouchEffect
}

/**
 * 虚拟屏实时状态快照，供顶部胶囊微缩镜、画廊装裱视窗与破壁全屏过渡共享订阅。
 *
 * [width] / [height] 始终是当前逻辑正向显示尺寸（已按 [displayRotation] 交换 90/270 后的宽高），
 * 与 [frame] 预览位图、observe_screen 坐标系及触控坐标保持同一方向。
 */
@Immutable
internal data class VirtualDisplaySnapshot(
    val active: Boolean = false,
    val displayId: Int = Display.DEFAULT_DISPLAY,
    val width: Int = 1080,
    val height: Int = 2400,
    /** 当前 Display.getRotation()：Surface.ROTATION_0 / 90 / 180 / 270。 */
    val displayRotation: Int = Surface.ROTATION_0,
    val appName: String = "",
    val packageName: String = "",
    /** 用户是否已在画廊视窗内开启手动触控接管。 */
    val userControlling: Boolean = false,
    /** 是否正在执行从虚拟屏到物理主屏的破壁全屏放大动画。 */
    val materializingToMain: Boolean = false,
    /** 最新采集的画面帧（逻辑正向）。 */
    val frame: ImageBitmap? = null,
    val frameSequence: Long = 0L,
    /** 最近一次在虚拟屏内发生的手势光效。 */
    val touchEffect: VirtualTouchEffect? = null,
) {
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) {
            (width.toFloat() / height.toFloat()).coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO)
        } else {
            DEFAULT_ASPECT_RATIO
        }

    /** 按最新物理缓冲尺寸、Display 旋转与上报逻辑尺寸刷新逻辑宽高/方向，保持宽高与旋转位原子一致。 */
    fun withDisplayGeometry(
        physicalWidth: Int,
        physicalHeight: Int,
        displayRotation: Int,
        reportedLogicalWidth: Int? = null,
        reportedLogicalHeight: Int? = null,
        displayFlags: Int = 0,
        targetOrientationHint: VirtualDisplayGeometry.OrientationHint = VirtualDisplayGeometry.OrientationHint.UNKNOWN,
    ): VirtualDisplaySnapshot {
        val geometry = VirtualDisplayGeometry.resolveDisplayGeometry(
            physicalWidth = physicalWidth,
            physicalHeight = physicalHeight,
            displayRotation = displayRotation,
            reportedLogicalWidth = reportedLogicalWidth,
            reportedLogicalHeight = reportedLogicalHeight,
            displayFlags = displayFlags,
            targetOrientationHint = targetOrientationHint,
        )
        return copy(
            width = geometry.logicalWidth,
            height = geometry.logicalHeight,
            displayRotation = geometry.rotation,
        )
    }

    /**
     * 启动/切换到新目标应用时重置快照：清空旧应用画面与触控光效，并按目标方向提示
     * 立即推导新逻辑画幅（横屏应用首帧前舞台即按横屏布局，不发布旧竖屏帧）。
     */
    fun prepareForTargetLaunch(
        appName: String,
        packageName: String,
        physicalWidth: Int,
        physicalHeight: Int,
        targetOrientationHint: VirtualDisplayGeometry.OrientationHint,
        displayRotation: Int = Surface.ROTATION_0,
        reportedLogicalWidth: Int? = null,
        reportedLogicalHeight: Int? = null,
        displayFlags: Int = 0,
    ): VirtualDisplaySnapshot {
        val geometry = VirtualDisplayGeometry.resolveDisplayGeometry(
            physicalWidth = physicalWidth,
            physicalHeight = physicalHeight,
            displayRotation = displayRotation,
            reportedLogicalWidth = reportedLogicalWidth,
            reportedLogicalHeight = reportedLogicalHeight,
            displayFlags = displayFlags,
            targetOrientationHint = targetOrientationHint,
        )
        return copy(
            width = geometry.logicalWidth,
            height = geometry.logicalHeight,
            displayRotation = geometry.rotation,
            appName = appName.ifBlank { this.appName },
            packageName = packageName.ifBlank { this.packageName },
            userControlling = false,
            materializingToMain = false,
            frame = null,
            touchEffect = null,
        )
    }

    companion object {
        const val DEFAULT_ASPECT_RATIO = 9f / 19.5f
        // 仅防御异常极端值（如折叠屏外接画布），不再把常规竖屏/横屏比例强行夹到固定画幅。
        const val MIN_ASPECT_RATIO = 0.2f
        const val MAX_ASPECT_RATIO = 5f
        val Inactive = VirtualDisplaySnapshot()
    }
}
