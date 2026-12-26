package io.github.qilaiwing.eta.ui.screens.settings

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.AppearanceAccentColor
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(application = EtaApp::class, sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ConversationTitleSettingsScreenUiTest {

    @Test
    fun pilotScreenRendersWithCouiUnderGlassHostAndBackButtonWorks() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val appInfo = activity.applicationInfo
        val previousLocaleConfig = ReflectionHelpers.getField<Any?>(appInfo, "localeConfigRes")
        ReflectionHelpers.setField(appInfo, "localeConfigRes", R.xml.locales_config)
        var backPressed = 0
        try {
            activity.setContent {
                AgentAppTheme(
                    appearance = AppearanceSettings(
                        themeMode = AppearanceThemeMode.LIGHT,
                        monetEnabled = true,
                        accentColor = AppearanceAccentColor.TEAL,
                    ),
                    provideGlassHost = true,
                ) {
                    ConversationTitleSettingsScreen(onBack = { backPressed++ })
                }
            }
            val looper = shadowOf(Looper.getMainLooper())
            looper.idle()
            measureAndLayoutActivity(activity)
            looper.idle()

            val nodes = collectSemanticsNodes(activity.window.decorView)
            val texts = nodes
                .flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
                .toSet()
            val expectedTexts = listOf(
                R.string.conversation_title_settings_title,
                R.string.conversation_title_settings_group,
                R.string.conversation_title_settings_enabled,
                R.string.conversation_title_settings_model,
                R.string.conversation_title_settings_note,
            ).map { activity.getString(it) }
            for (text in expectedTexts) {
                assertTrue("Expected COUI pilot text '$text' in semantics, got $texts", text in texts)
            }

            val backLabel = activity.getString(R.string.action_back)
            val backButtons = collectSemanticsNodes(activity.window.decorView, merged = true).filter { node ->
                node.config.contains(SemanticsActions.OnClick) &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == backLabel } == true
            }
            assertTrue("COUI back button with contentDescription '$backLabel' must exist", backButtons.isNotEmpty())
            assertEquals(true, backButtons.first().config[SemanticsActions.OnClick].action?.invoke())
            assertEquals(1, backPressed)
        } finally {
            controller.pause().stop().destroy()
            ReflectionHelpers.setField(appInfo, "localeConfigRes", previousLocaleConfig)
        }
    }

    @Test
    fun pilotScreenSourceHasNoMiuixReferencesAndUsesCouiComponents() {
        val relative = "src/main/kotlin/io/github/qilaiwing/eta/ui/screens/settings/ConversationTitleSettingsScreen.kt"
        val sourceFile = listOf(File(relative), File("app/$relative")).firstOrNull { it.isFile }
            ?: error("Pilot screen source not found from ${File(".").absolutePath}")
        val source = sourceFile.readText()
        val legacyPackage = listOf("top", "yukonga", "miuix").joinToString(".")
        val legacyTheme = "Miuix" + "Theme"
        assertFalse("Pilot screen must not reference legacy package", source.contains(legacyPackage))
        assertFalse("Pilot screen must not reference legacy theme", source.contains(legacyTheme))
        val requiredTokens = listOf(
            "com.itos.coui.layout.Scaffold",
            "com.itos.coui.layout.Group",
            "com.itos.coui.layout.Item",
            "com.itos.coui.layout.Divider",
            "com.itos.coui.layout.Footer",
            "com.itos.coui.switch.Switch",
            "io.github.qilaiwing.eta.ui.coui.EtaMenu",
            "io.github.qilaiwing.eta.ui.coui.EtaMenuItem",
            "com.itos.coui.topappbar.LargeTopAppBar",
            "com.itos.coui.topappbar.TopAppBar",
            "io.github.qilaiwing.eta.ui.coui.EtaButton",
            "com.itos.coui.icons.CouiIcons",
            "io.github.qilaiwing.eta.ui.coui.EtaTheme",
            "io.github.qilaiwing.eta.ui.coui.EtaIcons",
            "io.github.qilaiwing.eta.ui.coui.EtaIcon",
            "com.itos.coui.theme.CouiTheme",
        )
        for (token in requiredTokens) {
            assertTrue("Pilot screen should use $token", source.contains(token))
        }
    }

    private fun measureAndLayoutActivity(activity: ComponentActivity) {
        val decor = activity.window.decorView
        val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        decor.measure(widthSpec, heightSpec)
        decor.layout(0, 0, 1080, 2400)
    }

    private fun collectSemanticsNodes(root: View, merged: Boolean = false): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun visitView(view: View) {
            if (view is AbstractComposeView) {
                val child = view.getChildAt(0)
                if (child != null) {
                    runCatching {
                        val semanticsOwner = child.javaClass.getMethod("getSemanticsOwner").invoke(child)
                        val rootMethod = if (merged) "getRootSemanticsNode" else "getUnmergedRootSemanticsNode"
                        val rootNode = semanticsOwner.javaClass.getMethod(rootMethod).invoke(semanticsOwner) as SemanticsNode
                        fun collect(node: SemanticsNode) {
                            result.add(node)
                            node.children.forEach(::collect)
                        }
                        collect(rootNode)
                    }
                }
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) {
                    visitView(view.getChildAt(index))
                }
            }
        }
        visitView(root)
        return result
    }
}
