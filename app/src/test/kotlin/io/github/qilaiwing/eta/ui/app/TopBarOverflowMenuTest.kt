package io.github.qilaiwing.eta.ui.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.ui.coui.ComposeTestHarness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * 回归：侧栏顶部的新建会话按钮移除后，主顶栏溢出菜单仍保留“新建会话”入口。
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = EtaApp::class, sdk = [36], qualifiers = "en-rUS")
@LooperMode(LooperMode.Mode.PAUSED)
class TopBarOverflowMenuTest {

    @Test
    fun overflowMenuRetainsNewConversationEntry() {
        var newConversationClicks = 0
        var terminalClicks = 0
        var browserClicks = 0

        ComposeTestHarness().use { harness ->
            harness.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    TopBarOverflowMenu(
                        isCurrentRoute = true,
                        onNewConversation = { newConversationClicks++ },
                        onOpenTerminal = { terminalClicks++ },
                        onOpenBrowser = { browserClicks++ },
                    )
                }
            }
            harness.pump()

            val moreLabel = harness.activity.getString(R.string.action_more)
            val moreNode = harness.allNodes.firstOrNull { node ->
                node.config.contains(SemanticsActions.OnClick) &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)
                        .orEmpty()
                        .any { it == moreLabel }
            } ?: error("Expected top bar overflow button '$moreLabel': ${harness.allTexts}")
            assertEquals(true, harness.onClick(moreNode))
            harness.pump()

            val newConversationLabel = harness.activity.getString(R.string.action_new_conversation)
            assertTrue(
                "Expected new conversation entry in top bar overflow menu: ${harness.allTexts}",
                harness.allTexts.any { it == newConversationLabel },
            )
            harness.clickByText(newConversationLabel)
            harness.pump()

            assertEquals(1, newConversationClicks)
            assertEquals(0, terminalClicks)
            assertEquals(0, browserClicks)
        }
    }
}
