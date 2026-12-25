package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.agent.tasklist.TaskListItemSnapshot
import io.github.qilaiwing.eta.agent.tasklist.TaskListItemStatus
import io.github.qilaiwing.eta.agent.tasklist.TaskListSnapshot
import io.github.qilaiwing.eta.ui.components.chat.shell.ChatGlassCornerRadius
import io.github.qilaiwing.eta.ui.components.chat.shell.chatGlassSurfaceFallbackColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 两处任务清单的样式边界契约：
 * - 底部实时进度条继续复用 24dp 输入框玻璃容器（浅色兜底不再是纯白，见下方颜色断言）；
 * - 工作过程时间线里的归档任务清单改为命令/结果卡片的 10dp 浅底描边卡片，不再走输入框玻璃胶囊。
 */
class TaskListCardStyleTest {

    @Test
    fun liveTaskProgressCardKeepsInputGlassContainerRadius() {
        assertEquals(24.dp, ChatGlassCornerRadius)
    }

    @Test
    fun archivedTaskListUsesWorkProcessCardSurfaceSpec() {
        assertEquals(10.dp, WorkProcessCardStyle.CornerRadius)
        assertEquals(0.5.dp, WorkProcessCardStyle.BorderWidth)
        assertEquals(0.5f, WorkProcessCardStyle.BorderAlpha, 0.0001f)
        assertEquals(0.5.dp, WorkProcessCardStyle.DividerThickness)
        assertEquals(0.45f, WorkProcessCardStyle.DividerAlpha, 0.0001f)
        assertEquals(36.dp, WorkProcessCardStyle.HeaderMinHeight)
        assertEquals(12.dp, WorkProcessCardStyle.HeaderStartPadding)
        assertEquals(12.dp, WorkProcessCardStyle.ContentHorizontalPadding)
        assertEquals(10.dp, WorkProcessCardStyle.ContentVerticalPadding)
        assertTrue(
            "归档任务清单必须使用工作过程卡片的 10dp 圆角，不能回到 24dp 输入框玻璃胶囊",
            WorkProcessCardStyle.CornerRadius < ChatGlassCornerRadius,
        )
    }

    @Test
    fun taskListProgressFractionStaysSharedAcrossBothCards() {
        val halfDone = TaskListSnapshot(
            items = listOf(
                TaskListItemSnapshot("a", "完成", TaskListItemStatus.COMPLETED),
                TaskListItemSnapshot("b", "进行中", TaskListItemStatus.IN_PROGRESS),
            ),
        )
        assertEquals(0.5f, taskListProgressFraction(halfDone), 0.0001f)
        assertEquals(0f, taskListProgressFraction(TaskListSnapshot()), 0.0001f)
    }

    @Test
    fun lightFallbackSurfaceMatchesInputContainerInsteadOfPureWhite() {
        val pureWhite = Color(0xFFFFFFFF)

        assertEquals(
            Color(0xFFF5F6F8),
            chatGlassSurfaceFallbackColor(surface = pureWhite, surfaceContainer = pureWhite),
        )
    }

    @Test
    fun fallbackSurfaceUsesThemeContainerWhenDistinctOrDark() {
        val pureWhite = Color(0xFFFFFFFF)
        val lightContainer = Color(0xFFEFEFF2)
        val darkSurface = Color(0xFF121212)
        val darkContainer = Color(0xFF1E1E1E)

        assertEquals(
            lightContainer,
            chatGlassSurfaceFallbackColor(surface = pureWhite, surfaceContainer = lightContainer),
        )
        assertEquals(
            darkContainer,
            chatGlassSurfaceFallbackColor(surface = darkSurface, surfaceContainer = darkContainer),
        )
    }
}
