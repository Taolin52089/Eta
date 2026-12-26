package io.github.qilaiwing.eta.ui.coui

import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.screens.settings.AppearanceSettingsScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

/**
 * 视觉走查回归：设置行标题/尾部值布局不重叠，外观页英文标题完整可读。
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = EtaApp::class, sdk = [36], qualifiers = "en-rUS")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class EtaMenuLayoutUiTest {

    @Test
    fun dropdownRowsDoNotOverlapLongTitleAndLongTrailingValue() {
        val titleShort = "Virtual display display"
        val valueShort = "Fluid cloud (recommended)"
        val titleLong = "A very long dropdown title that must wrap or ellipsize cleanly"
        val valueLong = "An extremely long trailing value that must ellipsize inside its max width"
        val rowWidthDp = 320
        ComposeTestHarness().use { h ->
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    Box(modifier = Modifier.width(rowWidthDp.dp)) {
                        EtaSettingsGroup {
                            EtaDropdownPreference(
                                title = titleShort,
                                items = listOf(EtaDropdownItem(text = valueShort)),
                                selectedIndex = 0,
                                onSelectedIndexChange = {},
                            )
                            EtaDropdownPreference(
                                title = titleLong,
                                items = listOf(EtaDropdownItem(text = valueLong)),
                                selectedIndex = 0,
                                onSelectedIndexChange = {},
                            )
                        }
                    }
                }
            }
            h.pump()

            val nodes = unmergedSemanticsNodes(h.activity.window.decorView)
            val maxRight = rowWidthDp * h.activity.resources.displayMetrics.density + 1f
            for ((title, value) in listOf(titleShort to valueShort, titleLong to valueLong)) {
                val titleNode = nodes.firstOrNull { it.texts().contains(title) }
                val valueNode = nodes.firstOrNull { it.texts().contains(value) }
                assertNotNull("Expected title node '$title'", titleNode)
                assertNotNull("Expected trailing value node '$value'", valueNode)

                val titleBounds = titleNode!!.boundsInRoot
                val valueBounds = valueNode!!.boundsInRoot
                assertTrue(
                    "Title '$title' right=${titleBounds.right} must not overlap trailing '$value' left=${valueBounds.left}",
                    titleBounds.right <= valueBounds.left + 0.5f,
                )
                assertTrue(
                    "Trailing value '$value' right=${valueBounds.right} must stay inside row width $maxRight",
                    valueBounds.right <= maxRight,
                )

                val titleLayout = textLayout(titleNode)
                assertTrue(
                    "Title '$title' should be limited to at most 2 lines, got ${titleLayout.lineCount}",
                    titleLayout.lineCount <= 2,
                )
                assertTrue(
                    "Title '$title' layout width=${titleLayout.size.width} must stay within node width=${titleBounds.width}",
                    titleLayout.size.width <= titleBounds.width + 1f,
                )

                val valueLayout = textLayout(valueNode)
                assertEquals("Trailing value '$value' must stay single-line", 1, valueLayout.lineCount)
                assertTrue(
                    "Trailing value '$value' layout width=${valueLayout.size.width} must stay within node width=${valueBounds.width}",
                    valueLayout.size.width <= valueBounds.width + 1f,
                )
            }
        }
    }

    @Test
    fun appearanceEnglishTitleIsFullyReadableWithoutEllipsis() {
        ComposeTestHarness().use { h ->
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    AppearanceSettingsScreen(onBack = {})
                }
            }
            h.pump()

            val title = h.activity.getString(R.string.appearance_title)
            assertEquals("Appearance & theme", title)
            val nodes = unmergedSemanticsNodes(h.activity.window.decorView)
            val titleNodes = nodes.filter { it.texts().contains(title) }
            assertTrue("Expected appearance title node in semantics", titleNodes.isNotEmpty())
            for (node in titleNodes) {
                val layout = textLayout(node)
                assertEquals("Appearance title should stay single-line", 1, layout.lineCount)
                assertTrue(
                    "Appearance title must not be truncated/ellipsized: size=${layout.size}, " +
                        "overflow=${layout.hasVisualOverflow}, node=${node.boundsInRoot}",
                    !layout.hasVisualOverflow,
                )
            }
        }
    }

    private fun SemanticsNode.texts(): List<String> =
        config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }

    private fun textLayout(node: SemanticsNode): TextLayoutResult {
        val action = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action
        assertNotNull("Expected GetTextLayoutResult on node with text ${node.texts()}", action)
        val results = mutableListOf<TextLayoutResult>()
        action!!.invoke(results)
        assertTrue("Expected text layout result for ${node.texts()}", results.isNotEmpty())
        return results.first()
    }

    private fun unmergedSemanticsNodes(root: View): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun visit(view: View) {
            if (view is AbstractComposeView) {
                val child = view.getChildAt(0)
                if (child != null) {
                    runCatching {
                        val owner = child.javaClass.getMethod("getSemanticsOwner").invoke(child)
                        val rootNode = owner.javaClass
                            .getMethod("getUnmergedRootSemanticsNode")
                            .invoke(owner) as SemanticsNode
                        fun collect(node: SemanticsNode) {
                            result += node
                            node.children.forEach(::collect)
                        }
                        collect(rootNode)
                    }
                }
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) visit(view.getChildAt(index))
            }
        }
        visit(root)
        return result
    }
}
