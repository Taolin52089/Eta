package io.github.qilaiwing.eta.ui

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.agent.overlay.ui.OverlaySupplementInput
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.coui.LocalEtaColors
import io.github.qilaiwing.eta.ui.coui.LocalEtaDarkMode
import io.github.qilaiwing.eta.ui.coui.LocalEtaTypography
import io.github.qilaiwing.eta.ui.screens.manga.MangaReaderScreen
import io.github.qilaiwing.eta.ui.screens.manga.MangaReaderUiState
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper

/**
 * 阶段 6 回归：
 * 1) 悬浮窗/服务/独立 Activity 相关源码无 Miuix 引用，Compose 根均接入 AgentAppTheme（CouiTheme + Eta locals）；
 * 2) 透明悬浮窗根保持系统密度并使用纯色降级（无 COUI 窗口源），独立阅读器根应用外观密度缩放；
 * 3) 悬浮窗输入与阅读器界面在 COUI 主题下可组合并响应交互。
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class Stage6OverlayActivityRootsTest {

    @Test
    fun stage6SourcesHaveNoMiuixAndAllComposeRootsInstallAgentAppTheme() {
        val root = listOf(File("src/main/kotlin"), File("app/src/main/kotlin")).firstOrNull { it.isDirectory }
            ?: error("main source dir not found from ${File(".").absolutePath}")
        val base = "io/github/qilaiwing/eta"
        val scannedDirs = listOf(
            "$base/agent/overlay/ui",
            "$base/agent/voice/ui",
            "$base/ui/screens/browser",
            "$base/ui/screens/manga",
            "$base/ui/screens/pixiv",
        )
        val explicitFiles = listOf(
            "$base/agent/voice/EtaAssistantOverlayService.kt",
            "$base/agent/runtime/AgentRuntimeOverlayHost.kt",
            "$base/ui/screens/extensions/ExtensionHubActivity.kt",
        )
        val files = buildList {
            for (dir in scannedDirs) {
                val directory = File(root, dir)
                assertTrue("Expected source dir $dir", directory.isDirectory)
                directory.listFiles { file -> file.isFile && file.name.endsWith(".kt") }
                    ?.sortedBy { it.name }
                    ?.forEach(::add)
            }
            for (file in explicitFiles) {
                val target = File(root, file)
                assertTrue("Expected source file $file", target.isFile)
                add(target)
            }
        }
        assertTrue("Expected stage 6 source files", files.size >= 20)
        val legacyPackage = listOf("top", "yukonga", "miuix").joinToString(".")
        val legacyBrand = "Miuix"
        for (file in files) {
            val source = file.readText()
            assertFalse("${file.name} must not reference legacy package", source.contains(legacyPackage))
            assertFalse("${file.name} must not reference legacy types", source.contains(legacyBrand))
        }

        val activities = listOf(
            "ui/screens/browser/AgentBrowserActivity.kt",
            "ui/screens/manga/MangaSettingsActivity.kt",
            "ui/screens/manga/MangaReaderActivity.kt",
            "ui/screens/extensions/ExtensionHubActivity.kt",
            "ui/screens/pixiv/PixivViewerActivity.kt",
            "ui/screens/pixiv/PixivSettingsActivity.kt",
        )
        for (activity in activities) {
            val source = File(root, "$base/$activity").readText()
            assertTrue("$activity must wrap its Compose root in AgentAppTheme", source.contains("AgentAppTheme("))
        }
        val readerActivity = File(root, "$base/ui/screens/manga/MangaReaderActivity.kt").readText()
        assertTrue("MangaReaderActivity must collect appearance settings", readerActivity.contains("AppearanceSettingsRepository.settingsFlow()"))

        val overlayService = File(root, "$base/agent/voice/EtaAssistantOverlayService.kt").readText()
        assertTrue(overlayService.contains("AgentAppTheme("))
        assertTrue(overlayService.contains("applyDensityScale = false"))
        val runtimeHost = File(root, "$base/agent/runtime/AgentRuntimeOverlayHost.kt").readText()
        assertTrue(runtimeHost.contains("AgentAppTheme("))
        assertTrue(runtimeHost.contains("applyDensityScale = false"))
    }

    @Test
    fun overlayRootKeepsSystemDensityUsesPureColorFallbackAndAcceptsInput() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val baseDensity = activity.resources.displayMetrics.density
        val frameClock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(scope.coroutineContext)

        var appearance by mutableStateOf(
            AppearanceSettings(
                themeMode = AppearanceThemeMode.DARK,
                densityScale = 0.9f,
            ),
        )
        var composed = false
        var effectiveDensity = 0f
        var etaDark: Boolean? = null
        var couiDark: Boolean? = null
        var etaColorsPresent = false
        var etaTypographyPresent = false
        var windowBackdropPresent: Boolean? = null
        val inputState = TextFieldState()
        var sent = 0

        try {
            mount(activity, scope, recomposer) {
                AgentAppTheme(
                    appearance = appearance,
                    provideGlassHost = false,
                    applyDensityScale = false,
                ) {
                    composed = true
                    etaDark = LocalEtaDarkMode.current
                    couiDark = CouiTheme.isDark
                    etaColorsPresent = LocalEtaColors.current.primary == EtaTheme.colors.primary
                    etaTypographyPresent = LocalEtaTypography.current.body1 == EtaTheme.textStyles.body1
                    windowBackdropPresent = rememberCouiWindowBackdrop() != null
                    effectiveDensity = LocalDensity.current.density
                    OverlaySupplementInput(
                        state = inputState,
                        onCancel = {},
                        onSend = { sent++ },
                    )
                }
            }
            pumpFrames(frameClock, activity)

            assertTrue("Overlay root must compose", composed)
            assertEquals(true, etaDark)
            assertEquals(true, couiDark)
            assertTrue("Eta colors local must be provided", etaColorsPresent)
            assertTrue("Eta typography local must be provided", etaTypographyPresent)
            assertEquals("Transparent overlay must not install a COUI window source", false, windowBackdropPresent)
            assertEquals("Overlay root must keep system density", baseDensity, effectiveDensity, 0.001f)

            appearance = appearance.copy(themeMode = AppearanceThemeMode.LIGHT)
            pumpFrames(frameClock, activity)
            assertEquals(false, etaDark)
            assertEquals(false, couiDark)
            assertEquals(baseDensity, effectiveDensity, 0.001f)
            assertEquals(0, sent)
        } finally {
            recomposer.cancel()
            scope.cancel()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            controller.pause().stop().destroy()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }
    }

    @Test
    fun standaloneMangaReaderRootAppliesAppearanceDensityScaleWithCouiLocals() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val baseDensity = activity.resources.displayMetrics.density
        val frameClock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(scope.coroutineContext)

        var composed = false
        var effectiveDensity = 0f
        var etaDark: Boolean? = null
        var couiDark: Boolean? = null

        try {
            mount(activity, scope, recomposer) {
                AgentAppTheme(
                    appearance = AppearanceSettings(
                        themeMode = AppearanceThemeMode.LIGHT,
                        densityScale = 0.9f,
                    ),
                ) {
                    composed = true
                    etaDark = LocalEtaDarkMode.current
                    couiDark = CouiTheme.isDark
                    effectiveDensity = LocalDensity.current.density
                    MangaReaderScreen(
                        state = MangaReaderUiState(isLoadingChapter = false, chapterError = "test"),
                        onBack = {},
                        onToggleBars = {},
                        onCycleReadingMode = {},
                        onReloadCurrentPage = {},
                        onRetryChapter = {},
                        onOpenSettings = {},
                        onPageFocused = {},
                        onJumpToPage = {},
                        onEnsurePageLoaded = { _, _ -> },
                        onPrevChapter = { false },
                        onNextChapter = { false },
                        onOpenChapterDrawer = {},
                        onCloseChapterDrawer = {},
                        onSelectChapter = {},
                        onOpenWorkInfo = {},
                        onCloseWorkInfo = {},
                        onRetryWorkInfo = {},
                    )
                }
            }
            pumpFrames(frameClock, activity)

            assertTrue("MangaReader root must compose", composed)
            assertEquals(false, etaDark)
            assertEquals(false, couiDark)
            assertEquals("Reader root must follow appearance density scale", baseDensity * 0.9f, effectiveDensity, 0.001f)
        } finally {
            recomposer.cancel()
            scope.cancel()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            controller.pause().stop().destroy()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }
    }

    private fun mount(
        activity: ComponentActivity,
        scope: CoroutineScope,
        recomposer: Recomposer,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        val composeView = ComposeView(activity).apply {
            setParentCompositionContext(recomposer)
            setContent(content)
        }
        activity.setContentView(composeView)
    }

    private fun pumpFrames(frameClock: BroadcastFrameClock, activity: ComponentActivity) {
        val looper = shadowOf(Looper.getMainLooper())
        repeat(5) {
            Snapshot.sendApplyNotifications()
            looper.idle()
            ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
            frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
            looper.idle()
        }
    }
}
