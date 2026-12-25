package io.github.qilaiwing.eta.ui.markdown.rich

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.markdown.MarkdownTone
import io.github.qilaiwing.eta.ui.markdown.rememberMarkdownStyle
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class EtaImageDeckCardPagerTest {

    @Test
    fun twentyImagesPaginateBy18AndShowCorrectPageSlices() = withHarness { harness ->
        val seenIndices = linkedSetOf<Int>()
        val previewClicks = mutableListOf<Int>()
        harness.showDeck(
            count = 20,
            onBoundsChanged = { index, _ -> seenIndices += index },
            onCardClick = { previewClicks += it },
        )
        val app = RuntimeEnvironment.getApplication()
        val nodes = harness.mergedNodes()
        assertTrue(nodes.hasText(app.getString(R.string.dimension_deck_page_of_total, 1, 2)))
        assertTrue("第 1 页应展示全局下标 0 的首图", seenIndices.contains(0))

        val prev = nodes.requireButton(app.getString(R.string.dimension_deck_prev_page))
        val next = nodes.requireButton(app.getString(R.string.dimension_deck_next_page))
        assertTrue(prev.isDisabled())
        assertFalse(next.isDisabled())

        next.click()
        harness.advance(4)
        val page2Nodes = harness.mergedNodes()
        assertTrue(page2Nodes.hasText(app.getString(R.string.dimension_deck_page_of_total, 2, 2)))
        // 第 2 页从第 19 张（全局下标 18）开始，证明翻页后回到该页第 1 张且切片正确。
        assertTrue("第 2 页应展示全局下标 18 的首图，实际=$seenIndices", seenIndices.contains(18))

        val prev2 = page2Nodes.requireButton(app.getString(R.string.dimension_deck_prev_page))
        val next2 = page2Nodes.requireButton(app.getString(R.string.dimension_deck_next_page))
        assertFalse(prev2.isDisabled())
        assertTrue(next2.isDisabled())

        prev2.click()
        harness.advance(4)
        assertTrue(
            harness.mergedNodes().hasText(app.getString(R.string.dimension_deck_page_of_total, 1, 2)),
        )
    }

    @Test
    fun singlePageWithin18ImagesHidesPager() = withHarness { harness ->
        harness.showDeck(count = 18)
        val app = RuntimeEnvironment.getApplication()
        val nodes = harness.mergedNodes()
        assertFalse(nodes.anyText(app.getString(R.string.dimension_deck_page_of_total, 1, 1)))
        assertNull(nodes.firstOrNullByDescription(app.getString(R.string.dimension_deck_prev_page)))
        assertNull(nodes.firstOrNullByDescription(app.getString(R.string.dimension_deck_next_page)))
    }

    @Test
    fun pageSwitchOnSingleItemSecondPageStillShowsPager() = withHarness { harness ->
        harness.showDeck(count = 19)
        val app = RuntimeEnvironment.getApplication()
        val nodes = harness.mergedNodes()
        assertTrue(nodes.hasText(app.getString(R.string.dimension_deck_page_of_total, 1, 2)))

        nodes.requireButton(app.getString(R.string.dimension_deck_next_page)).click()
        harness.advance(4)
        val page2Nodes = harness.mergedNodes()
        assertTrue(page2Nodes.hasText(app.getString(R.string.dimension_deck_page_of_total, 2, 2)))
        val prev = page2Nodes.requireButton(app.getString(R.string.dimension_deck_prev_page))
        val next = page2Nodes.requireButton(app.getString(R.string.dimension_deck_next_page))
        assertFalse(prev.isDisabled())
        assertTrue(next.isDisabled())
    }

    private fun withHarness(block: (Harness) -> Unit) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val harness = Harness(controller.get())
        try {
            block(harness)
        } finally {
            harness.close()
            controller.pause().stop().destroy()
        }
    }

    private fun List<SemanticsNode>.anyText(value: String): Boolean = any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == value } == true
    }

    private fun List<SemanticsNode>.hasText(value: String): Boolean = anyText(value)

    private fun List<SemanticsNode>.firstOrNullByDescription(value: String): SemanticsNode? = firstOrNull { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == value } == true
    }

    private fun List<SemanticsNode>.requireButton(description: String): SemanticsNode {
        val node = firstOrNullByDescription(description)
        assertNotNull("未找到无障碍按钮：$description", node)
        return node!!
    }

    private fun SemanticsNode.isDisabled(): Boolean = config.contains(SemanticsProperties.Disabled)

    private fun SemanticsNode.click() {
        val action = config.getOrNull(SemanticsActions.OnClick)?.action
        assertTrue("按钮缺少可点击语义", action != null && action.invoke())
    }

    private fun Harness.showDeck(
        count: Int,
        onBoundsChanged: (Int, androidx.compose.ui.geometry.Rect) -> Unit = { _, _ -> },
        onCardClick: (Int) -> Unit = {},
    ) {
        val items = (0 until count).map { idx ->
            ImageGridItemSpec(
                url = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Y9Zl1sAAAAASUVORK5CYII=",
                title = "图片 ${idx + 1}",
                caption = "图片 ${idx + 1}",
            )
        }
        val spec = ImageGridSpec(
            title = "测试图集",
            items = items,
            layout = ImageGalleryLayout.Stack,
        )
        setContent {
            AgentAppTheme(appearance = AppearanceSettings()) {
                val style = rememberMarkdownStyle(MarkdownTone.Answer)
                EtaImageDeckCard(
                    spec = spec,
                    items = items,
                    previewer = null,
                    style = style,
                    onBoundsChanged = onBoundsChanged,
                    onCardClick = onCardClick,
                )
            }
        }
        advance(8)
    }

    private class Harness(val activity: ComponentActivity) {
        private val frameClock = BroadcastFrameClock()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        private val recomposer = Recomposer(scope.coroutineContext)

        fun setContent(content: @Composable () -> Unit) {
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            val view = ComposeView(activity).apply {
                setParentCompositionContext(recomposer)
                setContent(content)
            }
            activity.setContentView(view)
        }

        fun advance(frames: Int) {
            repeat(frames) {
                Snapshot.sendApplyNotifications()
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
                frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
                root().measureAndLayoutForTest()
            }
        }

        fun mergedNodes(): List<SemanticsNode> {
            val result = mutableListOf<SemanticsNode>()
            val owner = root().semanticsOwner
            val rootNode = owner.javaClass.getMethod("getRootSemanticsNode").invoke(owner) as SemanticsNode
            fun collect(node: SemanticsNode) {
                result += node
                node.children.forEach(::collect)
            }
            collect(rootNode)
            return result
        }

        fun close() {
            recomposer.cancel()
            scope.cancel()
            shadowOf(Looper.getMainLooper()).idle()
        }

        private fun root(): ViewRootForTest =
            findRoot(activity.window.decorView) ?: error("未找到 Compose Root")

        private fun findRoot(view: View): ViewRootForTest? {
            if (view is ViewRootForTest) return view
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) {
                    findRoot(view.getChildAt(index))?.let { return it }
                }
            }
            return null
        }
    }
}
