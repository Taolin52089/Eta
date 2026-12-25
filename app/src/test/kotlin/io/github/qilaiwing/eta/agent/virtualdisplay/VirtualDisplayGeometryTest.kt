package io.github.qilaiwing.eta.agent.virtualdisplay

import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.view.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VirtualDisplayGeometryTest {

    @Test
    fun snapshotAspectRatioSupportsPortraitAndLandscapeWithoutOldClamp() {
        val portrait = VirtualDisplaySnapshot(width = 1080, height = 2400)
        assertEquals(1080f / 2400f, portrait.aspectRatio, 0.0001f)

        val landscape = VirtualDisplaySnapshot(width = 2400, height = 1080)
        assertEquals(2400f / 1080f, landscape.aspectRatio, 0.0001f)
        assertTrue("landscape aspect must not be clamped to 0.75", landscape.aspectRatio > 1f)

        val square = VirtualDisplaySnapshot(width = 1200, height = 1200)
        assertEquals(1f, square.aspectRatio, 0.0001f)

        assertEquals(VirtualDisplaySnapshot.DEFAULT_ASPECT_RATIO, VirtualDisplaySnapshot(width = 0, height = 0).aspectRatio, 0.0001f)
        assertEquals(VirtualDisplaySnapshot.MAX_ASPECT_RATIO, VirtualDisplaySnapshot(width = 10_000, height = 1).aspectRatio, 0.0001f)
        assertEquals(VirtualDisplaySnapshot.MIN_ASPECT_RATIO, VirtualDisplaySnapshot(width = 1, height = 10_000).aspectRatio, 0.0001f)
    }

    @Test
    fun onDisplayChangedRotationUpdatesSnapshotLogicalSizeAndAspect() {
        val base = VirtualDisplaySnapshot(active = true, displayId = 3, width = 1080, height = 2400)

        val rotated90 = base.withDisplayGeometry(1080, 2400, Surface.ROTATION_90)
        assertEquals(Surface.ROTATION_90, rotated90.displayRotation)
        assertEquals(2400, rotated90.width)
        assertEquals(1080, rotated90.height)
        assertEquals(2400f / 1080f, rotated90.aspectRatio, 0.0001f)

        val rotated180 = base.withDisplayGeometry(1080, 2400, Surface.ROTATION_180)
        assertEquals(Surface.ROTATION_180, rotated180.displayRotation)
        assertEquals(1080, rotated180.width)
        assertEquals(2400, rotated180.height)

        val rotated270 = base.withDisplayGeometry(1080, 2400, Surface.ROTATION_270)
        assertEquals(Surface.ROTATION_270, rotated270.displayRotation)
        assertEquals(2400, rotated270.width)
        assertEquals(1080, rotated270.height)

        val normalized = base.withDisplayGeometry(1080, 2400, 99)
        assertEquals(Surface.ROTATION_0, normalized.displayRotation)
        assertEquals(1080, normalized.width)
        assertEquals(2400, normalized.height)

        // 回到竖屏后宽高恢复。
        val restored = rotated90.withDisplayGeometry(1080, 2400, Surface.ROTATION_0)
        assertEquals(Surface.ROTATION_0, restored.displayRotation)
        assertEquals(1080, restored.width)
        assertEquals(2400, restored.height)
    }

    @Test
    fun rotationDegreesAndInverseRotationMappingMatchDisplaySemantics() {
        assertEquals(0, VirtualDisplayGeometry.rotationDegrees(Surface.ROTATION_0))
        assertEquals(90, VirtualDisplayGeometry.rotationDegrees(Surface.ROTATION_90))
        assertEquals(180, VirtualDisplayGeometry.rotationDegrees(Surface.ROTATION_180))
        assertEquals(270, VirtualDisplayGeometry.rotationDegrees(Surface.ROTATION_270))

        // Display.getRotation 表示逻辑内容顺时针画入自然缓冲的角度，恢复逻辑正向需逆变换。
        assertEquals(0, VirtualDisplayGeometry.clockwiseDegreesToLogical(Surface.ROTATION_0))
        assertEquals(270, VirtualDisplayGeometry.clockwiseDegreesToLogical(Surface.ROTATION_90))
        assertEquals(180, VirtualDisplayGeometry.clockwiseDegreesToLogical(Surface.ROTATION_180))
        assertEquals(90, VirtualDisplayGeometry.clockwiseDegreesToLogical(Surface.ROTATION_270))

        assertTrue(VirtualDisplayGeometry.swapsDimensions(Surface.ROTATION_90))
        assertTrue(VirtualDisplayGeometry.swapsDimensions(Surface.ROTATION_270))
        assertEquals(false, VirtualDisplayGeometry.swapsDimensions(Surface.ROTATION_0))
        assertEquals(false, VirtualDisplayGeometry.swapsDimensions(Surface.ROTATION_180))
    }

    @Test
    fun resolveDisplayGeometryTrustsReportedLogicalSizeAndHandlesStaleRotation() {
        val rotatesFlag = CanvasRoutingPolicy.DISPLAY_FLAG_ROTATES_WITH_CONTENT
        // 真机常见：DisplayInfo 逻辑宽高已 2400x1080，但旧 rotation 仍为 0。
        val staleRotation = VirtualDisplayGeometry.resolveDisplayGeometry(
            physicalWidth = 1080,
            physicalHeight = 2400,
            displayRotation = Surface.ROTATION_0,
            reportedLogicalWidth = 2400,
            reportedLogicalHeight = 1080,
            displayFlags = rotatesFlag,
        )
        assertEquals(2400, staleRotation.logicalWidth)
        assertEquals(1080, staleRotation.logicalHeight)
        assertEquals(Surface.ROTATION_90, staleRotation.rotation)
        assertTrue(staleRotation.rotatesWithContent)

        // rotation 已为 90 但上报逻辑尺寸仍是自然 1080x2400：以 rotation 推导为准。
        val staleSize = VirtualDisplayGeometry.resolveDisplayGeometry(
            physicalWidth = 1080,
            physicalHeight = 2400,
            displayRotation = Surface.ROTATION_90,
            reportedLogicalWidth = 1080,
            reportedLogicalHeight = 2400,
            displayFlags = rotatesFlag,
        )
        assertEquals(2400, staleSize.logicalWidth)
        assertEquals(1080, staleSize.logicalHeight)
        assertEquals(Surface.ROTATION_90, staleSize.rotation)

        val consistent = VirtualDisplayGeometry.resolveDisplayGeometry(
            physicalWidth = 1080,
            physicalHeight = 2400,
            displayRotation = Surface.ROTATION_270,
            reportedLogicalWidth = 2400,
            reportedLogicalHeight = 1080,
            displayFlags = rotatesFlag,
        )
        assertEquals(2400, consistent.logicalWidth)
        assertEquals(1080, consistent.logicalHeight)
        assertEquals(Surface.ROTATION_270, consistent.rotation)

        val snapshot = VirtualDisplaySnapshot(active = true, displayId = 2, width = 1080, height = 2400)
            .withDisplayGeometry(
                physicalWidth = 1080,
                physicalHeight = 2400,
                displayRotation = 0,
                reportedLogicalWidth = 2400,
                reportedLogicalHeight = 1080,
                displayFlags = rotatesFlag,
            )
        assertEquals(2400, snapshot.width)
        assertEquals(1080, snapshot.height)
        assertEquals(Surface.ROTATION_90, snapshot.displayRotation)
        assertEquals(2400f / 1080f, snapshot.aspectRatio, 0.0001f)
    }

    @Test
    fun frameTransformHandlesRotatedNaturalBufferAlreadyOrientedBufferAndLetterbox() {
        // 标准路径：自然缓冲 1080x2400 + rotation 90 + 标志生效 -> 逆旋转 270 输出逻辑 2400x1080。
        val rotated = VirtualDisplayGeometry.resolveFrameTransform(
            bufferWidth = 1080,
            bufferHeight = 2400,
            physicalWidth = 1080,
            physicalHeight = 2400,
            logicalWidth = 2400,
            logicalHeight = 1080,
            displayRotation = Surface.ROTATION_90,
            rotatesWithContent = true,
        )
        assertEquals(270, rotated.rotateClockwiseDegrees)
        assertEquals(2400, rotated.outputWidth)
        assertEquals(1080, rotated.outputHeight)
        assertEquals(false, rotated.letterboxed)
        assertTrue(rotated.cropFull)

        // ROM 已直接输出逻辑方向尺寸 2400x1080：不能二次旋转。
        val alreadyOriented = VirtualDisplayGeometry.resolveFrameTransform(
            bufferWidth = 2400,
            bufferHeight = 1080,
            physicalWidth = 1080,
            physicalHeight = 2400,
            logicalWidth = 2400,
            logicalHeight = 1080,
            displayRotation = Surface.ROTATION_90,
            rotatesWithContent = true,
        )
        assertEquals(0, alreadyOriented.rotateClockwiseDegrees)
        assertEquals(2400, alreadyOriented.outputWidth)
        assertEquals(1080, alreadyOriented.outputHeight)
        assertTrue(alreadyOriented.cropFull)

        // 旋转标志缺失/未生效：固定自然缓冲内是正向 letterbox 内容带（1080x486 居中）。
        val letterboxed = VirtualDisplayGeometry.resolveFrameTransform(
            bufferWidth = 1080,
            bufferHeight = 2400,
            physicalWidth = 1080,
            physicalHeight = 2400,
            logicalWidth = 2400,
            logicalHeight = 1080,
            displayRotation = Surface.ROTATION_90,
            rotatesWithContent = false,
        )
        assertTrue(letterboxed.letterboxed)
        assertEquals(0, letterboxed.rotateClockwiseDegrees)
        assertEquals(1080, letterboxed.cropWidth)
        assertEquals(486, letterboxed.cropHeight)
        assertEquals(0, letterboxed.cropLeft)
        assertEquals((2400 - 486) / 2, letterboxed.cropTop)
        assertEquals(2400, letterboxed.outputWidth)
        assertEquals(1080, letterboxed.outputHeight)

        // 内容实际顶对齐时允许覆盖裁剪顶部。
        val topAnchored = VirtualDisplayGeometry.resolveFrameTransform(
            bufferWidth = 1080,
            bufferHeight = 2400,
            physicalWidth = 1080,
            physicalHeight = 2400,
            logicalWidth = 2400,
            logicalHeight = 1080,
            displayRotation = Surface.ROTATION_90,
            rotatesWithContent = false,
            letterboxTopOverride = 0,
        )
        assertEquals(0, topAnchored.cropTop)
        assertEquals(486, topAnchored.cropHeight)
    }

    @Test
    fun letterboxFrameTransformRemovesTopStripAndBlackAreaByScalingToLogicalLandscape() {
        // 复现真机现象：竖长缓冲 8x16 中只有顶部 8x4 是横屏画面，下方全黑。
        val raw = Bitmap.createBitmap(8, 16, Bitmap.Config.ARGB_8888)
        raw.eraseColor(Color.BLACK)
        val topColor = Color.rgb(0xE0, 0x20, 0x20)
        val bottomColor = Color.rgb(0x20, 0x40, 0xE0)
        for (y in 0 until 4) {
            for (x in 0 until 8) {
                raw.setPixel(x, y, if (y < 2) topColor else bottomColor)
            }
        }
        try {
            val base = VirtualDisplayGeometry.resolveFrameTransform(
                bufferWidth = 8,
                bufferHeight = 16,
                physicalWidth = 8,
                physicalHeight = 16,
                logicalWidth = 16,
                logicalHeight = 8,
                displayRotation = Surface.ROTATION_90,
                rotatesWithContent = false,
            )
            assertTrue(base.letterboxed)
            assertEquals(8, base.cropWidth)
            assertEquals(4, base.cropHeight)
            val detectedTop = VirtualDisplayGeometry.detectLetterboxTop(raw, base)
            assertEquals(0, detectedTop)
            val transform = base.copy(cropTop = detectedTop ?: base.cropTop)
            val logical = VirtualDisplayGeometry.transformFrameBitmap(raw, transform, maxLongSide = null)
            try {
                assertEquals(16, logical.width)
                assertEquals(8, logical.height)
                assertEquals(16f / 8f, logical.width.toFloat() / logical.height.toFloat(), 0.001f)
                // 下方区域必须是横屏画面内容，而不是纯黑留白。
                assertEquals(topColor, logical.getPixel(8, 1))
                assertEquals(bottomColor, logical.getPixel(8, 6))
            } finally {
                logical.recycle()
            }
        } finally {
            raw.recycle()
        }
    }

    @Test
    fun orientationClassificationCoversLandscapePortraitAndUnknown() {
        assertEquals(
            VirtualDisplayGeometry.OrientationHint.LANDSCAPE,
            VirtualDisplayGeometry.classifyScreenOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE),
        )
        assertEquals(
            VirtualDisplayGeometry.OrientationHint.LANDSCAPE,
            VirtualDisplayGeometry.classifyScreenOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE),
        )
        assertEquals(
            VirtualDisplayGeometry.OrientationHint.LANDSCAPE,
            VirtualDisplayGeometry.classifyScreenOrientation(ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE),
        )
        assertEquals(
            VirtualDisplayGeometry.OrientationHint.LANDSCAPE,
            VirtualDisplayGeometry.classifyScreenOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE),
        )
        assertEquals(
            VirtualDisplayGeometry.OrientationHint.PORTRAIT,
            VirtualDisplayGeometry.classifyScreenOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT),
        )
        assertEquals(
            VirtualDisplayGeometry.OrientationHint.PORTRAIT,
            VirtualDisplayGeometry.classifyScreenOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT),
        )
        assertEquals(
            VirtualDisplayGeometry.OrientationHint.PORTRAIT,
            VirtualDisplayGeometry.classifyScreenOrientation(ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT),
        )
        assertEquals(
            VirtualDisplayGeometry.OrientationHint.PORTRAIT,
            VirtualDisplayGeometry.classifyScreenOrientation(ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT),
        )
        for (unknown in listOf(
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            ActivityInfo.SCREEN_ORIENTATION_USER,
            ActivityInfo.SCREEN_ORIENTATION_BEHIND,
            ActivityInfo.SCREEN_ORIENTATION_SENSOR,
            ActivityInfo.SCREEN_ORIENTATION_NOSENSOR,
            ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR,
            ActivityInfo.SCREEN_ORIENTATION_FULL_USER,
            ActivityInfo.SCREEN_ORIENTATION_LOCKED,
        )) {
            assertEquals(
                "orientation=$unknown",
                VirtualDisplayGeometry.OrientationHint.UNKNOWN,
                VirtualDisplayGeometry.classifyScreenOrientation(unknown),
            )
        }
        assertEquals(
            VirtualDisplayGeometry.OrientationHint.LANDSCAPE,
            VirtualDisplayOrientationResolver.resolveOrientationHint(
                listOf(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE),
            ),
        )
        assertEquals(
            VirtualDisplayGeometry.OrientationHint.PORTRAIT,
            VirtualDisplayOrientationResolver.resolveOrientationHint(
                listOf(ActivityInfo.SCREEN_ORIENTATION_SENSOR, ActivityInfo.SCREEN_ORIENTATION_PORTRAIT),
            ),
        )
        assertEquals(
            VirtualDisplayGeometry.OrientationHint.UNKNOWN,
            VirtualDisplayOrientationResolver.resolveOrientationHint(
                listOf(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR),
            ),
        )
    }

    @Test
    fun landscapeTargetSwapsInitialPhysicalSizeAndForcesLandscapeGeometry() {
        assertEquals(
            2400 to 1080,
            VirtualDisplayGeometry.orientedPhysicalSize(1080, 2400, VirtualDisplayGeometry.OrientationHint.LANDSCAPE),
        )
        assertEquals(
            1080 to 2400,
            VirtualDisplayGeometry.orientedPhysicalSize(2400, 1080, VirtualDisplayGeometry.OrientationHint.PORTRAIT),
        )
        assertEquals(
            1080 to 2400,
            VirtualDisplayGeometry.orientedPhysicalSize(1080, 2400, VirtualDisplayGeometry.OrientationHint.UNKNOWN),
        )
        assertTrue(VirtualDisplayGeometry.needsOrientationRebuild(1080, 2400, VirtualDisplayGeometry.OrientationHint.LANDSCAPE))
        assertTrue(!VirtualDisplayGeometry.needsOrientationRebuild(2400, 1080, VirtualDisplayGeometry.OrientationHint.LANDSCAPE))
        assertTrue(VirtualDisplayGeometry.needsOrientationRebuild(2400, 1080, VirtualDisplayGeometry.OrientationHint.PORTRAIT))
        assertTrue(!VirtualDisplayGeometry.needsOrientationRebuild(1080, 2400, VirtualDisplayGeometry.OrientationHint.UNKNOWN))
        assertTrue(!VirtualDisplayGeometry.needsOrientationRebuild(1200, 1200, VirtualDisplayGeometry.OrientationHint.LANDSCAPE))

        // 新建横屏自然屏 2400x1080：直接以 rotation 0 横屏开始，不等待系统旋转。
        val naturalLandscape = VirtualDisplayGeometry.resolveDisplayGeometry(
            physicalWidth = 2400,
            physicalHeight = 1080,
            displayRotation = Surface.ROTATION_0,
            reportedLogicalWidth = 2400,
            reportedLogicalHeight = 1080,
            displayFlags = CanvasRoutingPolicy.DISPLAY_FLAG_ROTATES_WITH_CONTENT,
            targetOrientationHint = VirtualDisplayGeometry.OrientationHint.LANDSCAPE,
        )
        assertEquals(2400, naturalLandscape.logicalWidth)
        assertEquals(1080, naturalLandscape.logicalHeight)
        assertEquals(Surface.ROTATION_0, naturalLandscape.rotation)
        assertEquals(false, naturalLandscape.forcedByHint)

        // 若系统仍把自然横屏反向旋转成竖屏逻辑尺寸，按目标提示纠正回横屏，避免二次交换。
        val wrongRotated = VirtualDisplayGeometry.resolveDisplayGeometry(
            physicalWidth = 2400,
            physicalHeight = 1080,
            displayRotation = Surface.ROTATION_90,
            reportedLogicalWidth = 1080,
            reportedLogicalHeight = 2400,
            displayFlags = CanvasRoutingPolicy.DISPLAY_FLAG_ROTATES_WITH_CONTENT,
            targetOrientationHint = VirtualDisplayGeometry.OrientationHint.LANDSCAPE,
        )
        assertEquals(2400, wrongRotated.logicalWidth)
        assertEquals(1080, wrongRotated.logicalHeight)
        assertEquals(Surface.ROTATION_0, wrongRotated.rotation)
        assertTrue(wrongRotated.forcedByHint)

        // 竖屏自然屏复用给横屏目标且 DisplayInfo 始终 portrait/rotation=0：提示强制横屏 2400x1080。
        val forcedPortrait = VirtualDisplayGeometry.resolveDisplayGeometry(
            physicalWidth = 1080,
            physicalHeight = 2400,
            displayRotation = Surface.ROTATION_0,
            reportedLogicalWidth = 1080,
            reportedLogicalHeight = 2400,
            displayFlags = CanvasRoutingPolicy.DISPLAY_FLAG_ROTATES_WITH_CONTENT,
            targetOrientationHint = VirtualDisplayGeometry.OrientationHint.LANDSCAPE,
        )
        assertEquals(2400, forcedPortrait.logicalWidth)
        assertEquals(1080, forcedPortrait.logicalHeight)
        assertEquals(Surface.ROTATION_90, forcedPortrait.rotation)
        assertTrue(forcedPortrait.forcedByHint)

        val snapshot = VirtualDisplaySnapshot(active = true, displayId = 2, width = 1080, height = 2400)
            .prepareForTargetLaunch(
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
        assertEquals(2400f / 1080f, snapshot.aspectRatio, 0.001f)
    }

    @Test
    fun forcedLandscapeHintCropsPortraitContentBandAndHandlesBlackFrame() {
        val raw = Bitmap.createBitmap(8, 16, Bitmap.Config.ARGB_8888)
        raw.eraseColor(Color.BLACK)
        val bandColor = Color.rgb(0x22, 0xCC, 0x66)
        for (y in 6..9) {
            for (x in 0 until 8) raw.setPixel(x, y, bandColor)
        }
        try {
            val transform = VirtualDisplayGeometry.resolveFrameTransform(
                bufferWidth = 8,
                bufferHeight = 16,
                physicalWidth = 8,
                physicalHeight = 16,
                logicalWidth = 16,
                logicalHeight = 8,
                displayRotation = Surface.ROTATION_90,
                rotatesWithContent = true,
                targetOrientationHint = VirtualDisplayGeometry.OrientationHint.LANDSCAPE,
                geometryForcedByHint = true,
            )
            assertTrue(transform.letterboxed)
            assertEquals(0, transform.rotateClockwiseDegrees)
            assertEquals(8, transform.cropWidth)
            assertEquals(4, transform.cropHeight)
            assertEquals(6, VirtualDisplayGeometry.detectLetterboxTop(raw, transform))
            val logical = VirtualDisplayGeometry.transformFrameBitmap(raw, transform.copy(cropTop = 6), null)
            try {
                assertEquals(16, logical.width)
                assertEquals(8, logical.height)
                assertEquals(bandColor, logical.getPixel(8, 3))
            } finally {
                logical.recycle()
            }
            val preview = VirtualDisplayGeometry.transformPreviewBitmap(raw, transform.copy(cropTop = 6), 480)
            try {
                assertEquals(16, preview.width)
                assertEquals(8, preview.height)
            } finally {
                preview.recycle()
            }

            // 启动页全黑/横条检测失败时，仍按目标方向提示居中裁剪并输出横屏逻辑尺寸。
            val black = Bitmap.createBitmap(8, 16, Bitmap.Config.ARGB_8888)
            black.eraseColor(Color.BLACK)
            try {
                assertEquals(null, VirtualDisplayGeometry.detectContentBounds(black))
                val blackTop = VirtualDisplayGeometry.detectLetterboxTop(black, transform)
                assertEquals(6, blackTop)
                val blackLogical = VirtualDisplayGeometry.transformFrameBitmap(
                    black,
                    transform.copy(cropTop = blackTop ?: transform.cropTop),
                    null,
                )
                try {
                    assertEquals(16, blackLogical.width)
                    assertEquals(8, blackLogical.height)
                } finally {
                    blackLogical.recycle()
                }
            } finally {
                black.recycle()
            }
        } finally {
            raw.recycle()
        }
    }

    @Test
    fun strongContentBandDetectionMatchesPhysicalAspectAndRejectsPortraitBanners() {
        val portraitBuffer = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888)
        portraitBuffer.eraseColor(Color.BLACK)
        // 1080x2400 物理屏中横屏应用 letterbox 内容带约 108x49（比例 2.2）。
        for (y in 95 until 144) {
            for (x in 0 until 108) portraitBuffer.setPixel(x, y, Color.rgb(0x10, 0x40, 0x90))
        }
        try {
            assertEquals(
                VirtualDisplayGeometry.OrientationHint.LANDSCAPE,
                VirtualDisplayGeometry.detectStrongContentBandOrientation(portraitBuffer, 1080, 2400),
            )
        } finally {
            portraitBuffer.recycle()
        }

        val banner = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888)
        banner.eraseColor(Color.BLACK)
        // 竖屏应用顶部横向 Banner 比例约 5.4，不应误判为横屏应用。
        for (y in 10 until 30) {
            for (x in 0 until 108) banner.setPixel(x, y, Color.rgb(0x90, 0x20, 0x20))
        }
        try {
            assertEquals(
                null,
                VirtualDisplayGeometry.detectStrongContentBandOrientation(banner, 1080, 2400),
            )
        } finally {
            banner.recycle()
        }

        val allBlack = Bitmap.createBitmap(108, 240, Bitmap.Config.ARGB_8888)
        allBlack.eraseColor(Color.BLACK)
        try {
            assertEquals(null, VirtualDisplayGeometry.detectStrongContentBandOrientation(allBlack, 1080, 2400))
        } finally {
            allBlack.recycle()
        }
    }

    @Test
    fun geometryPollingContinuesWithoutFramesAndSurvivesExceptions() {
        var refreshes = 0
        repeat(3) {
            assertTrue(
                VirtualDisplayGeometryPolling.runIteration(
                    isActive = { true },
                    isUsable = { true },
                    onUnusable = {},
                    refresh = { refreshes += 1 },
                ),
            )
        }
        assertEquals(3, refreshes)

        var errorType = ""
        val continues = VirtualDisplayGeometryPolling.runIteration(
            isActive = { true },
            isUsable = { true },
            onUnusable = {},
            refresh = { error("reflection failed") },
            onError = { errorType = it.javaClass.simpleName },
        )
        assertTrue(continues)
        assertEquals("IllegalStateException", errorType)

        var unusableCalls = 0
        assertTrue(
            !VirtualDisplayGeometryPolling.runIteration(
                isActive = { true },
                isUsable = { false },
                onUnusable = { unusableCalls += 1 },
                refresh = { error("should not refresh") },
            ),
        )
        assertEquals(1, unusableCalls)
        assertTrue(
            !VirtualDisplayGeometryPolling.runIteration(
                isActive = { false },
                isUsable = { true },
                onUnusable = {},
                refresh = { error("should not refresh") },
            ),
        )
        var usableError = ""
        assertTrue(
            VirtualDisplayGeometryPolling.runIteration(
                isActive = { true },
                isUsable = { error("display lookup failed") },
                onUnusable = {},
                refresh = {},
                onError = { usableError = it.message.orEmpty() },
            ),
        )
        assertEquals("display lookup failed", usableError)
    }

    @Test
    fun bitmapRotationRestoresLogicalUprightOrientationForAllRotations() {
        val physical = Bitmap.createBitmap(2, 4, Bitmap.Config.ARGB_8888)
        val topLeft = Color.rgb(0x11, 0x22, 0x33)
        val topRight = Color.rgb(0x44, 0x55, 0x66)
        val bottomLeft = Color.rgb(0x77, 0x88, 0x99)
        val bottomRight = Color.rgb(0xAA, 0xBB, 0xCC)
        physical.setPixel(0, 0, topLeft)
        physical.setPixel(1, 0, topRight)
        physical.setPixel(0, 3, bottomLeft)
        physical.setPixel(1, 3, bottomRight)

        try {
            val unrotated = VirtualDisplayGeometry.rotateLogicalUpright(physical, Surface.ROTATION_0)
            assertEquals(2, unrotated.width)
            assertEquals(4, unrotated.height)
            assertEquals(topLeft, unrotated.getPixel(0, 0))
            assertEquals(bottomRight, unrotated.getPixel(1, 3))
            unrotated.recycle()

            // ROTATION_90：自然缓冲顺时针 90° 绘制，恢复需顺时针 270°（逆时针 90°）。
            val logical90 = VirtualDisplayGeometry.rotateLogicalUpright(physical, Surface.ROTATION_90)
            assertEquals(4, logical90.width)
            assertEquals(2, logical90.height)
            assertEquals(topRight, logical90.getPixel(0, 0))
            assertEquals(bottomRight, logical90.getPixel(3, 0))
            assertEquals(topLeft, logical90.getPixel(0, 1))
            assertEquals(bottomLeft, logical90.getPixel(3, 1))
            logical90.recycle()

            val logical180 = VirtualDisplayGeometry.rotateLogicalUpright(physical, Surface.ROTATION_180)
            assertEquals(2, logical180.width)
            assertEquals(4, logical180.height)
            assertEquals(bottomRight, logical180.getPixel(0, 0))
            assertEquals(bottomLeft, logical180.getPixel(1, 0))
            assertEquals(topRight, logical180.getPixel(0, 3))
            assertEquals(topLeft, logical180.getPixel(1, 3))
            logical180.recycle()

            // ROTATION_270：恢复需顺时针 90°。
            val logical270 = VirtualDisplayGeometry.rotateLogicalUpright(physical, Surface.ROTATION_270)
            assertEquals(4, logical270.width)
            assertEquals(2, logical270.height)
            assertEquals(bottomLeft, logical270.getPixel(0, 0))
            assertEquals(topLeft, logical270.getPixel(3, 0))
            assertEquals(bottomRight, logical270.getPixel(0, 1))
            assertEquals(topRight, logical270.getPixel(3, 1))
            logical270.recycle()
        } finally {
            physical.recycle()
        }
    }
}
