package io.github.qilaiwing.eta.agent.runtime

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.os.Looper
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.overlay.AgentOverlayStatus
import io.github.qilaiwing.eta.agent.virtualdisplay.FluidCloudAvailability
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayController
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayFluidCloud
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayFluidCloudFallbackState
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayPresentationMode
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplaySnapshot
import io.github.qilaiwing.eta.config.Prefs
import io.github.qilaiwing.eta.ui.MainActivity
import io.github.qilaiwing.eta.ui.VirtualDisplayStageEntryActivity
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class VirtualDisplayNotificationTest {

    private lateinit var context: Application

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        shadowOf(context.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(true)
        Prefs.initLocal(context)
        Prefs.localAgentPreferences()?.edit()
            ?.putString(
                Prefs.Keys.AGENT_VIRTUAL_DISPLAY_PRESENTATION_MODE,
                VirtualDisplayPresentationMode.FLUID_CLOUD.wireValue,
            )
            ?.commit()
        VirtualDisplayFluidCloud.resetForTest()
        VirtualDisplayFluidCloud.availabilityProvider = { availableAvailability() }
        setControllerSnapshot(VirtualDisplaySnapshot.Inactive)
        AgentExecutionService.updatePendingUserForms(context, emptyList())
        AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0)
        AgentExecutionService.updateBackgroundCommands(emptyList())
        AgentExecutionService.resetPresentationStateForTest()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        setControllerSnapshot(VirtualDisplaySnapshot.Inactive)
        AgentExecutionService.updatePendingUserForms(context, emptyList())
        AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0)
        AgentExecutionService.updateBackgroundCommands(emptyList())
        AgentExecutionService.resetPresentationStateForTest()
        VirtualDisplayFluidCloud.resetForTest()
        Prefs.localAgentPreferences()?.edit()
            ?.remove(Prefs.Keys.AGENT_VIRTUAL_DISPLAY_PRESENTATION_MODE)
            ?.commit()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun virtualDisplayContentMapsDiscreteStatesAndShowsAppNameWhenLocked() {
        val resources = context.resources
        val running = ExecutionNotificationContent.of(
            resources = resources,
            status = AgentOverlayStatus.RunningTool("tap_element"),
            taskCount = 1,
            taskTitle = "Hy4 Flash",
            virtualDisplay = VirtualDisplayNotice(active = true, appName = "LimbusCompany"),
        )
        assertEquals(ExecutionNotificationContent.Kind.VIRTUAL_DISPLAY, running.kind)
        assertEquals(context.getString(R.string.execution_virtual_display_title), running.title)
        val runningText = context.getString(
            R.string.execution_virtual_display_text,
            "LimbusCompany",
            context.getString(R.string.execution_virtual_display_status_running),
        )
        assertEquals(runningText, running.text)
        assertEquals(running.title, running.publicTitle)
        assertEquals(runningText, running.publicText)
        assertTrue(running.publicText.contains("LimbusCompany"))
        assertTrue(running.chipText?.isNotBlank() == true)
        assertTrue(running.chipText!!.codePointCount(0, running.chipText!!.length) <= 7)

        val takeover = ExecutionNotificationContent.of(
            resources = resources,
            status = null,
            taskCount = 0,
            taskTitle = "",
            virtualDisplay = VirtualDisplayNotice(active = true, appName = "LimbusCompany", userControlling = true),
        )
        val takeoverText = context.getString(
            R.string.execution_virtual_display_text,
            "LimbusCompany",
            context.getString(R.string.execution_virtual_display_status_takeover),
        )
        assertEquals(takeoverText, takeover.text)
        assertEquals(takeover.text, takeover.publicText)
        assertEquals(context.getString(R.string.execution_virtual_display_chip_takeover), takeover.chipText)

        val handoff = ExecutionNotificationContent.of(
            resources = resources,
            status = AgentOverlayStatus.Reasoning,
            taskCount = 1,
            taskTitle = "Model",
            virtualDisplay = VirtualDisplayNotice(active = true, appName = "LimbusCompany", materializingToMain = true),
        )
        val handoffText = context.getString(
            R.string.execution_virtual_display_text,
            "LimbusCompany",
            context.getString(R.string.execution_virtual_display_status_handoff),
        )
        assertEquals(handoffText, handoff.text)
        assertEquals(handoff.text, handoff.publicText)
        assertEquals(context.getString(R.string.execution_virtual_display_chip_handoff), handoff.chipText)

        // 应用名缺失时回退包名，再回退“后台应用”，锁屏正文同样保留应用标识。
        val fallback = ExecutionNotificationContent.of(
            resources = resources,
            status = null,
            taskCount = 0,
            taskTitle = "",
            virtualDisplay = VirtualDisplayNotice(active = true, packageName = "com.example.fallback"),
        )
        assertTrue(fallback.text.contains("com.example.fallback"))
        assertEquals(fallback.text, fallback.publicText)
        val generic = ExecutionNotificationContent.of(
            resources = resources,
            status = null,
            taskCount = 0,
            taskTitle = "",
            virtualDisplay = VirtualDisplayNotice(active = true),
        )
        assertTrue(generic.text.contains(context.getString(R.string.execution_virtual_display_generic_app)))
        assertEquals(generic.text, generic.publicText)

        // 待填表单在 run 结束后仍优先于虚拟屏状态，保持原有表单点击与提示逻辑。
        val formNotice = PendingUserFormNotice(
            conversationId = "conv-form",
            requestId = "run-form:call-form",
            title = "选择部署方案",
            questionCount = 2,
        )
        val form = ExecutionNotificationContent.of(
            resources = resources,
            status = null,
            taskCount = 0,
            taskTitle = "",
            pendingUserForm = formNotice,
            virtualDisplay = VirtualDisplayNotice(active = true, appName = "LimbusCompany"),
        )
        assertEquals(ExecutionNotificationContent.Kind.AWAITING_USER_FORM, form.kind)
        assertEquals(context.getString(R.string.execution_form_waiting_title), form.title)
        assertEquals(context.getString(R.string.execution_chip_waiting_form), form.chipText)
        assertFalse(form.publicText.contains("LimbusCompany"))
    }

    @Test
    fun frameSequenceChangesNeverAlterVirtualDisplayNoticeSignature() {
        val first = VirtualDisplaySnapshot(
            active = true,
            displayId = 2,
            width = 2400,
            height = 1080,
            appName = "LimbusCompany",
            packageName = "com.example.limbus",
            frameSequence = 1L,
        )
        val second = first.copy(frameSequence = 999L)
        val noticeFirst = VirtualDisplayNotice.from(first)
        val noticeSecond = VirtualDisplayNotice.from(second)
        assertEquals(noticeFirst, noticeSecond)
        assertEquals(noticeFirst?.signature(), noticeSecond?.signature())
        assertEquals(
            ExecutionNotificationContent.of(
                context.resources,
                AgentOverlayStatus.RunningTool("tap_element"),
                1,
                "Model",
                virtualDisplay = noticeFirst,
            ),
            ExecutionNotificationContent.of(
                context.resources,
                AgentOverlayStatus.RunningTool("tap_element"),
                1,
                "Model",
                virtualDisplay = noticeSecond,
            ),
        )
        assertNull(VirtualDisplayNotice.from(first.copy(active = false)))
    }

    @Test
    fun activeVirtualDisplayNotificationOpensStageEntryAndShowsAppNameStatusWhenLocked() {
        val leaseId = "test:vd-fluid-cloud"
        assertTrue(AgentExecutionService.acquire(context, leaseId) {})
        val notice = VirtualDisplayNotice(
            active = true,
            appName = "LimbusCompany",
            packageName = "com.example.limbus",
        )
        AgentExecutionService.updateRunStatus(
            context = context,
            status = AgentOverlayStatus.RunningTool("tap_element"),
            activeRunCount = 1,
            conversationId = "conv-42",
            taskTitle = "Hy4 Flash",
            suppressLiveUpdate = false,
            virtualDisplay = notice,
        )
        shadowOf(Looper.getMainLooper()).idle()
        val controller = Robolectric.buildService(AgentExecutionService::class.java).create()
        try {
            val notification = requireNotNull(shadowOf(controller.get()).lastForegroundNotification)
            assertEquals(context.getString(R.string.execution_virtual_display_title), notification.title())
            val runningText = context.getString(
                R.string.execution_virtual_display_text,
                "LimbusCompany",
                context.getString(R.string.execution_virtual_display_status_running),
            )
            assertEquals(runningText, notification.text())
            val publicVersion = requireNotNull(notification.publicVersion)
            assertEquals(notification.title(), publicVersion.title())
            assertEquals(runningText, publicVersion.text())
            assertTrue(publicVersion.title().orEmpty().contains(context.getString(R.string.execution_virtual_display_title)))
            assertTrue(publicVersion.text().orEmpty().contains("LimbusCompany"))
            assertTrue(publicVersion.text().orEmpty().contains(context.getString(R.string.execution_virtual_display_status_running)))
            assertTrue(notification.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
            val chip = notification.extras.getString("android.shortCriticalText")
            assertNotNull(chip)
            assertTrue(chip!!.isNotBlank())
            assertTrue(chip.codePointCount(0, chip.length) <= 7)
            assertTrue(notification.actions.isNullOrEmpty())
            assertFalse(notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))

            val launchIntent = shadowOf(notification.contentIntent).savedIntent
            assertEquals(VirtualDisplayStageEntryActivity.ACTION_OPEN_VIRTUAL_DISPLAY_STAGE, launchIntent.action)
            assertEquals(VirtualDisplayStageEntryActivity::class.java.name, launchIntent.component?.className)
            assertEquals("conv-42", launchIntent.getStringExtra(MainActivity.EXTRA_CONVERSATION_ID))
            val deleteIntent = shadowOf(requireNotNull(notification.deleteIntent)).savedIntent
            assertEquals(AgentExecutionService.ACTION_NOTIFICATION_DISMISSED, deleteIntent.action)

            // 运行中/手动接管中/正在移交主屏：解锁主通知与锁屏 publicVersion 均透出应用名与状态。
            val states = listOf(
                Triple(notice, R.string.execution_virtual_display_status_running, R.string.execution_virtual_display_chip),
                Triple(
                    notice.copy(userControlling = true),
                    R.string.execution_virtual_display_status_takeover,
                    R.string.execution_virtual_display_chip_takeover,
                ),
                Triple(
                    notice.copy(materializingToMain = true),
                    R.string.execution_virtual_display_status_handoff,
                    R.string.execution_virtual_display_chip_handoff,
                ),
            )
            states.forEach { (stateNotice, statusRes, chipRes) ->
                AgentExecutionService.updateRunStatus(
                    context = context,
                    status = AgentOverlayStatus.RunningTool("tap_element"),
                    activeRunCount = 1,
                    conversationId = "conv-42",
                    taskTitle = "Hy4 Flash",
                    virtualDisplay = stateNotice,
                )
                shadowOf(Looper.getMainLooper()).idle()
                val expectedText = context.getString(
                    R.string.execution_virtual_display_text,
                    "LimbusCompany",
                    context.getString(statusRes),
                )
                val unlocked = activeNotification(context)
                assertEquals(expectedText, unlocked.text())
                assertEquals(expectedText, requireNotNull(unlocked.publicVersion).text())
                assertEquals(context.getString(chipRes), unlocked.extras.getString("android.shortCriticalText"))

                context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
                shadowOf(Looper.getMainLooper()).idle()
                val locked = activeNotification(context)
                assertEquals(context.getString(R.string.execution_virtual_display_title), locked.title())
                assertEquals(expectedText, locked.text())
                assertEquals(expectedText, requireNotNull(locked.publicVersion).text())
                assertTrue(locked.publicVersion!!.text().orEmpty().contains("LimbusCompany"))
                assertTrue(locked.publicVersion!!.text().orEmpty().contains(context.getString(statusRes)))
                context.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
                shadowOf(Looper.getMainLooper()).idle()
            }

            // 待填表单在 run 结束后优先展示，点击仍打开会话并带表单 requestId。
            val formNotice = PendingUserFormNotice(
                conversationId = "conv-form",
                requestId = "run-form:call-form",
                title = "选择部署方案",
                questionCount = 1,
            )
            AgentExecutionService.updatePendingUserForms(context, listOf(formNotice))
            AgentExecutionService.updateRunStatus(
                context = context,
                status = null,
                activeRunCount = 0,
                conversationId = "conv-form",
                virtualDisplay = notice,
            )
            shadowOf(Looper.getMainLooper()).idle()
            val formNotification = activeNotification(context)
            assertEquals(context.getString(R.string.execution_form_waiting_title), formNotification.title())
            val formLaunch = shadowOf(formNotification.contentIntent).savedIntent
            assertEquals(MainActivity.ACTION_OPEN_CONVERSATION_ID, formLaunch.action)
            assertEquals("conv-form", formLaunch.getStringExtra(MainActivity.EXTRA_CONVERSATION_ID))
            assertEquals("run-form:call-form", formLaunch.getStringExtra(MainActivity.EXTRA_USER_FORM_REQUEST_ID))

            // 表单清除后虚拟屏流体云通知自然恢复，服务仍保持前台。
            AgentExecutionService.updatePendingUserForms(context, emptyList())
            shadowOf(Looper.getMainLooper()).idle()
            val restored = activeNotification(context)
            assertEquals(context.getString(R.string.execution_virtual_display_title), restored.title())
            assertEquals(
                VirtualDisplayStageEntryActivity.ACTION_OPEN_VIRTUAL_DISPLAY_STAGE,
                shadowOf(restored.contentIntent).savedIntent.action,
            )
            assertFalse(shadowOf(controller.get()).isForegroundStopped)
        } finally {
            AgentExecutionService.updatePendingUserForms(context, emptyList())
            AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0)
            AgentExecutionService.release(leaseId)
            shadowOf(Looper.getMainLooper()).idle()
            controller.destroy()
        }
    }

    @Test
    fun userDismissingFluidCloudMarksCurrentSessionFallbackButNormalRemovalDoesNot() {
        setControllerSnapshot(
            VirtualDisplaySnapshot(active = true, displayId = 2, appName = "LimbusCompany"),
        )
        val leaseId = "test:vd-dismiss"
        assertTrue(AgentExecutionService.acquire(context, leaseId) {})
        val notice = VirtualDisplayNotice(active = true, appName = "LimbusCompany")
        AgentExecutionService.updateRunStatus(
            context = context,
            status = AgentOverlayStatus.RunningTool("tap_element"),
            activeRunCount = 1,
            virtualDisplay = notice,
        )
        shadowOf(Looper.getMainLooper()).idle()
        val controller = Robolectric.buildService(AgentExecutionService::class.java).create()
        try {
            val service = controller.get()
            val dismiss = Intent(context, AgentExecutionService::class.java)
                .setAction(AgentExecutionService.ACTION_NOTIFICATION_DISMISSED)
            service.onStartCommand(dismiss, 0, 1)
            assertTrue(VirtualDisplayFluidCloudFallbackState.isDismissed(VirtualDisplayController.snapshots.value))
            assertEquals(2, VirtualDisplayFluidCloudFallbackState.dismissedDisplayIdForTest())

            // 清除回退标记模拟新会话/新 run 后可重新尝试流体云。
            VirtualDisplayFluidCloudFallbackState.clear()
            // 正常结束导致 stopForeground 移除通知时，前台已停止，不应误记为用户移除。
            AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0)
            AgentExecutionService.release(leaseId)
            shadowOf(Looper.getMainLooper()).idle()
            service.onStartCommand(dismiss, 0, 2)
            assertFalse(VirtualDisplayFluidCloudFallbackState.isDismissed(VirtualDisplayController.snapshots.value))
        } finally {
            VirtualDisplayFluidCloudFallbackState.clear()
            AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0)
            AgentExecutionService.release(leaseId)
            shadowOf(Looper.getMainLooper()).idle()
            controller.destroy()
        }
    }

    @Test
    fun clearingRunAndVirtualDisplayRemovesNotificationAndStopsForegroundService() {
        val leaseId = "test:vd-clear"
        val notice = VirtualDisplayNotice(active = true, appName = "LimbusCompany")
        AgentExecutionService.updateRunStatus(
            context = context,
            status = null,
            activeRunCount = 0,
            taskTitle = "",
            virtualDisplay = notice,
        )
        assertTrue(AgentExecutionService.acquire(context, leaseId) {})
        shadowOf(Looper.getMainLooper()).idle()
        val controller = Robolectric.buildService(AgentExecutionService::class.java).create()
        try {
            assertFalse(context.getSystemService(NotificationManager::class.java).activeNotifications.isEmpty())
            // 模拟终态清理：撤销虚拟屏 notice 与 run 租约后，通知必须从前台/通知栏撤下。
            AgentExecutionService.release(leaseId)
            AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0, virtualDisplay = null)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(context.getSystemService(NotificationManager::class.java).activeNotifications.isEmpty())
            assertTrue(shadowOf(controller.get()).isForegroundStopped)
            assertNull(AgentExecutionService.virtualDisplayNoticeForTest())
        } finally {
            AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0)
            AgentExecutionService.release(leaseId)
            shadowOf(Looper.getMainLooper()).idle()
            controller.destroy()
        }
    }

    @Test
    fun releasingInactiveVirtualDisplayIsIdempotentAndSetsSnapshotInactive() {
        setControllerSnapshot(
            VirtualDisplaySnapshot(active = true, displayId = 2, appName = "LimbusCompany"),
        )
        VirtualDisplayController.release(context)
        assertFalse(VirtualDisplayController.snapshots.value.active)
        VirtualDisplayController.release(context)
        VirtualDisplayController.release(null)
        assertFalse(VirtualDisplayController.snapshots.value.active)
        assertNull(VirtualDisplayNotice.from(VirtualDisplayController.snapshots.value))
    }

    private fun availableAvailability() = FluidCloudAvailability(
        sdkInt = 36,
        notificationsPermissionGranted = true,
        notificationsEnabled = true,
        channelEnabled = true,
        promotedNotificationsAllowed = true,
    )

    private fun activeNotification(context: Application): Notification =
        context.getSystemService(NotificationManager::class.java).activeNotifications.single().notification

    private fun Notification.title(): String? = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()

    private fun Notification.text(): String? = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    private fun setControllerSnapshot(snapshot: VirtualDisplaySnapshot) {
        val field = VirtualDisplayController::class.java.getDeclaredField("mutableSnapshots").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val flow = field.get(VirtualDisplayController) as MutableStateFlow<VirtualDisplaySnapshot>
        flow.value = snapshot
    }
}
