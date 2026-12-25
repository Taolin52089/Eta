package io.github.qilaiwing.eta.agent.virtualdisplay

import android.graphics.Bitmap
import android.graphics.Color
import android.view.Surface
import androidx.compose.ui.graphics.asImageBitmap
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayGeometry.OrientationHint
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VirtualDisplayControllerRotationTest {

    @After
    fun resetControllerState() {
        setSnapshot(VirtualDisplaySnapshot.Inactive)
        setRawBitmap(null)
        setField("activeDisplayRotation", Surface.ROTATION_0)
        setField("activePhysicalWidth", 0)
        setField("activePhysicalHeight", 0)
        setField("activeLogicalWidth", 0)
        setField("activeLogicalHeight", 0)
        setField("activeRotatesWithContent", false)
        setField("activeGeometryForcedByHint", false)
        setField("activeOrientationHint", OrientationHint.UNKNOWN)
        setField("activeAwaitingStableFrame", false)
        setField("activeTransitionStartedAtElapsedMs", 0L)
        setField("lastFrameLogSignature", "")
    }

    private fun configureGeometry(
        physicalWidth: Int,
        physicalHeight: Int,
        logicalWidth: Int,
        logicalHeight: Int,
        rotation: Int,
        rotatesWithContent: Boolean = true,
        forcedByHint: Boolean = false,
        hint: OrientationHint = OrientationHint.UNKNOWN,
    ) {
        setField("activePhysicalWidth", physicalWidth)
        setField("activePhysicalHeight", physicalHeight)
        setField("activeLogicalWidth", logicalWidth)
        setField("activeLogicalHeight", logicalHeight)
        setField("activeDisplayRotation", rotation)
        setField("activeRotatesWithContent", rotatesWithContent)
        setField("activeGeometryForcedByHint", forcedByHint)
        setField("activeOrientationHint", hint)
    }

    @Test
    fun landscapeSnapshotDrivesTapSwipeAndCanvasTouchNormalizationWithLogicalSize() {
        setSnapshot(
            VirtualDisplaySnapshot(
                active = true,
                displayId = 2,
                width = 2400,
                height = 1080,
                displayRotation = Surface.ROTATION_90,
            ),
        )

        VirtualDisplayController.emitTapEffect(1200, 540)
        val tap = VirtualDisplayController.snapshots.value.touchEffect as VirtualTouchEffect.Tap
        assertEquals(0.5f, tap.normalizedX, 0.001f)
        assertEquals(0.5f, tap.normalizedY, 0.001f)

        VirtualDisplayController.emitSwipeEffect(0, 0, 2400, 1080)
        val swipe = VirtualDisplayController.snapshots.value.touchEffect as VirtualTouchEffect.Swipe
        assertEquals(0f, swipe.startX, 0.001f)
        assertEquals(0f, swipe.startY, 0.001f)
        assertEquals(1f, swipe.endX, 0.001f)
        assertEquals(1f, swipe.endY, 0.001f)

        // 画布触控使用逻辑宽高（2400x1080）反算像素，而不是固定物理宽高（1080x2400）。
        VirtualDisplayController.dispatchUserTapOnCanvas(0.25f, 0.75f, rootAvailable = { false })
        val canvasTap = VirtualDisplayController.snapshots.value.touchEffect as VirtualTouchEffect.Tap
        assertEquals(0.25f, canvasTap.normalizedX, 0.002f)
        assertEquals(0.75f, canvasTap.normalizedY, 0.002f)

        VirtualDisplayController.dispatchUserSwipeOnCanvas(
            startX = 0.1f,
            startY = 0.2f,
            endX = 0.9f,
            endY = 0.8f,
            rootAvailable = { false },
        )
        val canvasSwipe = VirtualDisplayController.snapshots.value.touchEffect as VirtualTouchEffect.Swipe
        assertEquals(0.1f, canvasSwipe.startX, 0.002f)
        assertEquals(0.2f, canvasSwipe.startY, 0.002f)
        assertEquals(0.9f, canvasSwipe.endX, 0.002f)
        assertEquals(0.8f, canvasSwipe.endY, 0.002f)
    }

    @Test
    fun captureScreenshotBitmapRotatesFullResolutionBufferToLogicalUpright() {
        val physical = Bitmap.createBitmap(2, 4, Bitmap.Config.ARGB_8888)
        val topLeft = Color.rgb(0x10, 0x20, 0x30)
        val topRight = Color.rgb(0x40, 0x50, 0x60)
        val bottomLeft = Color.rgb(0x70, 0x80, 0x90)
        val bottomRight = Color.rgb(0xA0, 0xB0, 0xC0)
        physical.setPixel(0, 0, topLeft)
        physical.setPixel(1, 0, topRight)
        physical.setPixel(0, 3, bottomLeft)
        physical.setPixel(1, 3, bottomRight)
        setRawBitmap(physical)
        configureGeometry(
            physicalWidth = 2,
            physicalHeight = 4,
            logicalWidth = 4,
            logicalHeight = 2,
            rotation = Surface.ROTATION_90,
        )
        setSnapshot(
            VirtualDisplaySnapshot(
                active = true,
                displayId = 2,
                width = 4,
                height = 2,
                displayRotation = Surface.ROTATION_90,
            ),
        )
        try {
            val captured = VirtualDisplayController.captureScreenshotBitmap(waitUpToMs = 0L)
            assertNotNull(captured)
            captured!!
            try {
                assertEquals(4, captured.width)
                assertEquals(2, captured.height)
                assertEquals(topRight, captured.getPixel(0, 0))
                assertEquals(bottomRight, captured.getPixel(3, 0))
                assertEquals(topLeft, captured.getPixel(0, 1))
                assertEquals(bottomLeft, captured.getPixel(3, 1))
            } finally {
                captured.recycle()
            }
        } finally {
            setRawBitmap(null)
            physical.recycle()
        }
    }

    @Test
    fun captureScreenshotBitmapReturnsNullWhenNoFrameAndSessionInactive() {
        setSnapshot(VirtualDisplaySnapshot.Inactive)
        assertNull(VirtualDisplayController.captureScreenshotBitmap(waitUpToMs = 0L))
    }

    @Test
    fun previewBitmapMatchesLogicalAspectAndScalesBeforeRotation() {
        val physical = Bitmap.createBitmap(2, 4, Bitmap.Config.ARGB_8888)
        val topLeft = Color.rgb(0x10, 0x20, 0x30)
        val topRight = Color.rgb(0x40, 0x50, 0x60)
        val bottomLeft = Color.rgb(0x70, 0x80, 0x90)
        val bottomRight = Color.rgb(0xA0, 0xB0, 0xC0)
        physical.setPixel(0, 0, topLeft)
        physical.setPixel(1, 0, topRight)
        physical.setPixel(0, 3, bottomLeft)
        physical.setPixel(1, 3, bottomRight)
        val smallTransform = VirtualDisplayGeometry.resolveFrameTransform(
            bufferWidth = 2,
            bufferHeight = 4,
            physicalWidth = 2,
            physicalHeight = 4,
            logicalWidth = 4,
            logicalHeight = 2,
            displayRotation = Surface.ROTATION_90,
            rotatesWithContent = true,
        )
        val smallPreview = VirtualDisplayGeometry.transformPreviewBitmap(physical, smallTransform, 480)
        try {
            assertEquals(4, smallPreview.width)
            assertEquals(2, smallPreview.height)
            assertEquals(topRight, smallPreview.getPixel(0, 0))
            assertEquals(bottomLeft, smallPreview.getPixel(3, 1))
        } finally {
            smallPreview.recycle()
            physical.recycle()
        }

        // 240x600 自然缓冲 + ROTATION_90 -> 逻辑 600x240（比例 2.5），预览长边缩到 480。
        val large = Bitmap.createBitmap(240, 600, Bitmap.Config.ARGB_8888)
        large.eraseColor(topLeft)
        val largeTransform = VirtualDisplayGeometry.resolveFrameTransform(
            bufferWidth = 240,
            bufferHeight = 600,
            physicalWidth = 240,
            physicalHeight = 600,
            logicalWidth = 600,
            logicalHeight = 240,
            displayRotation = Surface.ROTATION_90,
            rotatesWithContent = true,
        )
        val largePreview = VirtualDisplayGeometry.transformPreviewBitmap(large, largeTransform, 480)
        try {
            assertEquals(480, largePreview.width)
            assertEquals(192, largePreview.height)
            assertEquals(2.5f, largePreview.width.toFloat() / largePreview.height.toFloat(), 0.01f)
            assertTrue(maxOf(largePreview.width, largePreview.height) <= 480)
        } finally {
            largePreview.recycle()
            large.recycle()
        }
    }

    @Test
    fun captureScreenshotBitmapCropsLetterboxedPortraitBufferToLogicalLandscape() {
        val raw = Bitmap.createBitmap(8, 16, Bitmap.Config.ARGB_8888)
        raw.eraseColor(Color.BLACK)
        val topColor = Color.rgb(0xE0, 0x20, 0x20)
        val bottomColor = Color.rgb(0x20, 0x40, 0xE0)
        for (y in 0 until 4) {
            for (x in 0 until 8) {
                raw.setPixel(x, y, if (y < 2) topColor else bottomColor)
            }
        }
        setRawBitmap(raw)
        configureGeometry(
            physicalWidth = 8,
            physicalHeight = 16,
            logicalWidth = 16,
            logicalHeight = 8,
            rotation = Surface.ROTATION_90,
            rotatesWithContent = false,
        )
        setSnapshot(
            VirtualDisplaySnapshot(
                active = true,
                displayId = 2,
                width = 16,
                height = 8,
                displayRotation = Surface.ROTATION_90,
            ),
        )
        try {
            val captured = VirtualDisplayController.captureScreenshotBitmap(waitUpToMs = 0L)
            assertNotNull(captured)
            captured!!
            try {
                assertEquals(16, captured.width)
                assertEquals(8, captured.height)
                assertEquals(topColor, captured.getPixel(8, 1))
                assertEquals(bottomColor, captured.getPixel(8, 6))
            } finally {
                captured.recycle()
            }
        } finally {
            setRawBitmap(null)
            raw.recycle()
        }
    }

    @Test
    fun captureScreenshotBitmapForcedLandscapeHintCropsCenteredPortraitContentBand() {
        val raw = Bitmap.createBitmap(8, 16, Bitmap.Config.ARGB_8888)
        raw.eraseColor(Color.BLACK)
        val topColor = Color.rgb(0xD0, 0x30, 0x30)
        val bottomColor = Color.rgb(0x30, 0x50, 0xE0)
        // 居中内容带 rows 6..9（逻辑横屏 16x8，物理缓冲 8x16 -> 内容带高度 4）。
        for (y in 6..9) {
            for (x in 0 until 8) {
                raw.setPixel(x, y, if (y < 8) topColor else bottomColor)
            }
        }
        setRawBitmap(raw)
        configureGeometry(
            physicalWidth = 8,
            physicalHeight = 16,
            logicalWidth = 16,
            logicalHeight = 8,
            rotation = Surface.ROTATION_90,
            rotatesWithContent = true,
            forcedByHint = true,
            hint = OrientationHint.LANDSCAPE,
        )
        setSnapshot(
            VirtualDisplaySnapshot(
                active = true,
                displayId = 2,
                width = 16,
                height = 8,
                displayRotation = Surface.ROTATION_90,
            ),
        )
        try {
            val captured = VirtualDisplayController.captureScreenshotBitmap(waitUpToMs = 0L)
            assertNotNull(captured)
            captured!!
            try {
                assertEquals(16, captured.width)
                assertEquals(8, captured.height)
                assertEquals(topColor, captured.getPixel(8, 1))
                assertEquals(bottomColor, captured.getPixel(8, 6))
            } finally {
                captured.recycle()
            }
        } finally {
            setRawBitmap(null)
            raw.recycle()
        }
    }

    @Test
    fun captureScreenshotBitmapForcedHintNormalizesFullFrameRotatedContent() {
        val raw = Bitmap.createBitmap(8, 16, Bitmap.Config.ARGB_8888)
        val background = Color.rgb(0x02, 0x03, 0x04)
        raw.eraseColor(background)
        val topLeft = Color.rgb(0x10, 0x20, 0x30)
        val topRight = Color.rgb(0x40, 0x50, 0x60)
        val bottomLeft = Color.rgb(0x70, 0x80, 0x90)
        val bottomRight = Color.rgb(0xA0, 0xB0, 0xC0)
        raw.setPixel(0, 0, topLeft)
        raw.setPixel(7, 0, topRight)
        raw.setPixel(0, 15, bottomLeft)
        raw.setPixel(7, 15, bottomRight)
        setRawBitmap(raw)
        configureGeometry(
            physicalWidth = 8,
            physicalHeight = 16,
            logicalWidth = 16,
            logicalHeight = 8,
            rotation = Surface.ROTATION_90,
            rotatesWithContent = true,
            forcedByHint = true,
            hint = OrientationHint.LANDSCAPE,
        )
        setSnapshot(
            VirtualDisplaySnapshot(
                active = true,
                displayId = 2,
                width = 16,
                height = 8,
                displayRotation = Surface.ROTATION_90,
            ),
        )
        try {
            val captured = VirtualDisplayController.captureScreenshotBitmap(waitUpToMs = 0L)
            assertNotNull(captured)
            captured!!
            try {
                assertEquals(16, captured.width)
                assertEquals(8, captured.height)
                assertEquals(topRight, captured.getPixel(0, 0))
                assertEquals(bottomRight, captured.getPixel(15, 0))
                assertEquals(topLeft, captured.getPixel(0, 7))
                assertEquals(bottomLeft, captured.getPixel(15, 7))
            } finally {
                captured.recycle()
            }
        } finally {
            setRawBitmap(null)
            raw.recycle()
        }
    }

    @Test
    fun prepareForTargetLaunchClearsOldPortraitPreviewAndStartsLandscape() {
        val oldFrameBitmap = Bitmap.createBitmap(4, 8, Bitmap.Config.ARGB_8888)
        oldFrameBitmap.eraseColor(Color.BLUE)
        val oldSnapshot = VirtualDisplaySnapshot(
            active = true,
            displayId = 2,
            width = 1080,
            height = 2400,
            displayRotation = Surface.ROTATION_0,
            appName = "哔哩哔哩",
            packageName = "tv.danmaku.bili",
            userControlling = true,
            frame = oldFrameBitmap.asImageBitmap(),
            frameSequence = 9L,
            touchEffect = VirtualTouchEffect.Tap(1L, 1L, 0.5f, 0.5f),
        )
        try {
            val prepared = oldSnapshot.prepareForTargetLaunch(
                appName = "LimbusCompany",
                packageName = "com.example.limbus",
                physicalWidth = 1080,
                physicalHeight = 2400,
                targetOrientationHint = OrientationHint.LANDSCAPE,
                displayRotation = Surface.ROTATION_0,
                reportedLogicalWidth = 1080,
                reportedLogicalHeight = 2400,
                displayFlags = CanvasRoutingPolicy.DISPLAY_FLAG_ROTATES_WITH_CONTENT,
            )
            assertEquals(2400, prepared.width)
            assertEquals(1080, prepared.height)
            assertEquals(Surface.ROTATION_90, prepared.displayRotation)
            assertEquals(2400f / 1080f, prepared.aspectRatio, 0.001f)
            assertEquals("LimbusCompany", prepared.appName)
            assertEquals("com.example.limbus", prepared.packageName)
            assertEquals(null, prepared.frame)
            assertEquals(null, prepared.touchEffect)
            assertEquals(false, prepared.userControlling)
        } finally {
            oldFrameBitmap.recycle()
        }
    }

    private fun setSnapshot(snapshot: VirtualDisplaySnapshot) {
        val field = VirtualDisplayController::class.java.getDeclaredField("mutableSnapshots").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val flow = field.get(VirtualDisplayController) as MutableStateFlow<VirtualDisplaySnapshot>
        flow.value = snapshot
    }

    private fun setRawBitmap(bitmap: Bitmap?) {
        setField("latestRawBitmap", bitmap)
    }

    private fun setField(name: String, value: Any?) {
        VirtualDisplayController::class.java.getDeclaredField(name).apply {
            isAccessible = true
        }.set(VirtualDisplayController, value)
    }
}
