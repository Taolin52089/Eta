package io.github.qilaiwing.eta.ui.components.chat

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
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
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled

class DeckPageMathTest {

    @Test
    fun totalPagesUsesCeilAndNeverDropsBelowCurrentPage() {
        assertEquals(2, calculateDeckTotalPages(batchIndex = 1, batchSize = 18, totalCount = 25, hasMore = true))
        assertEquals(2, calculateDeckTotalPages(batchIndex = 2, batchSize = 18, totalCount = 25, hasMore = false))
        assertEquals(1, calculateDeckTotalPages(batchIndex = 1, batchSize = 18, totalCount = 18, hasMore = false))
        assertEquals(2, calculateDeckTotalPages(batchIndex = 1, batchSize = 18, totalCount = 19, hasMore = true))
        assertEquals(2, calculateDeckTotalPages(batchIndex = 2, batchSize = 18, totalCount = 36, hasMore = false))
        assertEquals(3, calculateDeckTotalPages(batchIndex = 1, batchSize = 18, totalCount = 37, hasMore = true))
        assertEquals(3, calculateDeckTotalPages(batchIndex = 3, batchSize = 18, totalCount = 54, hasMore = false))
        // 当前页已超过总数推算值时至少不少于当前页
        assertEquals(3, calculateDeckTotalPages(batchIndex = 3, batchSize = 18, totalCount = 10, hasMore = false))
    }

    @Test
    fun totalPagesKeepsNextBoundaryWhenHasMoreAndEstimateIsLow() {
        // totalCount 估算偏低但 hasMore=true 时，至少保留下一页，避免出现“2 / 2 页”却仍可点下一页。
        assertEquals(3, calculateDeckTotalPages(batchIndex = 2, batchSize = 18, totalCount = 36, hasMore = true))
        assertEquals(3, calculateDeckTotalPages(batchIndex = 2, batchSize = 18, totalCount = 25, hasMore = true))
    }

    @Test
    fun unknownTotalDegradesToNullAndInvalidBatchSizeFallsBackTo18() {
        assertNull(calculateDeckTotalPages(batchIndex = 1, batchSize = 18, totalCount = 0, hasMore = true))
        assertNull(calculateDeckTotalPages(batchIndex = 2, batchSize = 18, totalCount = -1, hasMore = false))
        assertEquals(2, calculateDeckTotalPages(batchIndex = 1, batchSize = 0, totalCount = 25, hasMore = true))
    }

    @Test
    fun pressedHighlightOnlyAppliesWhenEnabledAndPressed() {
        assertEquals(0f, deckPageArrowHighlightAlpha(enabled = true, pressed = false), 0.0001f)
        assertEquals(0.10f, deckPageArrowHighlightAlpha(enabled = true, pressed = true), 0.0001f)
        assertEquals(0f, deckPageArrowHighlightAlpha(enabled = false, pressed = true), 0.0001f)
        assertEquals(0f, deckPageArrowHighlightAlpha(enabled = false, pressed = false), 0.0001f)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class DimensionDeckCardPagerTest {

    @After
    fun tearDown() {
        DimensionCardStateStore.clearAllForTesting()
    }

    @Test
    fun firstPageShowsPageOfTotalDisablesPrevAndInvokesNext() = withHarness { harness ->
        var prevClicks = 0
        var nextClicks = 0
        harness.showDeck(
            messageId = "deck-pager-first",
            batchIndex = 1,
            hasMore = true,
            totalCount = 25,
            onPrev = { prevClicks += 1 },
            onNext = { nextClicks += 1 },
        )
        val app = RuntimeEnvironment.getApplication()
        val nodes = harness.mergedNodes()
        val pageLabel = app.getString(R.string.dimension_deck_page_of_total, 1, 2)
        assertTrue(nodes.hasText(pageLabel))

        val prev = nodes.requireButton(app.getString(R.string.dimension_deck_prev_page))
        val next = nodes.requireButton(app.getString(R.string.dimension_deck_next_page))
        val label = nodes.requireText(pageLabel)
        assertTrue(prev.isDisabled())
        assertFalse(next.isDisabled())
        assertCompactButton(prev, harness.density)
        assertCompactButton(next, harness.density)
        assertCompactGap(prev, label, harness.density)
        assertCompactGap(label, next, harness.density)

        next.click()
        assertEquals(1, nextClicks)
        assertEquals(0, prevClicks)
        harness.tap(prev.boundsInRoot.center)
        assertEquals(0, prevClicks)
    }

    @Test
    fun middlePageEnablesBothArrowsAndInvokesCallbacks() = withHarness { harness ->
        var prevClicks = 0
        var nextClicks = 0
        harness.showDeck(
            messageId = "deck-pager-middle",
            batchIndex = 2,
            hasMore = true,
            totalCount = 54,
            onPrev = { prevClicks += 1 },
            onNext = { nextClicks += 1 },
        )
        val app = RuntimeEnvironment.getApplication()
        val nodes = harness.mergedNodes()
        assertTrue(nodes.hasText(app.getString(R.string.dimension_deck_page_of_total, 2, 3)))

        val prev = nodes.requireButton(app.getString(R.string.dimension_deck_prev_page))
        val next = nodes.requireButton(app.getString(R.string.dimension_deck_next_page))
        assertFalse(prev.isDisabled())
        assertFalse(next.isDisabled())

        prev.click()
        next.click()
        assertEquals(1, prevClicks)
        assertEquals(1, nextClicks)
    }

    @Test
    fun lastPageDisablesNextAndIgnoresDisabledTap() = withHarness { harness ->
        var prevClicks = 0
        var nextClicks = 0
        harness.showDeck(
            messageId = "deck-pager-last",
            batchIndex = 2,
            hasMore = false,
            totalCount = 25,
            onPrev = { prevClicks += 1 },
            onNext = { nextClicks += 1 },
        )
        val app = RuntimeEnvironment.getApplication()
        val nodes = harness.mergedNodes()
        assertTrue(nodes.hasText(app.getString(R.string.dimension_deck_page_of_total, 2, 2)))

        val prev = nodes.requireButton(app.getString(R.string.dimension_deck_prev_page))
        val next = nodes.requireButton(app.getString(R.string.dimension_deck_next_page))
        assertFalse(prev.isDisabled())
        assertTrue(next.isDisabled())

        harness.tap(next.boundsInRoot.center)
        assertEquals(0, nextClicks)
        prev.click()
        assertEquals(1, prevClicks)
    }

    @Test
    fun loadingKeepsPageLabelAndDisablesBothArrows() = withHarness { harness ->
        var prevClicks = 0
        var nextClicks = 0
        harness.showDeck(
            messageId = "deck-pager-loading",
            batchIndex = 1,
            hasMore = true,
            totalCount = 25,
            batchLoading = true,
            onPrev = { prevClicks += 1 },
            onNext = { nextClicks += 1 },
        )
        val app = RuntimeEnvironment.getApplication()
        val nodes = harness.mergedNodes()
        assertTrue(nodes.hasText(app.getString(R.string.dimension_deck_page_of_total, 1, 2)))

        val prev = nodes.requireButton(app.getString(R.string.dimension_deck_prev_page))
        val next = nodes.requireButton(app.getString(R.string.dimension_deck_next_page))
        assertTrue(prev.isDisabled())
        assertTrue(next.isDisabled())
        harness.tap(prev.boundsInRoot.center)
        harness.tap(next.boundsInRoot.center)
        assertEquals(0, prevClicks)
        assertEquals(0, nextClicks)
    }

    @Test
    fun unknownTotalShowsPageOnlyAndKeepsBoundariesFromHasMore() = withHarness { harness ->
        var prevClicks = 0
        var nextClicks = 0
        harness.showDeck(
            messageId = "deck-pager-unknown",
            batchIndex = 2,
            hasMore = true,
            totalCount = 0,
            onPrev = { prevClicks += 1 },
            onNext = { nextClicks += 1 },
        )
        val app = RuntimeEnvironment.getApplication()
        val nodes = harness.mergedNodes()
        assertTrue(nodes.hasText(app.getString(R.string.dimension_deck_page_only, 2)))
        assertFalse(nodes.anyText(app.getString(R.string.dimension_deck_page_only, 1)))

        val prev = nodes.requireButton(app.getString(R.string.dimension_deck_prev_page))
        val next = nodes.requireButton(app.getString(R.string.dimension_deck_next_page))
        assertFalse(prev.isDisabled())
        assertFalse(next.isDisabled())
        prev.click()
        next.click()
        assertEquals(1, prevClicks)
        assertEquals(1, nextClicks)
    }

    @Test
    fun unknownTotalAtEndDisablesNext() = withHarness { harness ->
        var nextClicks = 0
        harness.showDeck(
            messageId = "deck-pager-unknown-end",
            batchIndex = 2,
            hasMore = false,
            totalCount = 0,
            onNext = { nextClicks += 1 },
        )
        val app = RuntimeEnvironment.getApplication()
        val nodes = harness.mergedNodes()
        assertTrue(nodes.hasText(app.getString(R.string.dimension_deck_page_only, 2)))
        val next = nodes.requireButton(app.getString(R.string.dimension_deck_next_page))
        assertTrue(next.isDisabled())
        harness.tap(next.boundsInRoot.center)
        assertEquals(0, nextClicks)
    }

    @Test
    fun singlePageWithin18ItemsHidesPager() = withHarness { harness ->
        harness.showDeck(
            messageId = "deck-pager-single-page",
            batchIndex = 1,
            hasMore = false,
            totalCount = 18,
        )
        val app = RuntimeEnvironment.getApplication()
        val nodes = harness.mergedNodes()
        assertFalse(nodes.anyText(app.getString(R.string.dimension_deck_page_of_total, 1, 1)))
        assertNull(nodes.firstOrNullByDescription(app.getString(R.string.dimension_deck_prev_page)))
        assertNull(nodes.firstOrNullByDescription(app.getString(R.string.dimension_deck_next_page)))
    }

    @Test
    fun nineteenItemsShowsSecondPageAndSupportsSingleItemPage() = withHarness { harness ->
        var prevClicks = 0
        var nextClicks = 0
        harness.showDeck(
            messageId = "deck-pager-19",
            batchIndex = 2,
            hasMore = false,
            totalCount = 19,
            itemCount = 1,
            onPrev = { prevClicks += 1 },
            onNext = { nextClicks += 1 },
        )
        val app = RuntimeEnvironment.getApplication()
        val nodes = harness.mergedNodes()
        assertTrue(nodes.hasText(app.getString(R.string.dimension_deck_page_of_total, 2, 2)))

        val prev = nodes.requireButton(app.getString(R.string.dimension_deck_prev_page))
        val next = nodes.requireButton(app.getString(R.string.dimension_deck_next_page))
        assertFalse(prev.isDisabled())
        assertTrue(next.isDisabled())
        prev.click()
        assertEquals(1, prevClicks)
        assertEquals(0, nextClicks)
    }

    @Test
    fun compactControlsFitNarrowWidthWithLargeFont() = withHarness { harness ->
        val app = RuntimeEnvironment.getApplication()
        harness.setContent {
            AgentAppTheme(appearance = AppearanceSettings()) {
                CompositionLocalProvider(
                    LocalSquircleEnabled provides false,
                    LocalDensity provides Density(
                        density = LocalDensity.current.density,
                        fontScale = 1.6f,
                    ),
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.width(200.dp).align(Alignment.TopStart)) {
                            DeckPageControls(
                                currentPage = 1,
                                totalPages = 2,
                                prevEnabled = false,
                                nextEnabled = true,
                                onPrevPage = {},
                                onNextPage = {},
                            )
                        }
                    }
                }
            }
        }
        harness.advance(8)
        val nodes = harness.mergedNodes()
        val pageLabel = app.getString(R.string.dimension_deck_page_of_total, 1, 2)
        val prev = nodes.requireButton(app.getString(R.string.dimension_deck_prev_page))
        val next = nodes.requireButton(app.getString(R.string.dimension_deck_next_page))
        val label = nodes.requireText(pageLabel)
        val maxRight = 200f * harness.density + 1f
        assertTrue("左侧按钮不应溢出窄卡片", prev.boundsInRoot.left >= -0.5f)
        assertTrue("页码不应与按钮重叠", label.boundsInRoot.left >= prev.boundsInRoot.right - 0.5f)
        assertTrue("页码不应与按钮重叠", label.boundsInRoot.right <= next.boundsInRoot.left + 0.5f)
        assertTrue(
            "next right=${next.boundsInRoot.right / harness.density}dp > max=${maxRight / harness.density}dp; " +
                "prev=${prev.boundsInRoot}; label=${label.boundsInRoot}; next=${next.boundsInRoot}",
            next.boundsInRoot.right <= maxRight,
        )
    }

    @Test
    fun errorBannerAndRetryRemainUsable() = withHarness { harness ->
        var retryClicks = 0
        harness.showDeck(
            messageId = "deck-pager-error",
            batchIndex = 1,
            hasMore = true,
            totalCount = 25,
            batchError = "网络开小差了",
            onRetry = { retryClicks += 1 },
        )
        val app = RuntimeEnvironment.getApplication()
        val nodes = harness.mergedNodes()
        assertTrue(nodes.hasText("网络开小差了"))
        val retry = nodes.firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == app.getString(R.string.dimension_deck_retry) } == true &&
                node.config.contains(SemanticsActions.OnClick)
        }
        assertNotNull("错误条应保留可点击重试按钮", retry)
        retry!!.click()
        assertEquals(1, retryClicks)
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

    private fun List<SemanticsNode>.hasText(value: String): Boolean = anyText(value)

    private fun List<SemanticsNode>.anyText(value: String): Boolean = any { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == value } == true
    }

    private fun List<SemanticsNode>.firstOrNullByDescription(value: String): SemanticsNode? = firstOrNull { node ->
        node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == value } == true
    }

    private fun List<SemanticsNode>.requireButton(description: String): SemanticsNode {
        val node = firstOrNullByDescription(description)
        assertNotNull("未找到无障碍按钮：$description", node)
        return node!!
    }

    private fun List<SemanticsNode>.requireText(value: String): SemanticsNode {
        val node = firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == value } == true
        }
        assertNotNull("未找到页码文案：$value", node)
        return node!!
    }

    private fun SemanticsNode.isDisabled(): Boolean = config.contains(SemanticsProperties.Disabled)

    private fun SemanticsNode.click() {
        val action = config.getOrNull(SemanticsActions.OnClick)?.action
        assertTrue("按钮缺少可点击语义", action != null && action.invoke())
    }

    private fun assertCompactButton(node: SemanticsNode, density: Float) {
        val widthDp = node.boundsInRoot.width / density
        val heightDp = node.boundsInRoot.height / density
        assertTrue("紧凑图标按钮宽度应约 32dp，实际 ${widthDp}dp", widthDp in 30f..34f)
        assertTrue("紧凑图标按钮高度应约 32dp，实际 ${heightDp}dp", heightDp in 30f..34f)
    }

    private fun assertCompactGap(left: SemanticsNode, right: SemanticsNode, density: Float) {
        val gapDp = (right.boundsInRoot.left - left.boundsInRoot.right) / density
        assertTrue("图标与页码间距应收紧到 4–8dp，实际 ${gapDp}dp", gapDp in 4f..8f)
    }

    private fun Harness.showDeck(
        messageId: String,
        batchIndex: Int,
        hasMore: Boolean,
        totalCount: Int,
        batchSize: Int = 18,
        batchLoading: Boolean = false,
        batchError: String? = null,
        itemCount: Int = 2,
        onPrev: () -> Unit = {},
        onNext: () -> Unit = {},
        onRetry: () -> Unit = {},
    ) {
        val items = (0 until itemCount).map { idx ->
            DimensionDeckItem(
                id = "item-$idx",
                title = "作品 $idx",
                subtitle = "作者",
            )
        }
        setContent {
            AgentAppTheme(appearance = AppearanceSettings()) {
                CompositionLocalProvider(LocalSquircleEnabled provides false) {
                    DimensionDeckCard(
                        messageId = messageId,
                        items = items,
                        batchIndex = batchIndex,
                        hasMore = hasMore,
                        totalCount = totalCount,
                        batchSize = batchSize,
                        assistantOverlay = false,
                        module = DimensionCardModule.MANGA,
                        batchLoading = batchLoading,
                        batchError = batchError,
                        emptyText = "",
                        onItemClick = {},
                        onPrevBatch = onPrev,
                        onNextBatch = onNext,
                        onRetryBatch = onRetry,
                        coverContent = { _, modifier ->
                            Box(
                                modifier = modifier
                                    .size(16.dp),
                            )
                        },
                    )
                }
            }
        }
        advance(8)
    }

    private class Harness(val activity: ComponentActivity) {
        val density: Float = activity.resources.displayMetrics.density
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

        fun tap(point: Offset) {
            val downTime = SystemClock.uptimeMillis()
            dispatchTouch(MotionEvent.ACTION_DOWN, downTime, point.x, point.y)
            dispatchTouch(MotionEvent.ACTION_UP, downTime, point.x, point.y)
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

        private fun dispatchTouch(action: Int, downTime: Long, x: Float, y: Float) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            try {
                root().view.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
            advance(1)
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
