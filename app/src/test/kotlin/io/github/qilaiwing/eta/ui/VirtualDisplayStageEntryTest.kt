package io.github.qilaiwing.eta.ui

import android.app.Application
import android.content.Intent
import android.os.Looper
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayController
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplaySnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class VirtualDisplayStageEntryTest {

    @After
    fun tearDown() {
        setControllerSnapshot(VirtualDisplaySnapshot.Inactive)
        ShadowToast.reset()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun entryDecisionPrefersStageThenConversationThenEndedFallback() {
        assertEquals(
            VirtualDisplayStageEntryDecision.OpenStage,
            VirtualDisplayStageEntryPolicy.resolve(
                snapshotActive = true,
                conversationId = "conv-1",
                stageOpened = true,
            ),
        )
        assertEquals(
            VirtualDisplayStageEntryDecision.OpenConversation("conv-1", showPermissionHint = true),
            VirtualDisplayStageEntryPolicy.resolve(
                snapshotActive = true,
                conversationId = " conv-1 ",
                stageOpened = false,
            ),
        )
        assertEquals(
            VirtualDisplayStageEntryDecision.OpenHome(showPermissionHint = true),
            VirtualDisplayStageEntryPolicy.resolve(
                snapshotActive = true,
                conversationId = null,
                stageOpened = false,
            ),
        )
        assertEquals(
            VirtualDisplayStageEntryDecision.OpenConversation("conv-1", showPermissionHint = false),
            VirtualDisplayStageEntryPolicy.resolve(
                snapshotActive = false,
                conversationId = "conv-1",
                stageOpened = false,
            ),
        )
        assertEquals(
            VirtualDisplayStageEntryDecision.Ended,
            VirtualDisplayStageEntryPolicy.resolve(
                snapshotActive = false,
                conversationId = "   ",
                stageOpened = false,
            ),
        )
    }

    @Test
    fun inactiveEntryWithConversationFallsBackToMainConversation() {
        val context = RuntimeEnvironment.getApplication()
        setControllerSnapshot(VirtualDisplaySnapshot.Inactive)
        val controller = Robolectric.buildActivity(
            VirtualDisplayStageEntryActivity::class.java,
            VirtualDisplayStageEntryActivity.intent(context, "conv-fallback"),
        ).create()
        try {
            val started = shadowOf(controller.get()).nextStartedActivity
            assertEquals(MainActivity.ACTION_OPEN_CONVERSATION_ID, started.action)
            assertEquals("conv-fallback", started.getStringExtra(MainActivity.EXTRA_CONVERSATION_ID))
            assertTrue(controller.get().isFinishing)
            assertEquals(null, ShadowToast.getTextOfLatestToast())
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun inactiveEntryWithoutConversationShowsEndedToastAndFinishes() {
        val context = RuntimeEnvironment.getApplication()
        setControllerSnapshot(VirtualDisplaySnapshot.Inactive)
        val controller = Robolectric.buildActivity(
            VirtualDisplayStageEntryActivity::class.java,
            VirtualDisplayStageEntryActivity.intent(context, null),
        ).create()
        try {
            assertEquals(
                context.getString(R.string.virtual_display_stage_ended),
                ShadowToast.getTextOfLatestToast(),
            )
            assertTrue(controller.get().isFinishing)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun activeEntryWithoutRuntimeOrOverlayFallsBackToConversationWithPermissionHint() {
        val context = RuntimeEnvironment.getApplication()
        setControllerSnapshot(VirtualDisplaySnapshot(active = true, displayId = 2, appName = "LimbusCompany"))
        val controller = Robolectric.buildActivity(
            VirtualDisplayStageEntryActivity::class.java,
            VirtualDisplayStageEntryActivity.intent(context, "conv-permission"),
        ).create()
        try {
            shadowOf(Looper.getMainLooper()).idle()
            val started = shadowOf(controller.get()).nextStartedActivity
            assertEquals(MainActivity.ACTION_OPEN_CONVERSATION_ID, started.action)
            assertEquals("conv-permission", started.getStringExtra(MainActivity.EXTRA_CONVERSATION_ID))
            assertEquals(
                context.getString(R.string.virtual_display_stage_permission_required),
                ShadowToast.getTextOfLatestToast(),
            )
            assertTrue(controller.get().isFinishing)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun activeEntryWithoutConversationAndWithoutRuntimeOpensMainWithHint() {
        val context = RuntimeEnvironment.getApplication()
        setControllerSnapshot(VirtualDisplaySnapshot(active = true, displayId = 2, appName = "LimbusCompany"))
        val controller = Robolectric.buildActivity(
            VirtualDisplayStageEntryActivity::class.java,
            VirtualDisplayStageEntryActivity.intent(context, null),
        ).create()
        try {
            shadowOf(Looper.getMainLooper()).idle()
            val started = shadowOf(controller.get()).nextStartedActivity
            assertEquals(Intent.ACTION_MAIN, started.action)
            assertTrue(started.hasCategory(Intent.CATEGORY_LAUNCHER))
            assertEquals(
                context.getString(R.string.virtual_display_stage_permission_required),
                ShadowToast.getTextOfLatestToast(),
            )
            assertFalse(started.hasExtra(MainActivity.EXTRA_CONVERSATION_ID))
        } finally {
            controller.destroy()
        }
    }

    private fun setControllerSnapshot(snapshot: VirtualDisplaySnapshot) {
        val field = VirtualDisplayController::class.java.getDeclaredField("mutableSnapshots").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val flow = field.get(VirtualDisplayController) as MutableStateFlow<VirtualDisplaySnapshot>
        flow.value = snapshot
    }
}
