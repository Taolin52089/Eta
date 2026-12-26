package io.github.qilaiwing.eta.ui.navigation

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 阶段 2 验收守卫：导航、根壳层、页面骨架与顶栏不再引用 Miuix，并实际使用 Navigation 3 + COUI 组件。
 */
class CouiShellMigrationGuardTest {
    private fun source(relativeMainPath: String): String {
        val path = "src/main/kotlin/io/github/qilaiwing/eta/$relativeMainPath"
        val file = listOf(File(path), File("app/$path")).firstOrNull { it.isFile }
            ?: error("Source not found: $path (cwd=${File(".").absolutePath})")
        return file.readText()
    }

    @Test
    fun shellNavigationAndTopBarSourcesHaveNoMiuixReferences() {
        val cleanFiles = listOf(
            "ui/navigation/AppRoute.kt",
            "ui/navigation/AgentNavigator.kt",
            "ui/app/AgentAppShell.kt",
            "ui/components/ScaffoldPage.kt",
            "ui/components/AdaptiveTopAppBar.kt",
            "ui/components/TopBarBackdrop.kt",
            "ui/components/TopBarButtons.kt",
        )
        val legacyPackage = listOf("top", "yukonga", "miuix").joinToString(".")
        val legacyTheme = "Miuix" + "Theme"
        val legacyNav = listOf("miuix", "kmp", "nav").joinToString(".")
        for (file in cleanFiles) {
            val text = source(file)
            assertFalse("$file must not reference legacy package", text.contains(legacyPackage))
            assertFalse("$file must not reference legacy theme", text.contains(legacyTheme))
        }
        val root = source("ui/app/AgentAppRoot.kt")
        assertFalse("AgentAppRoot must not reference legacy navigation", root.contains(legacyNav))
        assertTrue(
            "AgentAppRoot navigation must not use Miuix NavDisplay",
            Regex("""\bNavDisplay\(""").findAll(root).none(),
        )
        assertFalse("AgentAppRoot must not use legacy theme", root.contains(legacyTheme))
    }

    @Test
    fun navigationUsesNavigation3AndCouiPredictiveBackNavDisplay() {
        val route = source("ui/navigation/AppRoute.kt")
        assertTrue(route.contains("import androidx.navigation3.runtime.NavKey"))
        assertTrue(route.contains("sealed interface AppRoute : NavKey"))

        val navigator = source("ui/navigation/AgentNavigator.kt")
        assertTrue(navigator.contains("import androidx.navigation3.runtime.NavBackStack"))

        val root = source("ui/app/AgentAppRoot.kt")
        assertTrue(root.contains("import androidx.navigation3.runtime.entryProvider"))
        assertTrue(root.contains("import com.itos.coui.navigation3.PredictiveBackNavDisplay"))
        assertTrue(root.contains("import com.itos.coui.navigation3.CouiBackPreset"))
        assertEquals(
            "Root and dual-pane detail stacks must both use COUI PredictiveBackNavDisplay",
            2,
            Regex("""PredictiveBackNavDisplay\(""").findAll(root).count(),
        )
        assertTrue(root.contains("CouiBackPreset.AOSP"))
        assertTrue(root.contains("usePredictiveTransition = { _, _ -> predictiveBackEnabled }"))
        assertTrue(root.contains("rememberAppBackStack(AppRoute.Home)"))
    }

    @Test
    fun shellTopBarsAndPageScaffoldsUseCouiComponents() {
        val shell = source("ui/app/AgentAppShell.kt")
        val shellTokens = listOf(
            "com.itos.coui.layout.Scaffold",
            "com.itos.coui.topappbar.CouiTopAppBarDefaults",
            "io.github.qilaiwing.eta.ui.coui.EtaAnchoredMenu",
            "io.github.qilaiwing.eta.ui.coui.EtaMenuItem",
            "io.github.qilaiwing.eta.ui.coui.EtaIcons",
            "io.github.qilaiwing.eta.ui.coui.EtaTheme",
            "io.github.qilaiwing.eta.ui.components.TopBarBackdrop",
        )
        for (token in shellTokens) {
            assertTrue("AgentAppShell should use $token", shell.contains(token))
        }

        val scaffold = source("ui/components/ScaffoldPage.kt")
        val scaffoldTokens = listOf(
            "com.itos.coui.layout.Scaffold",
            "com.itos.coui.topappbar.CouiTopAppBarDefaults",
            "com.itos.coui.topappbar.CouiTopAppBarScrollBehavior",
            "com.itos.coui.scroll.rememberCouiOverscrollEffect",
            "io.github.qilaiwing.eta.ui.coui.EtaTheme",
        )
        for (token in scaffoldTokens) {
            assertTrue("ScaffoldPage should use $token", scaffold.contains(token))
        }
        assertFalse("ScaffoldPage must not expose Miuix Backdrop", scaffold.contains("Backdrop"))

        val adaptive = source("ui/components/AdaptiveTopAppBar.kt")
        for (token in listOf(
            "com.itos.coui.topappbar.TopAppBar",
            "com.itos.coui.topappbar.LargeTopAppBar",
            "com.itos.coui.topappbar.TopAppBarSurface",
        )) {
            assertTrue("AdaptiveTopAppBar should use $token", adaptive.contains(token))
        }

        val buttons = source("ui/components/TopBarButtons.kt")
        for (token in listOf(
            "com.itos.coui.topappbar.TopAppBarButton",
            "com.itos.coui.button.Button",
            "com.itos.coui.effect.CouiFloatingRenderer",
            "com.itos.coui.icons.CouiIcons",
        )) {
            assertTrue("TopBarButtons should use $token", buttons.contains(token))
        }
    }
}
