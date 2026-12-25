package io.github.qilaiwing.eta.ui.components.chat

import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.tasklist.TaskListItemSnapshot
import io.github.qilaiwing.eta.agent.tasklist.TaskListItemStatus
import io.github.qilaiwing.eta.agent.tasklist.TaskListSnapshot
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import java.time.Duration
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * 任务清单卡片的交互契约：底部实时进度条与工作过程归档清单已拆成各自的容器样式，
 * 但摘要文案、进度展示与展开/收起行为必须继续保持一致。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class TaskListCardUiTest {

    private val snapshot = TaskListSnapshot(
        title = "发布",
        items = listOf(
            TaskListItemSnapshot(id = "a", title = "解析", status = TaskListItemStatus.COMPLETED),
            TaskListItemSnapshot(id = "b", title = "渲染", status = TaskListItemStatus.IN_PROGRESS),
            TaskListItemSnapshot(id = "c", title = "归档", status = TaskListItemStatus.PENDING),
        ),
    )

    @Test
    fun archivedAndLiveTaskListKeepTextAndExpandCollapse() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val context = RuntimeEnvironment.getApplication()
        val looper = shadowOf(Looper.getMainLooper())
        val frameClock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(scope.coroutineContext)

        fun settle() {
            repeat(8) {
                Snapshot.sendApplyNotifications()
                looper.idleFor(Duration.ofMillis(16))
                frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
                forceLayoutTree(activity.window.decorView)
                measureAndLayoutActivity(activity)
                looper.idle()
            }
        }

        try {
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            val view = ComposeView(activity)
            view.setParentCompositionContext(recomposer)
            view.setContent {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    Column {
                        ArchivedTaskListWorkRow(snapshot = snapshot, running = false)
                        LiveTaskProgressBar(snapshot = snapshot)
                    }
                }
            }
            activity.setContentView(view)
            settle()

            val archivedSummary = context.getString(R.string.task_list_archived_summary, 1, 3) + " · 发布"
            val liveSummary = context.getString(R.string.task_list_progress_running, 1, 3, "渲染")
            val expandLabel = context.getString(R.string.task_list_expand)
            val collapseLabel = context.getString(R.string.task_list_collapse)

            val collapsed = collectSemanticsNodes(activity.window.decorView, merged = true)
            val collapsedTexts = collapsed.textValues()
            assertTrue(collapsedTexts.contains(archivedSummary))
            assertTrue(collapsedTexts.contains(liveSummary))
            assertFalse(collapsedTexts.contains("解析"))
            assertFalse(collapsedTexts.contains("归档"))

            val collapsedExpanders = collapsed.filter { it.hasContentDescription(expandLabel) }
            assertEquals(2, collapsedExpanders.size)

            collapsedExpanders[0].click()
            settle()
            val archivedExpanded = collectSemanticsNodes(activity.window.decorView, merged = true)
            val expandedTexts = archivedExpanded.textValues()
            assertTrue(expandedTexts.contains(archivedSummary))
            assertTrue(expandedTexts.contains(liveSummary))
            assertTrue(expandedTexts.contains("解析"))
            assertTrue(expandedTexts.contains("渲染"))
            assertTrue(expandedTexts.contains("归档"))
            assertEquals(1, archivedExpanded.count { it.hasContentDescription(collapseLabel) })
            assertEquals(1, archivedExpanded.count { it.hasContentDescription(expandLabel) })

            archivedExpanded.first { it.hasContentDescription(expandLabel) }.click()
            settle()
            val bothExpanded = collectSemanticsNodes(activity.window.decorView, merged = true)
            assertEquals(2, bothExpanded.count { it.hasContentDescription(collapseLabel) })
            assertEquals(1, bothExpanded.textValues().count { it == archivedSummary })
            assertEquals(1, bothExpanded.textValues().count { it == liveSummary })
            assertEquals(2, bothExpanded.textValues().count { it == "解析" })
            assertEquals(2, bothExpanded.textValues().count { it == "归档" })

            bothExpanded.first { it.hasContentDescription(collapseLabel) }.click()
            settle()
            val archivedCollapsed = collectSemanticsNodes(activity.window.decorView, merged = true)
            assertEquals(1, archivedCollapsed.count { it.hasContentDescription(collapseLabel) })
            assertEquals(1, archivedCollapsed.count { it.hasContentDescription(expandLabel) })
        } finally {
            recomposer.cancel()
            scope.cancel()
            controller.pause().stop().destroy()
        }
    }

    private fun List<SemanticsNode>.textValues(): List<String> = flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
    }

    private fun SemanticsNode.hasContentDescription(label: String): Boolean =
        config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == label } == true

    private fun SemanticsNode.click() {
        val action = config.getOrNull(SemanticsActions.OnClick)?.action
        assertTrue("Expected clickable semantics node", action != null && action.invoke())
    }

    private fun forceLayoutTree(view: View) {
        view.forceLayout()
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) forceLayoutTree(view.getChildAt(index))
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
                    try {
                        val ownerField = child.javaClass.getMethod("getSemanticsOwner")
                        val semanticsOwner = ownerField.invoke(child)
                        val rootMethod = if (merged) "getRootSemanticsNode" else "getUnmergedRootSemanticsNode"
                        val rootNode = semanticsOwner.javaClass
                            .getMethod(rootMethod)
                            .invoke(semanticsOwner) as SemanticsNode
                        fun collect(node: SemanticsNode) {
                            result.add(node)
                            node.children.forEach(::collect)
                        }
                        collect(rootNode)
                    } catch (_: Throwable) {
                        // 非 Compose 语义宿主视图在遍历中跳过。
                    }
                }
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    visitView(view.getChildAt(i))
                }
            }
        }
        visitView(root)
        return result
    }
}
