package io.github.qilaiwing.eta.ui.coui

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.CouiTypography
import com.itos.coui.theme.LocalCouiDarkTheme
import io.github.qilaiwing.eta.data.model.AppearanceAccentColor
import io.github.qilaiwing.eta.data.model.AppearancePaletteStyle
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.coui.EtaPaletteEngine.toCouiColorScheme
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class EtaThemeTest {

    @Test
    fun etaThemeAndCouiThemeStayInSyncAcrossAppearanceChanges() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val frameClock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(scope.coroutineContext)

        val lightAppearance = AppearanceSettings(
            themeMode = AppearanceThemeMode.LIGHT,
            monetEnabled = true,
            paletteStyle = AppearancePaletteStyle.VIBRANT,
            accentColor = AppearanceAccentColor.TEAL,
            pureBlackEnabled = false,
        )
        var appearance by mutableStateOf(lightAppearance)
        var etaColors: EtaColors? = null
        var etaStyles: EtaTypography? = null
        var etaDark: Boolean? = null
        var couiScheme: CouiColorScheme? = null
        var couiDark: Boolean? = null
        var couiTypography: CouiTypography? = null
        var windowBackdropPresent: Boolean? = null

        try {
            mount(activity, scope, recomposer) {
                AgentAppTheme(appearance = appearance, provideGlassHost = false) {
                    etaColors = EtaTheme.colors
                    etaStyles = EtaTheme.textStyles
                    etaDark = EtaTheme.isDark
                    couiScheme = CouiTheme.colorScheme
                    couiDark = LocalCouiDarkTheme.current
                    couiTypography = CouiTheme.typography
                    windowBackdropPresent = rememberCouiWindowBackdrop() != null
                }
            }
            pumpFrames(frameClock)

            val expectedLight = EtaPaletteEngine.generate(lightAppearance, isDark = false)
            assertEquals(expectedLight.colors, etaColors)
            assertEquals(expectedLight.couiColors, couiScheme)
            assertEquals(false, etaDark)
            assertEquals(false, couiDark)
            assertEquals(EtaTypography.Default, etaStyles)
            assertEquals(EtaTypography.Default.toCouiTypography(), couiTypography)
            assertNotNull("Eta theme must remain active", etaColors)
            assertEquals(false, windowBackdropPresent)

            // 切换到深色 + Monet 纯黑：Eta、COUI 与 Miuix 旧主题同时更新。
            appearance = lightAppearance.copy(themeMode = AppearanceThemeMode.DARK, pureBlackEnabled = true)
            pumpFrames(frameClock)

            val expectedDark = EtaPaletteEngine.generate(appearance, isDark = true)
            assertEquals(expectedDark.colors, etaColors)
            assertEquals(expectedDark.couiColors, couiScheme)
            assertEquals(true, etaDark)
            assertEquals(true, couiDark)
            assertEquals(Color.Black, etaColors!!.background)
            assertEquals(Color.Black, etaColors!!.surface)
            assertEquals(Color.Black, couiScheme!!.background)

            // 切回经典深色（关闭 Monet）：使用与 Miuix 默认深色一致的基线配色，且纯黑不再生效。
            appearance = lightAppearance.copy(
                themeMode = AppearanceThemeMode.DARK,
                monetEnabled = false,
                pureBlackEnabled = true,
            )
            pumpFrames(frameClock)

            assertEquals(EtaPaletteEngine.EtaBaselineDark, etaColors)
            assertEquals(EtaPaletteEngine.EtaBaselineDark.toCouiColorScheme(), couiScheme)
            assertEquals(true, etaDark)
            assertEquals(true, couiDark)
            assertEquals(Color(0xFF242424), etaColors!!.background)
        } finally {
            recomposer.cancel()
            scope.cancel()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            controller.pause().stop().destroy()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }
    }

    @Test
    fun glassHostInstallsCouiWindowBackdropAndAppliesDensityScale() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val baseDensity = activity.resources.displayMetrics.density
        val baseFontScale = activity.resources.configuration.fontScale
        val frameClock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(scope.coroutineContext)

        var composed = false
        var etaDark: Boolean? = null
        var couiDark: Boolean? = null
        var windowBackdropPresent: Boolean? = null
        var effectiveDensity = 0f
        var effectiveFontScale = 0f

        try {
            mount(activity, scope, recomposer) {
                AgentAppTheme(
                    appearance = AppearanceSettings(
                        themeMode = AppearanceThemeMode.DARK,
                        monetEnabled = true,
                        paletteStyle = AppearancePaletteStyle.TONAL_SPOT,
                        accentColor = AppearanceAccentColor.BLUE,
                        densityScale = 0.9f,
                    ),
                    provideGlassHost = true,
                    applyDensityScale = true,
                ) {
                    composed = true
                    etaDark = EtaTheme.isDark
                    couiDark = LocalCouiDarkTheme.current
                    windowBackdropPresent = rememberCouiWindowBackdrop() != null
                    val density = LocalDensity.current
                    effectiveDensity = density.density
                    effectiveFontScale = density.fontScale
                    EtaIcon(
                        imageVector = EtaIcons.Settings,
                        contentDescription = "settings",
                    )
                }
            }
            pumpFrames(frameClock)

            assertTrue("Glass host content must compose", composed)
            assertEquals(true, etaDark)
            assertEquals(true, couiDark)
            assertEquals(true, windowBackdropPresent)
            assertEquals(baseDensity * 0.9f, effectiveDensity, 0.001f)
            assertEquals(baseFontScale, effectiveFontScale, 0.001f)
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
        content: @Composable () -> Unit,
    ) {
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        val composeView = ComposeView(activity).apply {
            setParentCompositionContext(recomposer)
            setContent(content)
        }
        activity.setContentView(composeView)
    }

    private fun pumpFrames(frameClock: BroadcastFrameClock) {
        val looper = shadowOf(Looper.getMainLooper())
        repeat(4) {
            Snapshot.sendApplyNotifications()
            looper.idle()
            ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
            frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
            looper.idle()
        }
    }
}
