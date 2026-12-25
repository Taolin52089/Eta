package io.github.qilaiwing.eta.agent.overlay

import kotlin.math.min

/**
 * 虚拟屏画廊舞台在物理屏视口内的自适应尺寸。
 *
 * 竖屏保持既有 296.dp 舞台宽度、画布高度不超过 336.dp；横屏允许舞台按画布比例加宽，
 * 上限为视口可用宽度（扣安全区与左右边距），同时画布高度受视口可用高度约束，避免溢出。
 */
internal object VirtualDisplayStageGeometry {
    const val PREFERRED_STAGE_WIDTH_DP = 296f
    const val MAX_CANVAS_HEIGHT_DP = 336f
    /** ExpandedStagePanel 12.dp*2 + VirtualDisplayStageSection 10.dp*2 水平内衬。 */
    const val CANVAS_HORIZONTAL_INSET_DP = 44f
    /** 舞台头部/思考行/按钮行/间距与底部内衬的保守高度预算。 */
    const val STAGE_CHROME_HEIGHT_DP = 160f

    data class Layout(
        val stageWidthPx: Float,
        val canvasWidthPx: Float,
        val canvasHeightPx: Float,
    )

    fun resolveLayout(
        viewport: OverlayViewport,
        metrics: OverlayCardMetrics,
        aspectRatio: Float,
    ): Layout {
        val ratio = aspectRatio.takeIf { it.isFinite() && it > 0f }
            ?: (9f / 19.5f)
        val availableWidth = (
            viewport.widthPx - viewport.safeLeftPx - viewport.safeRightPx - metrics.sideMarginPx * 2f
            ).coerceAtLeast(1f)
        val minTop = viewport.safeTopPx + metrics.topMarginPx
        val bottomInset = maxOf(viewport.safeBottomPx, viewport.imeBottomPx) + metrics.verticalSafePaddingPx
        val availableHeight = (viewport.heightPx - minTop - bottomInset).coerceAtLeast(1f)
        val insetPx = viewport.dpToPx(CANVAS_HORIZONTAL_INSET_DP)
        val maxCanvasWidth = (availableWidth - insetPx).coerceAtLeast(1f)
        val maxCanvasHeight = min(
            viewport.dpToPx(MAX_CANVAS_HEIGHT_DP),
            availableHeight - viewport.dpToPx(STAGE_CHROME_HEIGHT_DP),
        ).coerceAtLeast(1f)

        val canvasWidth: Float
        val canvasHeight: Float
        if (ratio >= 1f) {
            canvasWidth = min(maxCanvasWidth, maxCanvasHeight * ratio).coerceAtLeast(1f)
            canvasHeight = (canvasWidth / ratio).coerceAtLeast(1f)
        } else {
            canvasHeight = min(maxCanvasHeight, maxCanvasWidth / ratio).coerceAtLeast(1f)
            canvasWidth = (canvasHeight * ratio).coerceAtLeast(1f)
        }
        val preferredStageWidth = viewport.dpToPx(PREFERRED_STAGE_WIDTH_DP)
        val stageWidth = min(
            availableWidth,
            maxOf(preferredStageWidth, canvasWidth + insetPx),
        ).coerceAtLeast(canvasWidth.coerceAtMost(availableWidth))
        return Layout(
            stageWidthPx = stageWidth,
            canvasWidthPx = canvasWidth,
            canvasHeightPx = canvasHeight,
        )
    }

    /** 收起态微缩镜：竖屏保持 18×32.dp，横屏交换为 32×18.dp 避免把横屏画面裁成竖条。 */
    fun microLensSizeDp(aspectRatio: Float): Pair<Float, Float> =
        if (aspectRatio.isFinite() && aspectRatio > 1f) 32f to 18f else 18f to 32f
}
