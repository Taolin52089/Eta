package io.github.qilaiwing.eta.agent.overlay.ui

import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.hypot

/**
 * 虚拟屏画布触摸手势：首次触摸在非手动接管状态触发接管，再把点按/长按/滑动归一化到 [0,1]
 * 注入虚拟屏。悬浮窗画廊舞台（含流体云临时深色舞台）共用同一实现，保证坐标契约一致。
 */
internal fun Modifier.virtualDisplayCanvasTouch(
    displayId: Int,
    userControlling: Boolean,
    isPaused: Boolean,
    width: Int,
    height: Int,
    onTakeOver: () -> Unit,
    onTapCanvas: (Float, Float, Boolean) -> Unit,
    onSwipeCanvas: (Float, Float, Float, Float, Int) -> Unit,
): Modifier = pointerInput(displayId, userControlling, isPaused, width, height) {
    val touchSlopPx = viewConfiguration.touchSlop
    val longPressTimeoutMs = viewConfiguration.longPressTimeoutMillis
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        val startPos = down.position
        val downAt = SystemClock.uptimeMillis()
        var lastPos = startPos
        var dragged = false

        do {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
            if (change != null) {
                lastPos = change.position
                if (hypot(lastPos.x - startPos.x, lastPos.y - startPos.y) > touchSlopPx) {
                    dragged = true
                }
                change.consume()
            }
        } while (event.changes.any { it.pressed })

        val w = size.width.toFloat().coerceAtLeast(1f)
        val h = size.height.toFloat().coerceAtLeast(1f)
        if (!userControlling && !isPaused) {
            onTakeOver()
        }
        val elapsed = (SystemClock.uptimeMillis() - downAt).toInt()
        if (dragged) {
            val (sx, sy) = normalizeVirtualCanvasPoint(startPos.x, startPos.y, w, h)
            val (ex, ey) = normalizeVirtualCanvasPoint(lastPos.x, lastPos.y, w, h)
            onSwipeCanvas(sx, sy, ex, ey, elapsed.coerceIn(180, 900))
        } else {
            val (nx, ny) = normalizeVirtualCanvasPoint(lastPos.x, lastPos.y, w, h)
            onTapCanvas(nx, ny, elapsed >= longPressTimeoutMs)
        }
    }
}

/** 将画布像素坐标准确归一化到 [0,1]；横竖屏/不同画布尺寸共用同一映射。 */
internal fun normalizeVirtualCanvasPoint(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
): Pair<Float, Float> =
    (x / width.coerceAtLeast(1f)).coerceIn(0f, 1f) to
        (y / height.coerceAtLeast(1f)).coerceIn(0f, 1f)
