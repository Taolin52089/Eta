package io.github.qilaiwing.eta.agent.runtime

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Looper
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.overlay.AgentOverlayStatus
import io.github.qilaiwing.eta.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AgentExecutionServiceTest {
    @Before
    fun resetNotificationState() {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(true)
        AgentExecutionService.updatePendingUserForms(context, emptyList())
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun clearNotificationState() {
        val context = RuntimeEnvironment.getApplication()
        shadowOf(context.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(true)
        AgentExecutionService.updatePendingUserForms(context, emptyList())
        AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0)
        AgentExecutionService.updateBackgroundCommands(emptyList())
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    @Config(sdk = [34, 36])
    fun agentRunPromotionEndsWhileTerminalSessionRemains() {
        val context = RuntimeEnvironment.getApplication()
        val leaseId = "test:terminal-session"
        assertTrue(AgentExecutionService.acquire(context, leaseId) {})
        AgentExecutionService.updateRunStatus(context, AgentOverlayStatus.Reasoning, activeRunCount = 1)
        shadowOf(Looper.getMainLooper()).idle()
        val controller = Robolectric.buildService(AgentExecutionService::class.java).create()
        try {
            val notification = requireNotNull(shadowOf(controller.get()).lastForegroundNotification)
            assertEquals(Build.VERSION.SDK_INT >= 36, notification.extras.getBoolean("android.requestPromotedOngoing"))
            if (Build.VERSION.SDK_INT >= 36) {
                assertNull(notification.extras.getString(Notification.EXTRA_TEMPLATE))
                assertLiveUpdateEligible(notification)
                assertEquals(context.getString(R.string.overlay_reasoning), notification.extras.getString("android.shortCriticalText"))
                assertNull(notification.getLargeIcon())
            }

            AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0)
            shadowOf(Looper.getMainLooper()).idle()
            val remaining = context.getSystemService(NotificationManager::class.java).activeNotifications.single().notification
            assertFalse(remaining.extras.getBoolean("android.requestPromotedOngoing"))
            assertNull(remaining.extras.getString("android.shortCriticalText"))
            assertNull(remaining.getLargeIcon())
            assertTrue(remaining.flags and Notification.FLAG_ONGOING_EVENT != 0)
        } finally {
            AgentExecutionService.release(leaseId)
            shadowOf(Looper.getMainLooper()).idle()
            controller.destroy()
        }
    }

    @Test
    fun foregroundExecutionUsesOnlyServiceTypesSupportedByThePlatform() {
        val controller = Robolectric.buildService(AgentExecutionService::class.java).create()
        try {
            val service = controller.get()
            assertNotNull(shadowOf(service).lastForegroundNotification)
            assertEquals(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                service.foregroundServiceType,
            )
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(sdk = [36])
    fun liveUpdateSeparatesTaskProgressAndChipWithTargetConversationIntent() {
        val context = RuntimeEnvironment.getApplication()
        val leaseId = "test:title-run"
        assertTrue(AgentExecutionService.acquire(context, leaseId) {})
        AgentExecutionService.updateRunStatus(
            context = context,
            status = AgentOverlayStatus.RunningTool("tap_element"),
            activeRunCount = 1,
            conversationId = "conv-42",
            taskTitle = MODEL_TITLE,
        )
        shadowOf(Looper.getMainLooper()).idle()
        val controller = Robolectric.buildService(AgentExecutionService::class.java).create()
        try {
            val notification = requireNotNull(shadowOf(controller.get()).lastForegroundNotification)
            assertNull(notification.extras.getString(Notification.EXTRA_TEMPLATE))
            assertLiveUpdateEligible(notification)
            assertEquals(MODEL_TITLE, notification.title())
            val expectedText = context.getString(R.string.tool_tap_element)
            assertEquals(expectedText, notification.text())
            assertNull(notification.getLargeIcon())
            // 不启用 Chronometer，避免 ColorOS 流体云用计时器独占正文槽位导致动作文案消失。
            assertFalse(notification.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
            assertFalse(notification.extras.getBoolean(Notification.EXTRA_SHOW_WHEN))
            assertEquals(context.getString(R.string.execution_chip_running), notification.extras.getString("android.shortCriticalText"))
            assertTrue(notification.actions.isNullOrEmpty())
            assertEquals(Notification.VISIBILITY_PRIVATE, notification.visibility)
            val publicVersion = requireNotNull(notification.publicVersion)
            assertEquals(MODEL_TITLE, publicVersion.title())
            assertEquals(expectedText, publicVersion.text())
            val launchIntent = shadowOf(notification.contentIntent).savedIntent
            assertEquals(MainActivity.ACTION_OPEN_CONVERSATION_ID, launchIntent.action)
            assertEquals("conv-42", launchIntent.getStringExtra(MainActivity.EXTRA_CONVERSATION_ID))

            // GUI 悬浮胶囊接管顶部时，撤销 Live Update 提升，仅保留普通前台通知。
            AgentExecutionService.updateRunStatus(
                context = context,
                status = AgentOverlayStatus.RunningTool("tap_element"),
                activeRunCount = 1,
                conversationId = "conv-42",
                taskTitle = MODEL_TITLE,
                suppressLiveUpdate = true,
            )
            shadowOf(Looper.getMainLooper()).idle()
            val demoted = activeNotification(context)
            assertFalse(demoted.extras.getBoolean("android.requestPromotedOngoing"))
            assertNull(demoted.extras.getString("android.shortCriticalText"))
            assertEquals(MODEL_TITLE, demoted.title())
            assertTrue(demoted.flags and Notification.FLAG_ONGOING_EVENT != 0)

            // 可见浮窗消失后恢复提升：仍复用同一通知 ID，且标题/正文/胶囊/提升字段完整。
            AgentExecutionService.updateRunStatus(
                context = context,
                status = AgentOverlayStatus.RunningTool("tap_element"),
                activeRunCount = 1,
                conversationId = "conv-42",
                taskTitle = MODEL_TITLE,
                suppressLiveUpdate = false,
            )
            shadowOf(Looper.getMainLooper()).idle()
            val restored = activeNotification(context)
            assertEquals(1107, context.getSystemService(NotificationManager::class.java).activeNotifications.single().id)
            assertLiveUpdateEligible(restored)
            assertEquals(MODEL_TITLE, restored.title())
            assertEquals(expectedText, restored.text())
            assertEquals(context.getString(R.string.execution_chip_running), restored.extras.getString("android.shortCriticalText"))
        } finally {
            AgentExecutionService.release(leaseId)
            shadowOf(Looper.getMainLooper()).idle()
            controller.destroy()
        }
    }

    @Test
    @Config(sdk = [36])
    fun pendingUserFormKeepsPromotionEvenWhenLiveUpdateIsSuppressed() {
        val context = RuntimeEnvironment.getApplication()
        val notice = PendingUserFormNotice(
            conversationId = "conv-form",
            requestId = "run-form:call-form",
            title = "选择部署方案",
            questionCount = 1,
        )
        val leaseId = "test:suppressed-form"
        assertTrue(AgentExecutionService.acquire(context, leaseId) {})
        AgentExecutionService.updatePendingUserForms(context, listOf(notice))
        AgentExecutionService.updateRunStatus(
            context = context,
            status = null,
            activeRunCount = 0,
            suppressLiveUpdate = true,
        )
        shadowOf(Looper.getMainLooper()).idle()
        val controller = Robolectric.buildService(AgentExecutionService::class.java).create()
        try {
            val notification = requireNotNull(shadowOf(controller.get()).lastForegroundNotification)
            assertEquals(context.getString(R.string.execution_form_waiting_title), notification.title())
            assertEquals(
                context.getString(R.string.execution_chip_waiting_form),
                notification.extras.getString("android.shortCriticalText"),
            )
            assertTrue(notification.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
        } finally {
            AgentExecutionService.updatePendingUserForms(context, emptyList())
            AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0)
            AgentExecutionService.release(leaseId)
            shadowOf(Looper.getMainLooper()).idle()
            controller.destroy()
        }
    }

    @Test
    @Config(sdk = [36])
    fun lockScreenKeepsModelTitleAndRedactsBackgroundCommandText() {
        val context = RuntimeEnvironment.getApplication()
        val leaseId = "test:lock-screen"
        assertTrue(AgentExecutionService.acquire(context, leaseId) {})
        AgentExecutionService.updateRunStatus(
            context = context,
            status = AgentOverlayStatus.RunningTool("web_search"),
            activeRunCount = 1,
            taskTitle = MODEL_TITLE,
        )
        shadowOf(Looper.getMainLooper()).idle()
        val controller = Robolectric.buildService(AgentExecutionService::class.java).create()
        try {
            context.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
            shadowOf(Looper.getMainLooper()).idle()
            val lockedRun = activeNotification(context)
            assertEquals(MODEL_TITLE, lockedRun.title())
            assertEquals(context.getString(R.string.tool_web_search), lockedRun.text())
            assertLiveUpdateEligible(lockedRun)

            // 切回仅后台命令的普通通知时，息屏态仍隐藏原始命令文本，解锁后恢复。
            AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0)
            AgentExecutionService.updateBackgroundCommands(listOf("logcat -f /data/local/tmp/eta/test.log"))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(context.getString(R.string.execution_bg_cmd_open_hint), activeNotification(context).text())

            context.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("logcat -f /data/local/tmp/eta/test.log", activeNotification(context).text())
        } finally {
            AgentExecutionService.updateBackgroundCommands(emptyList())
            AgentExecutionService.release(leaseId)
            shadowOf(Looper.getMainLooper()).idle()
            controller.destroy()
        }
    }

    @Test
    @Config(sdk = [36])
    fun multipleRunsUseTaskCountAsTitle() {
        val context = RuntimeEnvironment.getApplication()
        val content = ExecutionNotificationContent.of(context.resources, AgentOverlayStatus.GeneratingAnswer, 3, MODEL_TITLE)
        assertEquals(context.resources.getQuantityString(R.plurals.execution_title_tasks, 3, 3), content.title)
        assertEquals(content.title, content.publicTitle)
        assertEquals(context.getString(R.string.overlay_generating_answer), content.text)
        assertEquals(context.getString(R.string.execution_chip_answering), content.chipText)
    }

    @Test
    @Config(sdk = [36])
    fun pendingUserFormContentTakesPriorityOnlyAfterRunEndsAndRedactsLockScreen() {
        val context = RuntimeEnvironment.getApplication()
        val notice = PendingUserFormNotice(
            conversationId = "conv-form",
            requestId = "run-form:call-form",
            title = "选择部署方案\n额外说明",
            questionCount = 2,
        )
        val countText = context.resources.getQuantityString(
            R.plurals.trace_arg_ask_user_question_questions,
            2,
            2,
        )
        val waiting = ExecutionNotificationContent.of(
            resources = context.resources,
            status = null,
            taskCount = 2,
            taskTitle = MODEL_TITLE,
            backgroundCommands = listOf("logcat -f /data/local/tmp/eta/form.log"),
            pendingUserForm = notice,
        )
        assertEquals(ExecutionNotificationContent.Kind.AWAITING_USER_FORM, waiting.kind)
        assertEquals(context.getString(R.string.execution_form_waiting_title), waiting.title)
        assertEquals(
            context.resources.getString(R.string.user_form_header_summary, "选择部署方案", countText),
            waiting.text,
        )
        assertEquals(waiting.title, waiting.publicTitle)
        assertEquals(context.getString(R.string.execution_form_waiting_public_text), waiting.publicText)
        assertEquals(context.getString(R.string.execution_chip_waiting_form), waiting.chipText)

        val blankTitle = ExecutionNotificationContent.of(
            resources = context.resources,
            status = null,
            taskCount = 0,
            taskTitle = "",
            pendingUserForm = notice.copy(title = "  ", questionCount = 1),
        )
        assertTrue(
            blankTitle.text.startsWith(context.getString(R.string.user_form_title_default)),
        )

        // 运行中始终保留运行状态通知，表单提示在 run 结束后接管。
        val running = ExecutionNotificationContent.of(
            resources = context.resources,
            status = AgentOverlayStatus.RunningTool("tap_element"),
            taskCount = 1,
            taskTitle = MODEL_TITLE,
            pendingUserForm = notice,
        )
        assertEquals(ExecutionNotificationContent.Kind.AGENT_RUN, running.kind)
        assertEquals(MODEL_TITLE, running.title)
        val runChip = running.chipText
        assertNotNull(runChip)
        assertTrue(runChip != waiting.chipText)

        // 没有待填表单时，原有后台命令/通用任务通知保持不变。
        val background = ExecutionNotificationContent.of(
            resources = context.resources,
            status = null,
            taskCount = 1,
            taskTitle = MODEL_TITLE,
            backgroundCommands = listOf("logcat -f /data/local/tmp/eta/form.log"),
        )
        assertEquals(ExecutionNotificationContent.Kind.BACKGROUND_COMMANDS, background.kind)
    }

    @Test
    @Config(sdk = [36])
    fun pendingUserFormKeepsLiveUpdateAfterRunEndsAndOpensTargetConversationForm() {
        val context = RuntimeEnvironment.getApplication()
        val notice = PendingUserFormNotice(
            conversationId = "conv-form",
            requestId = "run-form:call-form",
            title = "选择部署方案",
            questionCount = 2,
        )
        val leaseId = "test:pending-form-run"
        // run 期间先登记等待表单：通知仍展示运行进展。
        AgentExecutionService.updatePendingUserForms(context, listOf(notice))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(notice), AgentExecutionService.pendingUserFormsForTest())
        assertTrue(AgentExecutionService.acquire(context, leaseId) {})
        AgentExecutionService.updateRunStatus(
            context = context,
            status = AgentOverlayStatus.RunningTool("tap_element"),
            activeRunCount = 1,
            conversationId = "conv-running",
            taskTitle = MODEL_TITLE,
        )
        shadowOf(Looper.getMainLooper()).idle()
        val controller = Robolectric.buildService(AgentExecutionService::class.java).create()
        try {
            val running = requireNotNull(shadowOf(controller.get()).lastForegroundNotification)
            assertEquals(MODEL_TITLE, running.title())
            assertEquals(context.getString(R.string.tool_tap_element), running.text())
            assertTrue(running.extras.getBoolean("android.requestPromotedOngoing"))
            val runningLaunch = shadowOf(running.contentIntent).savedIntent
            assertEquals("conv-running", runningLaunch.getStringExtra(MainActivity.EXTRA_CONVERSATION_ID))
            assertNull(runningLaunch.getStringExtra(MainActivity.EXTRA_USER_FORM_REQUEST_ID))

            // run 结束后同一实时通知/流体云自然切换为等待填写，并带会话与表单深链。
            AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0)
            AgentExecutionService.release(leaseId)
            shadowOf(Looper.getMainLooper()).idle()
            val waiting = activeNotification(context)
            assertEquals(context.getString(R.string.execution_form_waiting_title), waiting.title())
            assertTrue(waiting.text().orEmpty().contains("选择部署方案"))
            assertTrue(waiting.text().orEmpty().contains("2"))
            assertEquals(
                context.getString(R.string.execution_form_waiting_public_text),
                requireNotNull(waiting.publicVersion).text(),
            )
            assertEquals(
                context.getString(R.string.execution_chip_waiting_form),
                waiting.extras.getString("android.shortCriticalText"),
            )
            assertTrue(waiting.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
            assertTrue(waiting.actions.isNullOrEmpty())
            assertTrue(waiting.flags and Notification.FLAG_ONGOING_EVENT != 0)
            assertEquals(Notification.VISIBILITY_PRIVATE, waiting.visibility)
            val waitingLaunch = shadowOf(waiting.contentIntent).savedIntent
            assertEquals(MainActivity.ACTION_OPEN_CONVERSATION_ID, waitingLaunch.action)
            assertEquals("conv-form", waitingLaunch.getStringExtra(MainActivity.EXTRA_CONVERSATION_ID))
            assertEquals("run-form:call-form", waitingLaunch.getStringExtra(MainActivity.EXTRA_USER_FORM_REQUEST_ID))

            // 提交/跳过/取消后列表清空，通知与前台服务随之撤下。
            AgentExecutionService.updatePendingUserForms(context, emptyList())
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(AgentExecutionService.pendingUserFormsForTest().isEmpty())
            assertTrue(context.getSystemService(NotificationManager::class.java).activeNotifications.isEmpty())
            assertTrue(shadowOf(controller.get()).isForegroundStopped)
        } finally {
            AgentExecutionService.updatePendingUserForms(context, emptyList())
            AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0)
            AgentExecutionService.release(leaseId)
            shadowOf(Looper.getMainLooper()).idle()
            controller.destroy()
        }
    }

    @Test
    @Config(sdk = [36])
    fun pendingUserFormNotificationSilentlyDegradesWhenNotificationsDisabled() {
        val context = RuntimeEnvironment.getApplication()
        val manager = context.getSystemService(NotificationManager::class.java)
        val notice = PendingUserFormNotice(
            conversationId = "conv-form",
            requestId = "run-form:call-form",
            title = "选择部署方案",
            questionCount = 1,
        )
        shadowOf(manager).setNotificationsEnabled(false)
        AgentExecutionService.updatePendingUserForms(context, listOf(notice))
        shadowOf(Looper.getMainLooper()).idle()
        // 无权限/总开关关闭时不启动前台服务、不抛异常，但保留待填表列表供权限恢复后重推。
        assertEquals(listOf(notice), AgentExecutionService.pendingUserFormsForTest())
        assertTrue(manager.activeNotifications.isEmpty())

        val controller = Robolectric.buildService(AgentExecutionService::class.java).create()
        try {
            AgentExecutionService.updatePendingUserForms(context, listOf(notice))
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(shadowOf(controller.get()).isForegroundStopped)
        } finally {
            shadowOf(manager).setNotificationsEnabled(true)
            AgentExecutionService.updatePendingUserForms(context, emptyList())
            shadowOf(Looper.getMainLooper()).idle()
            controller.destroy()
        }
    }

    @Test
    fun modelLabelPrefersDisplayNameAndStripsProviderPrefix() {
        assertEquals("Hy4 Flash", executionModelLabel("Hy4 Flash", "google/hy4-flash"))
        assertEquals("gemini-2.5-flash", executionModelLabel("  ", "models/gemini-2.5-flash"))
        assertEquals("", executionModelLabel("", "  "))
    }

    @Test
    fun taskSummaryUsesFirstLineCollapsedAndTruncatedByCodePoint() {
        assertEquals("", executionTaskSummary(" \n\t "))
        assertEquals("帮我 订票", executionTaskSummary("\n  帮我\t  订票 \n第二行细节"))
        val long = "😀".repeat(60)
        val summary = executionTaskSummary(long)
        assertEquals("😀".repeat(48) + "…", summary)
    }

    /**
     * 逐项核对 Android 16 Live Update 的结构条件；Robolectric 的 aconfig 默认值会让
     * `hasPromotableCharacteristics()` 走旧规格分支，不能代表真实设备。
     */
    private fun assertLiveUpdateEligible(notification: Notification) {
        assertTrue(notification.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertFalse(notification.title().isNullOrBlank())
        assertFalse(notification.text().isNullOrBlank())
        assertNull(notification.extras.getString(Notification.EXTRA_TEMPLATE))
        assertFalse(notification.extras.getBoolean(Notification.EXTRA_COLORIZED))
        assertTrue(notification.flags and Notification.FLAG_GROUP_SUMMARY == 0)
        assertNull(notification.contentView)
        assertNull(notification.bigContentView)
    }

    @Test
    @Config(sdk = [36])
    fun backgroundCommandsDescribeThemselvesAndOpenTheTerminal() {
        val context = RuntimeEnvironment.getApplication()
        val leaseId = "test:background-commands"
        assertTrue(AgentExecutionService.acquire(context, leaseId) {})
        AgentExecutionService.updateBackgroundCommands(listOf("抓取系统日志", "logcat -b all\n-f /data/local/tmp/eta/test.log"))
        shadowOf(Looper.getMainLooper()).idle()
        val controller = Robolectric.buildService(AgentExecutionService::class.java).create()
        try {
            val notification = requireNotNull(shadowOf(controller.get()).lastForegroundNotification)
            assertEquals(context.resources.getQuantityString(R.plurals.execution_bg_cmd_running, 2, 2), notification.title())
            assertEquals("抓取系统日志 · logcat -b all", notification.text())
            assertFalse(notification.extras.getBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING))
            assertEquals(MainActivity.ACTION_OPEN_TERMINAL, shadowOf(notification.contentIntent).savedIntent.action)
            assertEquals(
                listOf(context.getString(R.string.execution_action_open), context.getString(R.string.execution_action_stop)),
                notification.actions.map { it.title.toString() },
            )
            assertEquals(context.getString(R.string.execution_bg_cmd_open_hint), requireNotNull(notification.publicVersion).text())

            // 还有其他任务时停止按钮会一并结束它们，退回通用文案。
            assertTrue(AgentExecutionService.acquire(context, "test:terminal-session") {})
            shadowOf(Looper.getMainLooper()).idle()
            controller.startCommand(0, 2)
            val mixed = activeNotification(context)
            assertEquals(context.getString(R.string.execution_title), mixed.title())
            assertEquals(context.getString(R.string.execution_stop), mixed.actions.single().title.toString())
        } finally {
            AgentExecutionService.updateBackgroundCommands(emptyList())
            AgentExecutionService.release("test:terminal-session")
            AgentExecutionService.release(leaseId)
            shadowOf(Looper.getMainLooper()).idle()
            controller.destroy()
        }
    }

    private fun activeNotification(context: Application): Notification =
        context.getSystemService(NotificationManager::class.java).activeNotifications.single().notification

    private fun Notification.title(): String? = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()

    private fun Notification.text(): String? = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

    private companion object {
        const val MODEL_TITLE = "Hy4 Flash"
    }
}
