package io.github.qilaiwing.eta.agent.device

import android.view.Surface
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayController
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplaySnapshot
import io.github.qilaiwing.eta.core.AgentLogger
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VirtualDisplayScreenObservationTest {

    @After
    fun resetSnapshot() {
        setSnapshot(VirtualDisplaySnapshot.Inactive)
    }

    @Test
    fun landscapeVirtualDisplayObserveScreenReportsLogicalSizeAndRotation() {
        setSnapshot(
            VirtualDisplaySnapshot(
                active = true,
                displayId = 2,
                width = 2400,
                height = 1080,
                displayRotation = Surface.ROTATION_90,
            ),
        )
        val controller = RootShellDeviceController(
            logger = NoOpLogger,
            rootAvailable = { true },
        )
        try {
            val observation = controller.observe(
                includeScreenshot = false,
                includeUiTree = false,
                maxNodes = 10,
                displayId = 2,
            )
            val json = JSONObject(observation.content)
            assertTrue(json.getBoolean("ok"))
            assertEquals("virtual", json.getString("canvas"))
            assertEquals(2, json.getInt("display_id"))
            assertEquals(90, json.getInt("display_rotation"))
            assertEquals(2400, json.getJSONObject("screen").getInt("width"))
            assertEquals(1080, json.getJSONObject("screen").getInt("height"))
            assertFalse(json.getJSONObject("screenshot").getBoolean("attached"))
        } finally {
            controller.close()
        }
    }

    @Test
    fun landscapeCoordinateSpaceMapsScreenshotPixelsToLogicalScreenPixels() {
        val space = RootShellDeviceController.CoordinateSpace(
            screenWidth = 2400,
            screenHeight = 1080,
            screenshotWidth = 1200,
            screenshotHeight = 540,
        )
        val center = space.fromScreenshot(600, 270)
        assertEquals(1200, center.x)
        assertEquals(540, center.y)
        val bottomRight = space.fromScreenshot(1199, 539)
        assertEquals(2398, bottomRight.x)
        assertEquals(1078, bottomRight.y)
        assertEquals("screen=2400x1080,screenshot=1200x540", space.summary())
    }

    private fun setSnapshot(snapshot: VirtualDisplaySnapshot) {
        val field = VirtualDisplayController::class.java.getDeclaredField("mutableSnapshots").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val flow = field.get(VirtualDisplayController) as MutableStateFlow<VirtualDisplaySnapshot>
        flow.value = snapshot
    }

    private object NoOpLogger : AgentLogger {
        override fun debug(message: () -> String) = Unit
        override fun info(message: String) = Unit
        override fun warn(message: String) = Unit
        override fun error(message: String, throwable: Throwable?) = Unit
    }
}
