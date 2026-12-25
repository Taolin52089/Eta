package io.github.qilaiwing.eta.agent.runtime

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.MutableState
import androidx.compose.ui.platform.ComposeView
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.overlay.AgentOverlayPhase
import io.github.qilaiwing.eta.agent.overlay.AgentOverlayState
import io.github.qilaiwing.eta.agent.overlay.AgentOverlayStatus
import io.github.qilaiwing.eta.config.Prefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPowerManager
import org.robolectric.shadows.ShadowSettings
import io.github.qilaiwing.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.qilaiwing.eta.agent.runtime.ipc.AgentEvent
import io.github.qilaiwing.eta.agent.virtualdisplay.FluidCloudAvailability
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayController
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayFluidCloud
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayFluidCloudFallbackState
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayPresentationMode
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplaySnapshot
import kotlinx.coroutines.flow.MutableStateFlow

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AgentRuntimeScreenOnTest {
    /** 操作权协调器是进程级的：正常结束的运行不会被服务销毁时取消，需在此关闭，否则后续测试会一直排队等待。 */
    private val guiRuns = mutableListOf<GuiControlCoordinator.RunControl>()

    @After
    fun closeGuiRuns() {
        guiRuns.forEach { it.close() }
        val context = RuntimeEnvironment.getApplication()
        VirtualDisplayFluidCloud.resetForTest()
        VirtualDisplayFluidCloudFallbackState.clear()
        setControllerSnapshot(VirtualDisplaySnapshot.Inactive)
        Prefs.initLocal(context)
        Prefs.localAgentPreferences()?.edit()
            ?.remove(Prefs.Keys.AGENT_VIRTUAL_DISPLAY_PRESENTATION_MODE)
            ?.commit()
        AgentExecutionService.resetPresentationStateForTest()
        AgentExecutionService.updatePendingUserForms(context, emptyList())
        AgentExecutionService.updateRunStatus(context, null, activeRunCount = 0)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun pauseResumeAndCancellationUpdateWindowAndWakeLockState() {
        ShadowPowerManager.reset()
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val session = service.registerRun("active-run").session
            val capsule = ComposeView(service)
            service.overlayHost.capsuleView = capsule

            service.invoke("updateKeepScreenOn")
            assertTrue(AgentRuntimeService.keepScreenOn.value)
            assertTrue(capsule.keepScreenOn)
            val wakeLock = ShadowPowerManager.getLatestWakeLock()
            assertTrue(wakeLock.isHeld)

            service.invokeForRun("requestPause", session.runId)
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(AgentRuntimeService.keepScreenOn.value)
            assertFalse(capsule.keepScreenOn)
            assertFalse(wakeLock.isHeld)

            service.invoke("requestResume")
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(AgentRuntimeService.keepScreenOn.value)
            assertTrue(capsule.keepScreenOn)
            assertTrue(wakeLock.isHeld)

            session.controller.cancel()
            service.invoke("updateKeepScreenOn")
            assertFalse(AgentRuntimeService.keepScreenOn.value)
            assertFalse(capsule.keepScreenOn)
            assertFalse(wakeLock.isHeld)

            service.invoke("requestResume")
            assertFalse(AgentRuntimeService.keepScreenOn.value)
            assertFalse(capsule.keepScreenOn)
            assertFalse(wakeLock.isHeld)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun completedRunStopsKeepingScreenOnBeforeServiceDestruction() {
        ShadowPowerManager.reset()
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val session = service.registerRun("completed-run").session
            service.invoke("updateKeepScreenOn")
            assertTrue(AgentRuntimeService.keepScreenOn.value)
            val wakeLock = ShadowPowerManager.getLatestWakeLock()
            assertTrue(wakeLock.isHeld)

            session.complete(AgentRuntimeWire.RunResult(session.runId, true, "完成"))
            service.invoke("updateKeepScreenOn")
            assertFalse(AgentRuntimeService.keepScreenOn.value)
            assertFalse(wakeLock.isHeld)

            service.invoke("requestResume")
            assertFalse(AgentRuntimeService.keepScreenOn.value)
            assertFalse(wakeLock.isHeld)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun destroyingServiceClearsActiveRunScreenRequestAndReleasesWakeLock() {
        ShadowPowerManager.reset()
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        val wakeLock = try {
            val service = serviceController.get()
            service.registerRun("destroyed-run")
            service.invoke("updateKeepScreenOn")
            assertTrue(AgentRuntimeService.keepScreenOn.value)
            ShadowPowerManager.getLatestWakeLock().also { assertTrue(it.isHeld) }
        } finally {
            serviceController.destroy()
        }
        assertFalse(AgentRuntimeService.keepScreenOn.value)
        assertFalse(wakeLock.isHeld)
    }

    @Test
    fun anyActiveRunKeepsScreenOnRegardlessOfGuiOwnership() {
        ShadowPowerManager.reset()
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val background = service.registerRun("background-run", ownsGui = false).apply {
                overlayState = overlayState.copy(status = AgentOverlayStatus.RunningTool("terminal_job"))
            }
            val guiCoordinator = service.field<GuiControlCoordinator>("guiControl")
            service.assertExecutionStatus(background.overlayState.status, 1)
            assertNull(guiCoordinator.state.value.ownerRunId)
            service.invoke("updateKeepScreenOn")
            assertTrue(AgentRuntimeService.keepScreenOn.value)
            val wakeLock = ShadowPowerManager.getLatestWakeLock()
            assertTrue(wakeLock.isHeld)

            val guiRun = service.registerRun("gui-run", ownsGui = false).apply {
                overlayState = overlayState.copy(status = AgentOverlayStatus.GeneratingAnswer)
            }
            val guiControl = guiCoordinator.openRun(guiRun.runId, guiRun.session.controller)
            guiControl.withAction { }
            service.assertExecutionStatus(AgentOverlayStatus.GeneratingAnswer, 2)
            assertFalse(executionSuppressed())
            assertEquals(guiRun.runId, guiCoordinator.state.value.ownerRunId)
            assertTrue(AgentRuntimeService.keepScreenOn.value)
            assertTrue(wakeLock.isHeld)

            guiControl.release()
            service.assertExecutionStatus(background.overlayState.status, 2)
            assertFalse(executionSuppressed())
            assertNull(guiCoordinator.state.value.ownerRunId)
            assertTrue(AgentRuntimeService.keepScreenOn.value)
            assertTrue(wakeLock.isHeld)

            background.session.complete(AgentRuntimeWire.RunResult(background.runId, true, "完成"))
            service.invoke("updateKeepScreenOn")
            assertTrue(AgentRuntimeService.keepScreenOn.value)
            assertTrue(wakeLock.isHeld)

            guiRun.session.complete(AgentRuntimeWire.RunResult(guiRun.runId, true, "完成"))
            service.invoke("updateKeepScreenOn")
            assertFalse(AgentRuntimeService.keepScreenOn.value)
            assertFalse(wakeLock.isHeld)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun keepScreenOnSettingToggleControlsActiveRunScreenRequest() {
        ShadowPowerManager.reset()
        val context = RuntimeEnvironment.getApplication()
        Prefs.initLocal(context)
        val prefs = checkNotNull(Prefs.localAgentPreferences())
        prefs.edit().putBoolean(Prefs.Keys.AGENT_KEEP_SCREEN_ON_ENABLED, false).commit()

        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            service.registerRun("toggled-run", ownsGui = false)
            service.invoke("updateKeepScreenOn")
            assertFalse(AgentRuntimeService.keepScreenOn.value)
            assertNull(ShadowPowerManager.getLatestWakeLock())

            prefs.edit().putBoolean(Prefs.Keys.AGENT_KEEP_SCREEN_ON_ENABLED, true).commit()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(AgentRuntimeService.keepScreenOn.value)
            val wakeLock = ShadowPowerManager.getLatestWakeLock()
            assertTrue(wakeLock.isHeld)

            prefs.edit().putBoolean(Prefs.Keys.AGENT_KEEP_SCREEN_ON_ENABLED, false).commit()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(AgentRuntimeService.keepScreenOn.value)
            assertFalse(wakeLock.isHeld)
        } finally {
            prefs.edit().remove(Prefs.Keys.AGENT_KEEP_SCREEN_ON_ENABLED).commit()
            serviceController.destroy()
        }
    }

    @Test
    fun cancelledPausedOwnerKeepsTheResumeControlAvailable() {
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val run = service.registerRun("paused-run")
            service.invokeForRun("requestPause", run.runId)
            run.session.controller.cancel()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(service.field<GuiControlCoordinator>("guiControl").state.value.userPaused)
            assertEquals(AgentOverlayPhase.PAUSED, service.overlayHost.overlayState.phase)
            service.invoke("requestResume")
            assertFalse(service.field<GuiControlCoordinator>("guiControl").state.value.userPaused)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun retainedGuiPauseDoesNotPauseBackgroundNotificationOrKeepFinishedRunsPromoted() {
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val guiRun = service.registerRun("paused-run")
            service.invokeForRun("requestPause", guiRun.runId)
            val background = service.registerRun("background-run", ownsGui = false).apply {
                overlayState = overlayState.copy(status = AgentOverlayStatus.RunningTool("terminal_job"))
            }
            service.assertExecutionStatus(AgentOverlayStatus.Paused, 2)

            guiRun.session.controller.cancel()
            guiRun.session.complete(AgentRuntimeWire.RunResult(guiRun.runId, true, "完成"))
            service.assertExecutionStatus(background.overlayState.status, 1)
            val guiCoordinator = service.field<GuiControlCoordinator>("guiControl")
            assertTrue(guiCoordinator.state.value.userPaused)
            assertNull(guiCoordinator.state.value.ownerRunId)
            assertEquals(AgentOverlayPhase.PAUSED, service.overlayHost.overlayState.phase)
            assertTrue(AgentRuntimeService.keepScreenOn.value)

            background.session.complete(AgentRuntimeWire.RunResult(background.runId, true, "完成"))
            service.invoke("updateKeepScreenOn")
            service.assertExecutionStatus(null, 0)
            assertTrue(guiCoordinator.state.value.userPaused)
            assertFalse(AgentRuntimeService.keepScreenOn.value)
        } finally {
            serviceController.destroy()
        }
        assertFalse(GuiControlCoordinator.shared.state.value.userPaused)
    }

    @Test
    fun guiRunWithoutVisibleOverlayKeepsLiveUpdateAcrossReleaseAndFinalizing() {
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val guiCoordinator = service.field<GuiControlCoordinator>("guiControl")
            val guiRun = service.registerRun("gui-only-run", ownsGui = false).apply {
                overlayState = overlayState.copy(status = AgentOverlayStatus.GeneratingAnswer)
            }
            val guiControl = guiCoordinator.openRun(guiRun.runId, guiRun.session.controller).also(guiRuns::add)
            guiControl.withAction { }
            service.assertExecutionStatus(AgentOverlayStatus.GeneratingAnswer, 1)
            assertFalse(executionSuppressed())

            // 未显示任何浮窗时，释放操作权或进入收尾都不应撤销 Live Update 提升。
            guiControl.release()
            shadowOf(Looper.getMainLooper()).idle()
            service.assertExecutionStatus(AgentOverlayStatus.GeneratingAnswer, 1)
            assertFalse(executionSuppressed())

            guiRun.markFinalizing()
            service.assertExecutionStatus(AgentOverlayStatus.GeneratingAnswer, 1)
            assertFalse(executionSuppressed())

            // 只有胶囊真实显示时才与系统顶栏流体云互斥。
            service.overlayHost.capsuleView = ComposeView(service)
            service.assertExecutionStatus(AgentOverlayStatus.GeneratingAnswer, 1)
            assertTrue(executionSuppressed())
            service.overlayHost.removeAmbientWindows()
            service.assertExecutionStatus(AgentOverlayStatus.GeneratingAnswer, 1)
            assertFalse(executionSuppressed())

            guiRun.session.complete(AgentRuntimeWire.RunResult(guiRun.runId, true, "完成"))
            service.assertExecutionStatus(null, 0)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun guiToolsWithoutVisibleOverlayKeepLiveUpdatePromotion() {
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val guiCoordinator = service.field<GuiControlCoordinator>("guiControl")
            val run = service.registerRun("gui-tool-run", ownsGui = false).apply {
                overlayState = overlayState.copy(status = AgentOverlayStatus.Reasoning)
            }
            val guiControl = guiCoordinator.openRun(run.runId, run.session.controller).also(guiRuns::add)
            guiControl.withAction { }
            val tools = listOf("observe_screen", "wait", "tap")
            tools.forEachIndexed { index, name ->
                service.deliverRunEvent(run, AgentEvent.ToolStarted(index + 1, "call-$name", name, "{}"))
                service.deliverRunEvent(
                    run,
                    AgentEvent.ToolFinished(index + 1, "call-$name", name, "完成", 0, 0, success = true),
                )
                service.assertExecutionStatus(run.overlayState.status, 1)
                assertFalse("GUI tool $name must not suppress Live Update", executionSuppressed())
            }
            assertTrue(run.hasUsedGuiOverlay)
            assertFalse(executionSuppressed())

            // 模拟 Eta 聊天页前台移除浮窗后仍保持提升。
            service.overlayHost.capsuleView = ComposeView(service)
            service.assertExecutionStatus(run.overlayState.status, 1)
            assertTrue(executionSuppressed())
            service.overlayHost.removeAmbientWindows()
            service.assertExecutionStatus(run.overlayState.status, 1)
            assertFalse(executionSuppressed())

            guiControl.release()
            shadowOf(Looper.getMainLooper()).idle()
            service.assertExecutionStatus(run.overlayState.status, 1)
            assertFalse(executionSuppressed())

            run.session.complete(AgentRuntimeWire.RunResult(run.runId, true, "完成"))
            service.assertExecutionStatus(null, 0)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun activeVirtualDisplayWithoutVisibleCapsuleKeepsPromotionAndRestoresWhenShown() {
        configurePresentationMode(VirtualDisplayPresentationMode.FLOATING_OVERLAY)
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val run = service.registerRun("virtual-display-run", ownsGui = false).apply {
                overlayState = overlayState.copy(status = AgentOverlayStatus.RunningTool("observe_screen"))
            }
            service.overlayHost.updateVirtualDisplay(
                VirtualDisplaySnapshot(active = true, displayId = 2, width = 2400, height = 1080),
            )
            service.assertExecutionStatus(run.overlayState.status, 1)
            assertFalse("Active virtual display without a visible capsule must not suppress", executionSuppressed())

            service.overlayHost.capsuleView = ComposeView(service)
            service.assertExecutionStatus(run.overlayState.status, 1)
            assertTrue(executionSuppressed())
            service.overlayHost.removeAmbientWindows()
            service.assertExecutionStatus(run.overlayState.status, 1)
            assertFalse(executionSuppressed())

            // 虚拟屏释放/移交主屏后同样恢复提升。
            service.overlayHost.capsuleView = ComposeView(service)
            service.assertExecutionStatus(run.overlayState.status, 1)
            assertTrue(executionSuppressed())
            service.overlayHost.updateVirtualDisplay(VirtualDisplaySnapshot.Inactive)
            service.overlayHost.removeAmbientWindows()
            service.assertExecutionStatus(run.overlayState.status, 1)
            assertFalse(executionSuppressed())

            run.session.complete(AgentRuntimeWire.RunResult(run.runId, true, "完成"))
            service.assertExecutionStatus(null, 0)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun resultCardSuppressesLiveUpdateAndRestoresConcurrentBackgroundRunOnDismiss() {
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val guiCoordinator = service.field<GuiControlCoordinator>("guiControl")
            // 故意先注册 GUI run 再注册纯后台任务，验证释放控制权后不会受入队顺序影响
            val guiRun = service.registerRun("gui-first", ownsGui = false).apply {
                overlayState = overlayState.copy(status = AgentOverlayStatus.GeneratingAnswer)
            }
            val background = service.registerRun("background-second", ownsGui = false).apply {
                overlayState = overlayState.copy(status = AgentOverlayStatus.RunningTool("terminal_job"))
            }
            val guiControl = guiCoordinator.openRun(guiRun.runId, guiRun.session.controller).also(guiRuns::add)
            guiControl.withAction { }
            service.assertExecutionStatus(AgentOverlayStatus.GeneratingAnswer, 2)
            assertFalse(executionSuppressed())

            guiControl.release()
            shadowOf(Looper.getMainLooper()).idle()
            service.assertExecutionStatus(background.overlayState.status, 2)
            assertFalse(executionSuppressed())

            // GUI run 结束并展示结果卡片期间，即使存在并发后台任务也压制灵动岛
            guiRun.session.complete(AgentRuntimeWire.RunResult(guiRun.runId, true, "完成"))
            service.overlayHost.resultCardView = ComposeView(service)
            service.assertExecutionStatus(background.overlayState.status, 1)
            assertTrue(executionSuppressed())

            // 关闭结果卡片后，剩余并发后台任务自动恢复灵动岛提升
            service.invoke("dismissAndStop")
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(service.overlayHost.isResultCardVisible)
            assertFalse(executionSuppressed())

            // 收尾状态不再单独抑制提升；只有可见浮窗才压制。
            background.markFinalizing()
            service.assertExecutionStatus(background.overlayState.status, 1)
            assertFalse(executionSuppressed())

            background.session.complete(AgentRuntimeWire.RunResult(background.runId, true, "完成"))
            service.assertExecutionStatus(null, 0)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun fluidCloudVirtualDisplayHidesOverlayPromotesAndIgnoresFrameOnlyUpdates() {
        configureFluidCloud(available = true)
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val run = service.registerRun("fluid-cloud-run", ownsGui = false)
            val snapshot = VirtualDisplaySnapshot(
                active = true,
                displayId = 2,
                width = 2400,
                height = 1080,
                appName = "LimbusCompany",
                packageName = "com.example.limbus",
            )
            service.overlayHost.capsuleView = ComposeView(service)
            service.overlayHost.resultCardView = ComposeView(service)
            setControllerSnapshot(snapshot)
            shadowOf(Looper.getMainLooper()).idle()

            assertNull("Fluid cloud mode must remove existing capsule/stage", service.overlayHost.capsuleView)
            assertNull("Fluid cloud mode must remove result card overlay", service.overlayHost.resultCardView)
            assertFalse(executionSuppressed())
            val notice = AgentExecutionService.virtualDisplayNoticeForTest()
            assertEquals(true, notice?.active)
            assertEquals("LimbusCompany", notice?.appName)
            assertEquals(run.overlayState.status, AgentExecutionService::class.java.getDeclaredField("runStatus").apply {
                isAccessible = true
            }.get(null))
            val signatureAfterActive = publishedSignature()
            assertTrue(signatureAfterActive.isNotBlank())

            // 仅 frameSequence 变化（逐帧刷新）不得触发通知签名变化。
            setControllerSnapshot(snapshot.copy(frameSequence = 123L))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(signatureAfterActive, publishedSignature())

            // 应用切换/手动接管等离散字段变化会刷新通知内容。
            setControllerSnapshot(snapshot.copy(appName = "哔哩哔哩", frameSequence = 124L))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals("哔哩哔哩", AgentExecutionService.virtualDisplayNoticeForTest()?.appName)
            val signatureAfterRename = publishedSignature()
            assertTrue(signatureAfterRename != signatureAfterActive)
            setControllerSnapshot(snapshot.copy(appName = "哔哩哔哩", userControlling = true, frameSequence = 125L))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(true, AgentExecutionService.virtualDisplayNoticeForTest()?.userControlling)
            assertTrue(publishedSignature() != signatureAfterRename)

            // 切换为悬浮窗模式立即恢复浮窗并抑制 Live Update 提升。
            configurePresentationMode(VirtualDisplayPresentationMode.FLOATING_OVERLAY)
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(AgentExecutionService.virtualDisplayNoticeForTest())
            service.overlayHost.capsuleView = ComposeView(service)
            service.assertExecutionStatus(run.overlayState.status, 1)
            assertTrue(executionSuppressed())
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun fluidCloudUnavailableOrDismissedFallsBackAndCanRetryAfterRecoveryOrSettingChange() {
        configureFluidCloud(available = false)
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val run = service.registerRun("fallback-run", ownsGui = false)
            val snapshot = VirtualDisplaySnapshot(
                active = true,
                displayId = 2,
                width = 2400,
                height = 1080,
                appName = "LimbusCompany",
            )
            service.overlayHost.capsuleView = ComposeView(service)
            setControllerSnapshot(snapshot)
            shadowOf(Looper.getMainLooper()).idle()

            assertNull(AgentExecutionService.virtualDisplayNoticeForTest())
            assertTrue(executionSuppressed())
            assertTrue("Fallback overlay must not remove existing capsule", service.overlayHost.capsuleView != null)

            // 流体云能力恢复后，下一次状态刷新重新切回流云并隐藏浮窗。
            service.overlayHost.capsuleView = ComposeView(service)
            VirtualDisplayFluidCloud.availabilityProvider = { availableAvailability() }
            service.invoke("publishExecutionState")
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(service.overlayHost.capsuleView)
            assertEquals(true, AgentExecutionService.virtualDisplayNoticeForTest()?.active)
            assertFalse(executionSuppressed())

            // 用户移除 Live Update -> 本次虚拟屏会话回退悬浮窗且不重新提升。
            VirtualDisplayFluidCloudFallbackState.markDismissed(2)
            service.invoke("handleVirtualDisplayFluidCloudDismissed")
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(AgentExecutionService.virtualDisplayNoticeForTest())
            assertTrue(executionSuppressed())

            // 切换设置清除回退标记，再切回流云可重新尝试。
            configurePresentationMode(VirtualDisplayPresentationMode.FLOATING_OVERLAY)
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(VirtualDisplayFluidCloudFallbackState.isDismissed(snapshot))
            configurePresentationMode(VirtualDisplayPresentationMode.FLUID_CLOUD)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(true, AgentExecutionService.virtualDisplayNoticeForTest()?.active)
            assertFalse(executionSuppressed())
            assertEquals(run.overlayState.status, AgentExecutionService::class.java.getDeclaredField("runStatus").apply {
                isAccessible = true
            }.get(null))
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun fluidCloudClickOpensTemporaryStageSurvivesRefreshAndCleansUpOnCloseOrLifecycleChange() {
        ShadowSettings.setCanDrawOverlays(true)
        configureFluidCloud(available = true)
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val run = service.registerRun("fluid-stage-run", ownsGui = false)
            val snapshot = VirtualDisplaySnapshot(
                active = true,
                displayId = 2,
                width = 2400,
                height = 1080,
                appName = "LimbusCompany",
                packageName = "com.example.limbus",
            )
            setControllerSnapshot(snapshot)
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(service.overlayHost.isCapsuleVisible)

            var openResult: Boolean? = null
            // 测试中预先放置一个未 attach 的 ComposeView 作为窗口承载，避免 Robolectric 真实 addView/Compose 循环。
            service.overlayHost.capsuleView = ComposeView(service)
            AgentRuntimeService.requestOpenVirtualDisplayStage { openResult = it }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(true, openResult)
            assertTrue(service.overlayHost.isFluidCloudStageOpen)
            assertTrue(service.overlayHost.isCapsuleVisible)
            assertTrue(executionSuppressed())
            assertNull(AgentExecutionService.virtualDisplayNoticeForTest())

            // 逐帧/接管等状态刷新不得立刻移除用户临时展开的舞台。
            setControllerSnapshot(snapshot.copy(frameSequence = 88L, userControlling = true))
            shadowOf(Looper.getMainLooper()).idle()
            service.invoke("publishExecutionState")
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(service.overlayHost.isFluidCloudStageOpen)
            assertTrue(service.overlayHost.isCapsuleVisible)
            assertTrue(executionSuppressed())

            // 收起/关闭后直接移除整个浮窗并恢复流体云 Live Update 提升。
            service.overlayHost.closeFluidCloudStage()
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(service.overlayHost.isFluidCloudStageOpen)
            assertNull(service.overlayHost.capsuleView)
            assertFalse(executionSuppressed())
            assertEquals(true, AgentExecutionService.virtualDisplayNoticeForTest()?.active)

            // 移交主屏（materializing）时清理临时舞台状态，并保留“正在移交主屏”通知直至完成。
            service.overlayHost.capsuleView = ComposeView(service)
            AgentRuntimeService.requestOpenVirtualDisplayStage { openResult = it }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(true, openResult)
            setControllerSnapshot(snapshot.copy(materializingToMain = true))
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(service.overlayHost.isFluidCloudStageOpen)
            assertEquals(true, AgentExecutionService.virtualDisplayNoticeForTest()?.materializingToMain)

            // run 结束（enterFinalState）清理临时舞台，同时释放虚拟屏并撤下流体云通知。
            setControllerSnapshot(snapshot)
            shadowOf(Looper.getMainLooper()).idle()
            service.overlayHost.capsuleView = ComposeView(service)
            AgentRuntimeService.requestOpenVirtualDisplayStage { openResult = it }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(true, openResult)
            assertTrue(service.overlayHost.isFluidCloudStageOpen)
            val result = AgentRuntimeWire.RunResult(run.runId, true, "完成")
            run.session.complete(result)
            service.invoke(
                "enterFinalState",
                AgentOverlayState(
                    phase = AgentOverlayPhase.FINISHED,
                    status = AgentOverlayStatus.ResultReady,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(service.overlayHost.isFluidCloudStageOpen)
            assertNull(service.overlayHost.capsuleView)
            assertFalse(service.overlayHost.virtualDisplayActive)
            assertFalse(VirtualDisplayController.snapshots.value.active)
            assertNull(AgentExecutionService.virtualDisplayNoticeForTest())
            assertNull(service.field<RuntimeRunRegistry.Run>("displayedRun"))

            // 切换设置清理临时舞台状态并应用新策略（关闭测试权限避免触发真实窗口 Compose 挂载）。
            setControllerSnapshot(snapshot)
            shadowOf(Looper.getMainLooper()).idle()
            service.overlayHost.capsuleView = ComposeView(service)
            AgentRuntimeService.requestOpenVirtualDisplayStage { openResult = it }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(true, openResult)
            assertTrue(service.overlayHost.isFluidCloudStageOpen)
            ShadowSettings.setCanDrawOverlays(false)
            configurePresentationMode(VirtualDisplayPresentationMode.FLOATING_OVERLAY)
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(service.overlayHost.isFluidCloudStageOpen)
            assertNull(AgentExecutionService.virtualDisplayNoticeForTest())
        } finally {
            serviceController.destroy()
            ShadowSettings.setCanDrawOverlays(false)
        }
    }

    @Test
    fun fluidCloudTerminalRunReleasesVirtualDisplayAndClearsNotice() {
        configureFluidCloud(available = true)
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val run = service.registerRun("fluid-terminal-run", ownsGui = true)
            service.deliverRunEvent(run, AgentEvent.GuiControlChanged(GuiControlStatus.Acquired))
            val snapshot = VirtualDisplaySnapshot(
                active = true,
                displayId = 2,
                width = 2400,
                height = 1080,
                appName = "LimbusCompany",
                packageName = "com.example.limbus",
            )
            setControllerSnapshot(snapshot)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(true, AgentExecutionService.virtualDisplayNoticeForTest()?.active)
            assertFalse(service.overlayHost.isCapsuleVisible)

            val result = AgentRuntimeWire.RunResult(run.runId, true, "已完成")
            run.session.complete(result)
            service.invokePostTerminalOverlay(run, result)

            assertFalse("终态 run 必须释放虚拟屏", VirtualDisplayController.snapshots.value.active)
            assertFalse(service.overlayHost.virtualDisplayActive)
            assertFalse(service.overlayHost.isFluidCloudStageOpen)
            assertNull(service.overlayHost.capsuleView)
            assertNull(service.overlayHost.resultCardView)
            assertNull(service.field<RuntimeRunRegistry.Run>("displayedRun"))
            assertNull(AgentExecutionService.virtualDisplayNoticeForTest())
            assertFalse(executionSuppressed())
            service.assertExecutionStatus(null, 0)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun fluidCloudTerminalRunDuringHandoffKeepsHandoffNoticeUntilVirtualDisplayEnds() {
        configureFluidCloud(available = true)
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val run = service.registerRun("handoff-terminal-run", ownsGui = true)
            service.deliverRunEvent(run, AgentEvent.GuiControlChanged(GuiControlStatus.Acquired))
            setControllerSnapshot(
                VirtualDisplaySnapshot(
                    active = true,
                    displayId = 2,
                    appName = "LimbusCompany",
                    packageName = "com.example.limbus",
                    materializingToMain = true,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(true, AgentExecutionService.virtualDisplayNoticeForTest()?.materializingToMain)

            val result = AgentRuntimeWire.RunResult(run.runId, true, "已移交")
            run.session.complete(result)
            service.invokePostTerminalOverlay(run, result)

            // 移交尚未完成时不提前销毁虚拟屏，通知保持“正在移交主屏”。
            assertTrue(VirtualDisplayController.snapshots.value.active)
            assertTrue(service.overlayHost.virtualDisplayActive)
            assertEquals(true, AgentExecutionService.virtualDisplayNoticeForTest()?.materializingToMain)
            assertNull(service.overlayHost.resultCardView)

            setControllerSnapshot(VirtualDisplaySnapshot.Inactive)
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse(VirtualDisplayController.snapshots.value.active)
            assertFalse(service.overlayHost.virtualDisplayActive)
            assertNull(service.field<RuntimeRunRegistry.Run>("displayedRun"))
            assertNull(AgentExecutionService.virtualDisplayNoticeForTest())
            service.assertExecutionStatus(null, 0)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun fluidCloudRunTerminalWhileUserPausedCleansUpWaitingTakeoverState() {
        configureFluidCloud(available = true)
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val run = service.registerRun("paused-terminal-run", ownsGui = true)
            service.deliverRunEvent(run, AgentEvent.GuiControlChanged(GuiControlStatus.Acquired))
            val snapshot = VirtualDisplaySnapshot(
                active = true,
                displayId = 2,
                width = 2400,
                height = 1080,
                appName = "LimbusCompany",
            )
            setControllerSnapshot(snapshot)
            shadowOf(Looper.getMainLooper()).idle()
            VirtualDisplayController.setUserControlling(true)
            service.invokeForRun("requestPause", run.runId)
            shadowOf(Looper.getMainLooper()).idle()

            // 手动接管等待期间保留虚拟屏与“手动接管中”通知。
            assertTrue(service.field<GuiControlCoordinator>("guiControl").state.value.userPaused)
            assertTrue(VirtualDisplayController.snapshots.value.active)
            assertTrue(VirtualDisplayController.snapshots.value.userControlling)
            assertEquals(true, AgentExecutionService.virtualDisplayNoticeForTest()?.active)
            assertEquals(true, AgentExecutionService.virtualDisplayNoticeForTest()?.userControlling)

            // 用户停止/取消（或 run 结束）后结束等待接管状态，释放虚拟屏并撤下通知。
            run.session.controller.cancel()
            val result = AgentRuntimeWire.RunResult(run.runId, false, "", "已停止")
            run.session.complete(result)
            service.invokePostTerminalOverlay(run, result)

            assertFalse(service.field<GuiControlCoordinator>("guiControl").state.value.userPaused)
            assertFalse(VirtualDisplayController.snapshots.value.active)
            assertFalse(service.overlayHost.virtualDisplayActive)
            assertNull(service.field<RuntimeRunRegistry.Run>("displayedRun"))
            assertNull(service.overlayHost.resultCardView)
            assertNull(AgentExecutionService.virtualDisplayNoticeForTest())
            service.assertExecutionStatus(null, 0)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun virtualDisplayEndingAfterTerminalRunClearsStaleRuntimeAndNotice() {
        configureFluidCloud(available = true)
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val run = service.registerRun("ended-vd-run", ownsGui = false)
            setControllerSnapshot(
                VirtualDisplaySnapshot(
                    active = true,
                    displayId = 2,
                    width = 2400,
                    height = 1080,
                    appName = "LimbusCompany",
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(true, AgentExecutionService.virtualDisplayNoticeForTest()?.active)

            // 模拟 run 已终态（beforeTerminalPublish 已释放 run），但虚拟屏随后才由移交/外部释放结束。
            run.session.complete(AgentRuntimeWire.RunResult(run.runId, true, "已完成"))
            service.invoke("publishExecutionState")
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(true, AgentExecutionService.virtualDisplayNoticeForTest()?.active)

            setControllerSnapshot(VirtualDisplaySnapshot.Inactive)
            shadowOf(Looper.getMainLooper()).idle()

            assertFalse(service.overlayHost.virtualDisplayActive)
            assertNull(service.field<RuntimeRunRegistry.Run>("displayedRun"))
            assertNull(AgentExecutionService.virtualDisplayNoticeForTest())
            service.assertExecutionStatus(null, 0)
            assertFalse(executionSuppressed())
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun stoppedRunReleasesVirtualDisplayInsteadOfLeavingResultCard() {
        configurePresentationMode(VirtualDisplayPresentationMode.FLOATING_OVERLAY)
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            val run = service.registerRun("stopped-gui-run", ownsGui = false).apply {
                hasExecutedForegroundTool = true
            }
            setControllerSnapshot(
                VirtualDisplaySnapshot(
                    active = true,
                    displayId = 2,
                    appName = "LimbusCompany",
                    packageName = "com.example.limbus",
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()
            service.overlayHost.resultCardView = ComposeView(service)

            run.session.controller.cancel()
            service.invoke(
                "enterFinalState",
                AgentOverlayState(
                    phase = AgentOverlayPhase.FAILED,
                    status = AgentOverlayStatus.Stopped,
                ),
            )
            shadowOf(Looper.getMainLooper()).idle()

            assertNull(service.overlayHost.resultCardView)
            assertFalse(service.overlayHost.virtualDisplayActive)
            assertFalse(VirtualDisplayController.snapshots.value.active)
        } finally {
            serviceController.destroy()
        }
    }

    @Test
    fun fluidCloudStageOpenFailsCleanlyWhenOverlayPermissionUnavailable() {
        ShadowSettings.setCanDrawOverlays(false)
        configureFluidCloud(available = true)
        val serviceController = Robolectric.buildService(AgentRuntimeService::class.java).create()
        try {
            val service = serviceController.get()
            service.registerRun("no-overlay-run", ownsGui = false)
            setControllerSnapshot(
                VirtualDisplaySnapshot(active = true, displayId = 2, appName = "LimbusCompany"),
            )
            shadowOf(Looper.getMainLooper()).idle()
            var openResult: Boolean? = null
            AgentRuntimeService.requestOpenVirtualDisplayStage { openResult = it }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(false, openResult)
            assertFalse(service.overlayHost.isFluidCloudStageOpen)
            assertNull(service.overlayHost.capsuleView)
        } finally {
            serviceController.destroy()
        }
    }

    private fun configureFluidCloud(available: Boolean) {
        configurePresentationMode(VirtualDisplayPresentationMode.FLUID_CLOUD)
        VirtualDisplayFluidCloud.availabilityProvider = { availableAvailability(available) }
    }

    private fun configurePresentationMode(mode: VirtualDisplayPresentationMode) {
        val context = RuntimeEnvironment.getApplication()
        Prefs.initLocal(context)
        Prefs.localAgentPreferences()?.edit()
            ?.putString(Prefs.Keys.AGENT_VIRTUAL_DISPLAY_PRESENTATION_MODE, mode.wireValue)
            ?.commit()
    }

    private fun availableAvailability(available: Boolean = true) = FluidCloudAvailability(
        sdkInt = 36,
        notificationsPermissionGranted = true,
        notificationsEnabled = true,
        channelEnabled = true,
        promotedNotificationsAllowed = available,
    )

    private fun setControllerSnapshot(snapshot: VirtualDisplaySnapshot) {
        val field = VirtualDisplayController::class.java.getDeclaredField("mutableSnapshots").apply {
            isAccessible = true
        }
        @Suppress("UNCHECKED_CAST")
        val flow = field.get(VirtualDisplayController) as MutableStateFlow<VirtualDisplaySnapshot>
        flow.value = snapshot
    }

    private fun publishedSignature(): String =
        AgentExecutionService::class.java.getDeclaredField("publishedSignature").apply {
            isAccessible = true
        }.get(null) as String? ?: ""

    private fun AgentRuntimeService.assertExecutionStatus(status: AgentOverlayStatus?, activeRunCount: Int) {
        invoke("publishExecutionState")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(status, AgentExecutionService::class.java.getDeclaredField("runStatus").apply {
            isAccessible = true
        }.get(null))
        assertEquals(activeRunCount, AgentExecutionService::class.java.getDeclaredField("activeRunCount").apply {
            isAccessible = true
        }.getInt(null))
    }

    private fun executionSuppressed(): Boolean = AgentExecutionService::class.java.getDeclaredField("suppressLiveUpdate").apply {
        isAccessible = true
    }.getBoolean(null)

    private fun AgentRuntimeService.registerRun(runId: String, ownsGui: Boolean = true): RuntimeRunRegistry.Run {
        val registry = field<RuntimeRunRegistry>("runs")
        lateinit var session: AgentRuntimeSession
        session = AgentRuntimeSession(runId, beforeTerminalPublish = { registry.finish(runId, session) })
        val request = AgentRuntimeWire.RunRequest(
            runId, "测试", AgentModelClient.ModelConfig(baseUrl = "https://example.invalid", apiKey = "test-key", model = "test-model", systemPrompt = ""),
            emptyList(),
        )
        val run = (registry.admit(request) { RuntimeRunRegistry.Run(request, session) } as RuntimeRunRegistry.Admission.Accepted).run
        run.prepared(request)
        if (ownsGui) field<GuiControlCoordinator>("guiControl").openRun(runId, session.controller).also(guiRuns::add).withAction { }
        shadowOf(Looper.getMainLooper()).idle()
        return run
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> AgentRuntimeService.field(name: String): T = AgentRuntimeService::class.java.getDeclaredField(name).apply {
        isAccessible = true
    }.get(this) as T

    private fun AgentRuntimeService.invokeForRun(name: String, runId: String) {
        AgentRuntimeService::class.java.getDeclaredMethod(name, String::class.java).apply {
            isAccessible = true
        }.invoke(this, runId)
    }

    private fun AgentRuntimeService.setField(name: String, value: Any) {
        AgentRuntimeService::class.java.getDeclaredField(name).apply {
            isAccessible = true
        }.set(this, value)
    }

    private fun AgentRuntimeService.invoke(name: String) {
        AgentRuntimeService::class.java.getDeclaredMethod(name).apply {
            isAccessible = true
        }.invoke(this)
    }

    private fun AgentRuntimeService.invoke(name: String, argument: Any?) {
        val type = argument?.javaClass ?: AgentOverlayState::class.java
        AgentRuntimeService::class.java.getDeclaredMethod(name, type).apply {
            isAccessible = true
        }.invoke(this, argument)
    }

    private fun AgentRuntimeService.invokePostTerminalOverlay(
        run: RuntimeRunRegistry.Run,
        result: AgentRuntimeWire.RunResult,
    ) {
        AgentRuntimeService::class.java.getDeclaredMethod(
            "postTerminalOverlay",
            RuntimeRunRegistry.Run::class.java,
            AgentRuntimeWire.RunResult::class.java,
            RuntimeRunRegistry.CompletedContext::class.java,
        ).apply {
            isAccessible = true
        }.invoke(this, run, result, null)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun AgentRuntimeService.deliverRunEvent(run: RuntimeRunRegistry.Run, event: AgentEvent) {
        AgentRuntimeService::class.java.getDeclaredMethod(
            "handleAcceptedRunEvent",
            RuntimeRunRegistry.Run::class.java,
            AgentEvent::class.java,
        ).apply {
            isAccessible = true
        }.invoke(this, run, event)
        shadowOf(Looper.getMainLooper()).idle()
    }
}
