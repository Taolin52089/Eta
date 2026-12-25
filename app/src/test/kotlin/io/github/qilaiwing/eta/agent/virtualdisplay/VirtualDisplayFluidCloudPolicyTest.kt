package io.github.qilaiwing.eta.agent.virtualdisplay

import io.github.qilaiwing.eta.config.Prefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VirtualDisplayFluidCloudPolicyTest {

    private val available = FluidCloudAvailability(
        sdkInt = 36,
        notificationsPermissionGranted = true,
        notificationsEnabled = true,
        channelEnabled = true,
        promotedNotificationsAllowed = true,
    )

    @After
    fun tearDown() {
        VirtualDisplayFluidCloud.resetForTest()
        Prefs.initLocal(RuntimeEnvironment.getApplication())
        Prefs.localAgentPreferences()?.edit()
            ?.remove(Prefs.Keys.AGENT_VIRTUAL_DISPLAY_PRESENTATION_MODE)
            ?.commit()
    }

    @Test
    fun presentationModePersistsAcrossPrefsReadsWithFluidCloudDefault() {
        val context = RuntimeEnvironment.getApplication()
        Prefs.initLocal(context)
        val prefs = checkNotNull(Prefs.localAgentPreferences())
        prefs.edit().remove(Prefs.Keys.AGENT_VIRTUAL_DISPLAY_PRESENTATION_MODE).commit()
        assertEquals(VirtualDisplayPresentationMode.FLUID_CLOUD, Prefs.virtualDisplayPresentationMode(prefs))

        assertTrue(
            prefs.edit()
                .putString(
                    Prefs.Keys.AGENT_VIRTUAL_DISPLAY_PRESENTATION_MODE,
                    VirtualDisplayPresentationMode.FLOATING_OVERLAY.wireValue,
                )
                .commit(),
        )
        assertEquals(VirtualDisplayPresentationMode.FLOATING_OVERLAY, Prefs.virtualDisplayPresentationMode(prefs))
        // 重新从同一持久化存储读取（模拟进程重启后加载），值仍保留。
        assertEquals(
            VirtualDisplayPresentationMode.FLOATING_OVERLAY,
            Prefs.virtualDisplayPresentationMode(Prefs.localAgentPreferences()),
        )

        prefs.edit()
            .putString(
                Prefs.Keys.AGENT_VIRTUAL_DISPLAY_PRESENTATION_MODE,
                VirtualDisplayPresentationMode.FLUID_CLOUD.wireValue,
            )
            .commit()
        assertEquals(VirtualDisplayPresentationMode.FLUID_CLOUD, Prefs.virtualDisplayPresentationMode(prefs))
    }

    @Test
    fun fluidCloudActiveVirtualDisplayAllowsPromotionAndHidesOverlay() {
        assertTrue(
            VirtualDisplayPresentationPolicy.shouldUseFluidCloudForVirtualDisplay(
                mode = VirtualDisplayPresentationMode.FLUID_CLOUD,
                virtualDisplayActive = true,
                availability = available,
                dismissedForSession = false,
            ),
        )
        assertFalse(
            VirtualDisplayPresentationPolicy.shouldSuppressLiveUpdate(
                mode = VirtualDisplayPresentationMode.FLUID_CLOUD,
                virtualDisplayActive = true,
                availability = available,
                dismissedForSession = false,
                capsuleVisible = true,
                resultCardVisible = true,
            ),
        )
        assertFalse(
            VirtualDisplayPresentationPolicy.shouldForcePlainNotificationOnFallback(
                mode = VirtualDisplayPresentationMode.FLUID_CLOUD,
                virtualDisplayActive = true,
                availability = available,
                dismissedForSession = false,
            ),
        )
    }

    @Test
    fun floatingOverlayModeKeepsOverlayAndSuppressesPromotionOnlyWhenVisible() {
        assertFalse(
            VirtualDisplayPresentationPolicy.shouldUseFluidCloudForVirtualDisplay(
                mode = VirtualDisplayPresentationMode.FLOATING_OVERLAY,
                virtualDisplayActive = true,
                availability = available,
                dismissedForSession = false,
            ),
        )
        assertTrue(
            VirtualDisplayPresentationPolicy.shouldSuppressLiveUpdate(
                mode = VirtualDisplayPresentationMode.FLOATING_OVERLAY,
                virtualDisplayActive = true,
                availability = available,
                dismissedForSession = false,
                capsuleVisible = true,
                resultCardVisible = false,
            ),
        )
        assertFalse(
            VirtualDisplayPresentationPolicy.shouldSuppressLiveUpdate(
                mode = VirtualDisplayPresentationMode.FLOATING_OVERLAY,
                virtualDisplayActive = true,
                availability = available,
                dismissedForSession = false,
                capsuleVisible = false,
                resultCardVisible = false,
            ),
        )
    }

    @Test
    fun noVirtualDisplayKeepsExistingOverlayAndPromotionBehavior() {
        assertFalse(
            VirtualDisplayPresentationPolicy.shouldUseFluidCloudForVirtualDisplay(
                mode = VirtualDisplayPresentationMode.FLUID_CLOUD,
                virtualDisplayActive = false,
                availability = available,
                dismissedForSession = false,
            ),
        )
        assertFalse(
            VirtualDisplayPresentationPolicy.shouldSuppressLiveUpdate(
                mode = VirtualDisplayPresentationMode.FLUID_CLOUD,
                virtualDisplayActive = false,
                availability = available,
                dismissedForSession = false,
                capsuleVisible = false,
                resultCardVisible = false,
            ),
        )
        assertTrue(
            VirtualDisplayPresentationPolicy.shouldSuppressLiveUpdate(
                mode = VirtualDisplayPresentationMode.FLUID_CLOUD,
                virtualDisplayActive = false,
                availability = available,
                dismissedForSession = false,
                capsuleVisible = true,
                resultCardVisible = false,
            ),
        )
    }

    @Test
    fun unavailableFluidCloudFallsBackToOverlayAndPlainNotification() {
        val unavailableCases = listOf(
            available.copy(sdkInt = 35),
            available.copy(notificationsPermissionGranted = false),
            available.copy(notificationsEnabled = false),
            available.copy(channelEnabled = false),
            available.copy(promotedNotificationsAllowed = false),
        )
        unavailableCases.forEach { availability ->
            assertFalse(availability.isAvailable)
            assertFalse(
                VirtualDisplayPresentationPolicy.shouldUseFluidCloudForVirtualDisplay(
                    mode = VirtualDisplayPresentationMode.FLUID_CLOUD,
                    virtualDisplayActive = true,
                    availability = availability,
                    dismissedForSession = false,
                ),
            )
            assertTrue(
                VirtualDisplayPresentationPolicy.shouldForcePlainNotificationOnFallback(
                    mode = VirtualDisplayPresentationMode.FLUID_CLOUD,
                    virtualDisplayActive = true,
                    availability = availability,
                    dismissedForSession = false,
                ),
            )
            assertTrue(
                VirtualDisplayPresentationPolicy.shouldSuppressLiveUpdate(
                    mode = VirtualDisplayPresentationMode.FLUID_CLOUD,
                    virtualDisplayActive = true,
                    availability = availability,
                    dismissedForSession = false,
                    capsuleVisible = false,
                    resultCardVisible = false,
                ),
            )
        }
    }

    @Test
    fun userDismissedFluidCloudFallsBackForCurrentDisplaySessionOnly() {
        val snapshot = VirtualDisplaySnapshot(active = true, displayId = 2, appName = "LimbusCompany")
        VirtualDisplayFluidCloudFallbackState.markDismissed(2)
        assertTrue(VirtualDisplayFluidCloudFallbackState.isDismissed(snapshot))
        assertFalse(
            VirtualDisplayFluidCloudFallbackState.isDismissed(snapshot.copy(displayId = 3)),
        )
        assertFalse(
            VirtualDisplayFluidCloudFallbackState.isDismissed(snapshot.copy(active = false)),
        )
        assertFalse(
            VirtualDisplayPresentationPolicy.shouldUseFluidCloudForVirtualDisplay(
                mode = VirtualDisplayPresentationMode.FLUID_CLOUD,
                virtualDisplayActive = true,
                availability = available,
                dismissedForSession = VirtualDisplayFluidCloudFallbackState.isDismissed(snapshot),
            ),
        )
        VirtualDisplayFluidCloudFallbackState.clear()
        assertFalse(VirtualDisplayFluidCloudFallbackState.isDismissed(snapshot))
    }
}
