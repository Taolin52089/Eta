package io.github.qilaiwing.eta.ui.components.chat

import android.app.Application
import android.graphics.Bitmap
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class DimensionDeckCoverClickTest {

    @Test
    fun loadingCoverDoesNotBlockParentClick() = withHarness { harness ->
        var parentClicks = 0
        harness.setContent {
            AgentAppTheme(appearance = AppearanceSettings()) {
                Box(
                    modifier = Modifier
                        .size(200.dp)
                        .clickable { parentClicks++ },
                ) {
                    MangaCoverThumbnailContent(
                        state = MangaCoverUiState.Loading,
                        onRetry = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        harness.advance(8)

        harness.tap(harness.enabledClickableBounds().center)
        assertEquals(1, parentClicks)
    }

    @Test
    fun loadedCoverDoesNotBlockParentClick() = withHarness { harness ->
        var parentClicks = 0
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        harness.setContent {
            AgentAppTheme(appearance = AppearanceSettings()) {
                Box(
                    modifier = Modifier
                        .size(200.dp)
                        .clickable { parentClicks++ },
                ) {
                    MangaCoverThumbnailContent(
                        state = MangaCoverUiState.Loaded(bitmap),
                        onRetry = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        harness.advance(8)

        harness.tap(harness.enabledClickableBounds().center)
        assertEquals(1, parentClicks)
    }

    @Test
    fun failedCoverRetriesOnIconAndLeavesRestClickable() = withHarness { harness ->
        var parentClicks = 0
        var retries = 0
        harness.setContent {
            AgentAppTheme(appearance = AppearanceSettings()) {
                Box(
                    modifier = Modifier
                        .size(200.dp)
                        .clickable { parentClicks++ },
                ) {
                    MangaCoverThumbnailContent(
                        state = MangaCoverUiState.Failed,
                        onRetry = { retries++ },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        harness.advance(8)

        val parentBounds = harness.enabledClickableBounds()
        harness.tap(parentBounds.center)
        assertEquals(1, retries)
        assertEquals(0, parentClicks)

        harness.tap(
            Offset(
                x = parentBounds.left + parentBounds.width / 8f,
                y = parentBounds.top + parentBounds.height / 8f,
            ),
        )
        assertEquals(1, retries)
        assertEquals(1, parentClicks)
    }

    @Test
    fun dimensionDeckCardFrontCardClickFiresWhenCoverIsLoading() = withHarness { harness ->
        var clickedId: String? = null
        harness.setContent {
            AgentAppTheme(appearance = AppearanceSettings()) {
                CompositionLocalProvider(LocalSquircleEnabled provides false) {
                    DimensionDeckCard(
                        messageId = "deck-click-test",
                        items = listOf(
                            DimensionDeckItem(id = "101", title = "第一本", subtitle = "作者"),
                            DimensionDeckItem(id = "102", title = "第二本", subtitle = "作者"),
                        ),
                        batchIndex = 1,
                        hasMore = false,
                        totalCount = 2,
                        assistantOverlay = false,
                        module = DimensionCardModule.MANGA,
                        emptyText = "",
                        onItemClick = { clickedId = it.id },
                        coverContent = { _, modifier ->
                            MangaCoverThumbnailContent(
                                state = MangaCoverUiState.Loading,
                                onRetry = {},
                                modifier = modifier,
                            )
                        },
                    )
                }
            }
        }
        harness.advance(8)

        harness.tap(harness.enabledClickableBounds().center)
        assertEquals("101", clickedId)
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

        fun tap(point: Offset) {
            val downTime = SystemClock.uptimeMillis()
            dispatchTouch(MotionEvent.ACTION_DOWN, downTime, point.x, point.y)
            dispatchTouch(MotionEvent.ACTION_UP, downTime, point.x, point.y)
        }

        fun enabledClickableBounds(): Rect {
            val node = semanticsNodes().firstOrNull { node ->
                node.config.contains(SemanticsActions.OnClick) &&
                    !node.config.contains(SemanticsProperties.Disabled)
            } ?: error("未找到可点击节点")
            return node.boundsInRoot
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

        private fun semanticsNodes(): List<SemanticsNode> {
            val result = mutableListOf<SemanticsNode>()
            fun collect(node: SemanticsNode) {
                result += node
                node.children.forEach(::collect)
            }
            collect(root().semanticsOwner.unmergedRootSemanticsNode)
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
