package io.github.qilaiwing.eta.agent.overlay

import android.view.Surface
import io.github.qilaiwing.eta.agent.virtualdisplay.CanvasRoutingPolicy
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayGeometry
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplaySnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VirtualDisplayStageGeometryTest {

    private val portraitViewport = OverlayViewport(
        widthPx = 1080,
        heightPx = 2400,
        safeTopPx = 96,
        safeBottomPx = 72,
        density = 3f,
    )
    private val landscapeViewport = OverlayViewport(
        widthPx = 2400,
        heightPx = 1080,
        safeTopPx = 72,
        safeBottomPx = 48,
        safeLeftPx = 24,
        safeRightPx = 24,
        density = 3f,
    )
    private val metrics = OverlayCardMetrics.fromDensity(3f)

    @Test
    fun portraitStageKeepsPreferredWidthAndCapsCanvasHeightAt336Dp() {
        val aspect = VirtualDisplaySnapshot(width = 1080, height = 2400).aspectRatio
        val layout = VirtualDisplayStageGeometry.resolveLayout(portraitViewport, metrics, aspect)

        assertEquals(296f * 3f, layout.stageWidthPx, 0.5f)
        assertTrue(layout.canvasHeightPx <= 336f * 3f + 0.5f)
        assertEquals(aspect, layout.canvasWidthPx / layout.canvasHeightPx, 0.002f)
        assertTrue(layout.stageWidthPx <= portraitViewport.widthPx - metrics.sideMarginPx * 2f + 0.5f)
    }

    @Test
    fun landscapeStageExpandsWithinViewportWidthAndFitsAvailableHeight() {
        val snapshot = VirtualDisplaySnapshot(width = 2400, height = 1080, displayRotation = Surface.ROTATION_90)
        val layout = VirtualDisplayStageGeometry.resolveLayout(landscapeViewport, metrics, snapshot.aspectRatio)

        val availableWidth = landscapeViewport.widthPx - landscapeViewport.safeLeftPx -
            landscapeViewport.safeRightPx - metrics.sideMarginPx * 2f
        val minTop = landscapeViewport.safeTopPx + metrics.topMarginPx
        val bottomInset = maxOf(landscapeViewport.safeBottomPx, landscapeViewport.imeBottomPx) +
            metrics.verticalSafePaddingPx
        val availableHeight = landscapeViewport.heightPx - minTop - bottomInset

        assertTrue(
            "landscape stage (${layout.stageWidthPx}) should be wider than portrait preferred width",
            layout.stageWidthPx > 296f * 3f,
        )
        assertTrue(layout.stageWidthPx <= availableWidth + 0.5f)
        assertEquals(snapshot.aspectRatio, layout.canvasWidthPx / layout.canvasHeightPx, 0.002f)
        assertTrue(layout.canvasHeightPx <= 336f * 3f + 0.5f)
        val estimatedStageHeight = layout.canvasHeightPx +
            landscapeViewport.dpToPx(VirtualDisplayStageGeometry.STAGE_CHROME_HEIGHT_DP)
        assertTrue(
            "stage height $estimatedStageHeight must fit available height $availableHeight",
            estimatedStageHeight <= availableHeight + 0.5f,
        )

        val stageRect = AgentOverlayDockGeometry.resolveExpandedStageRect(
            originAnchor = OverlayAnchor.TopCenter,
            viewport = landscapeViewport,
            metrics = metrics,
            stageWidthPx = layout.stageWidthPx,
            stageHeightPx = estimatedStageHeight,
        )
        assertEquals(layout.stageWidthPx, stageRect.width, 0.5f)
        assertTrue(stageRect.left >= landscapeViewport.safeLeftPx + metrics.sideMarginPx - 0.5f)
        assertTrue(stageRect.right <= landscapeViewport.widthPx - landscapeViewport.safeRightPx - metrics.sideMarginPx + 0.5f)
        assertTrue(stageRect.bottom <= landscapeViewport.heightPx - bottomInset + 0.5f)
    }

    @Test
    fun landscapeStageNeverTruncatesBeyondNarrowViewportWidth() {
        val narrow = landscapeViewport.copy(widthPx = 900, heightPx = 600, density = 2f)
        val narrowMetrics = OverlayCardMetrics.fromDensity(2f)
        val layout = VirtualDisplayStageGeometry.resolveLayout(narrow, narrowMetrics, 2.2f)
        val availableWidth = narrow.widthPx - narrow.safeLeftPx - narrow.safeRightPx - narrowMetrics.sideMarginPx * 2f

        assertTrue(layout.stageWidthPx <= availableWidth + 0.5f)
        assertTrue(layout.canvasWidthPx <= layout.stageWidthPx)
        assertTrue(layout.canvasHeightPx > 0f)
        assertEquals(2.2f, layout.canvasWidthPx / layout.canvasHeightPx, 0.02f)
    }

    @Test
    fun expandedStageRectClampsOversizedLandscapeWidthInsideSafeArea() {
        val rect = AgentOverlayDockGeometry.resolveExpandedStageRect(
            originAnchor = OverlayAnchor.TopCenter,
            viewport = landscapeViewport,
            metrics = metrics,
            stageWidthPx = landscapeViewport.widthPx * 2f,
            stageHeightPx = 600f,
        )
        val expectedWidth = landscapeViewport.widthPx - landscapeViewport.safeLeftPx -
            landscapeViewport.safeRightPx - metrics.sideMarginPx * 2f
        assertEquals(expectedWidth, rect.width, 0.5f)
        assertTrue(rect.left >= landscapeViewport.safeLeftPx + metrics.sideMarginPx - 0.5f)
        assertTrue(rect.right <= landscapeViewport.widthPx - landscapeViewport.safeRightPx - metrics.sideMarginPx + 0.5f)
    }

    @Test
    fun landscapeSidePipKeepsCollapsedHeightAndWidensProportionally() {
        val (portraitW, portraitH) = AgentOverlayDockGeometry.sideMiniSize(metrics, virtualDisplayActive = true, aspectRatio = 0.45f)
        assertEquals(48f * 3f, portraitW, 0.01f)
        assertEquals(86f * 3f, portraitH, 0.01f)

        val (landscapeW, landscapeH) = AgentOverlayDockGeometry.sideMiniSize(metrics, virtualDisplayActive = true, aspectRatio = 2400f / 1080f)
        assertEquals(86f * 3f, landscapeH, 0.01f)
        assertTrue(landscapeW > 48f * 3f)
        assertTrue(landscapeW <= 86f * 3f * 1.5f + 0.01f)

        val (orbW, orbH) = AgentOverlayDockGeometry.sideMiniSize(metrics, virtualDisplayActive = false, aspectRatio = 2.2f)
        assertEquals(42f * 3f, orbW, 0.01f)
        assertEquals(42f * 3f, orbH, 0.01f)
    }

    @Test
    fun landscapeSideMiniAnchorRectUsesDynamicWidthWithoutOverflow() {
        val anchor = OverlayAnchor.SideMini(OverlayDockEdge.RIGHT, 0.2f)
        val rect = AgentOverlayDockGeometry.resolveAnchorRect(
            anchor = anchor,
            viewport = landscapeViewport,
            metrics = metrics,
            virtualDisplayActive = true,
            aspectRatio = 2400f / 1080f,
        )
        assertEquals(86f * 3f, rect.height, 0.01f)
        assertTrue(rect.width > 48f * 3f)
        assertTrue(rect.left >= landscapeViewport.safeLeftPx)
        assertTrue(rect.right <= landscapeViewport.widthPx - landscapeViewport.safeRightPx - metrics.sideMarginPx + 0.5f)
    }

    @Test
    fun resolvedLandscapeSnapshotAndFrameProduceLandscapeStageWithoutLetterboxStrip() {
        // 复现真机：DisplayInfo 逻辑尺寸 2400x1080 但 rotation 字段滞后为 0。
        val snapshot = VirtualDisplaySnapshot(active = true, displayId = 2, width = 1080, height = 2400)
            .withDisplayGeometry(
                physicalWidth = 1080,
                physicalHeight = 2400,
                displayRotation = 0,
                reportedLogicalWidth = 2400,
                reportedLogicalHeight = 1080,
                displayFlags = CanvasRoutingPolicy.DISPLAY_FLAG_ROTATES_WITH_CONTENT,
            )
        assertEquals(2400, snapshot.width)
        assertEquals(1080, snapshot.height)
        assertEquals(Surface.ROTATION_90, snapshot.displayRotation)

        val frameTransform = VirtualDisplayGeometry.resolveFrameTransform(
            bufferWidth = 1080,
            bufferHeight = 2400,
            physicalWidth = 1080,
            physicalHeight = 2400,
            logicalWidth = snapshot.width,
            logicalHeight = snapshot.height,
            displayRotation = snapshot.displayRotation,
            rotatesWithContent = true,
        )
        assertEquals(270, frameTransform.rotateClockwiseDegrees)
        val frameAspect = frameTransform.outputWidth.toFloat() / frameTransform.outputHeight.toFloat()
        assertEquals(snapshot.aspectRatio, frameAspect, 0.001f)

        val layout = VirtualDisplayStageGeometry.resolveLayout(
            viewport = landscapeViewport,
            metrics = metrics,
            aspectRatio = snapshot.aspectRatio,
        )
        assertTrue(layout.stageWidthPx > 296f * 3f)
        val canvasAspect = layout.canvasWidthPx / layout.canvasHeightPx
        assertEquals(snapshot.aspectRatio, canvasAspect, 0.002f)
        // 画面比例与舞台画布完全一致，ContentScale.Fit 不会产生顶部横条/下方大片黑边。
        assertEquals(canvasAspect, frameAspect, 0.002f)

        // 若系统固定自然缓冲并做 letterbox，归一化后的帧同样输出逻辑横屏比例。
        val letterboxed = VirtualDisplayGeometry.resolveFrameTransform(
            bufferWidth = 1080,
            bufferHeight = 2400,
            physicalWidth = 1080,
            physicalHeight = 2400,
            logicalWidth = snapshot.width,
            logicalHeight = snapshot.height,
            displayRotation = snapshot.displayRotation,
            rotatesWithContent = false,
        )
        assertTrue(letterboxed.letterboxed)
        assertEquals(snapshot.width, letterboxed.outputWidth)
        assertEquals(snapshot.height, letterboxed.outputHeight)
    }

    @Test
    fun landscapeTargetInitialSnapshotIsLandscapeBeforeFirstFrameAndStageMatchesForcedFrame() {
        val snapshot = VirtualDisplaySnapshot(
            active = true,
            displayId = 2,
            width = 1080,
            height = 2400,
            appName = "LimbusCompany",
        ).prepareForTargetLaunch(
            appName = "LimbusCompany",
            packageName = "com.example.limbus",
            physicalWidth = 1080,
            physicalHeight = 2400,
            targetOrientationHint = VirtualDisplayGeometry.OrientationHint.LANDSCAPE,
            displayRotation = 0,
            reportedLogicalWidth = 1080,
            reportedLogicalHeight = 2400,
            displayFlags = CanvasRoutingPolicy.DISPLAY_FLAG_ROTATES_WITH_CONTENT,
        )
        assertEquals(2400, snapshot.width)
        assertEquals(1080, snapshot.height)
        assertEquals(Surface.ROTATION_90, snapshot.displayRotation)
        assertEquals(null, snapshot.frame)

        val layout = VirtualDisplayStageGeometry.resolveLayout(
            viewport = landscapeViewport,
            metrics = metrics,
            aspectRatio = snapshot.aspectRatio,
        )
        assertTrue(layout.stageWidthPx > 296f * 3f)
        assertEquals(snapshot.aspectRatio, layout.canvasWidthPx / layout.canvasHeightPx, 0.002f)

        val transform = VirtualDisplayGeometry.resolveFrameTransform(
            bufferWidth = 1080,
            bufferHeight = 2400,
            physicalWidth = 1080,
            physicalHeight = 2400,
            logicalWidth = snapshot.width,
            logicalHeight = snapshot.height,
            displayRotation = snapshot.displayRotation,
            rotatesWithContent = true,
            targetOrientationHint = VirtualDisplayGeometry.OrientationHint.LANDSCAPE,
            geometryForcedByHint = true,
        )
        assertTrue(transform.letterboxed)
        assertEquals(0, transform.rotateClockwiseDegrees)
        assertEquals(snapshot.width, transform.outputWidth)
        assertEquals(snapshot.height, transform.outputHeight)
        assertEquals(
            snapshot.aspectRatio,
            transform.outputWidth.toFloat() / transform.outputHeight.toFloat(),
            0.001f,
        )
    }

    @Test
    fun microLensSwapsDimensionsForLandscapePreview() {
        assertEquals(18f to 32f, VirtualDisplayStageGeometry.microLensSizeDp(0.45f))
        assertEquals(18f to 32f, VirtualDisplayStageGeometry.microLensSizeDp(1f))
        assertEquals(32f to 18f, VirtualDisplayStageGeometry.microLensSizeDp(2400f / 1080f))
    }
}
