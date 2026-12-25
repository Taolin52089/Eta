package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.agent.imagegen.ImageGenToolCatalog
import io.github.qilaiwing.eta.ui.model.AgentChatMessageUi
import io.github.qilaiwing.eta.ui.model.AgentMessageUi
import io.github.qilaiwing.eta.ui.model.SuggestionChipsMessageUi
import io.github.qilaiwing.eta.ui.model.SystemNoticeCode
import io.github.qilaiwing.eta.ui.model.SystemNoticeMessageUi
import io.github.qilaiwing.eta.ui.model.ThinkingMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi
import io.github.qilaiwing.eta.ui.model.ToolSummaryMessageUi
import io.github.qilaiwing.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatDisplayFilterTest {
    private fun tool(
        id: String,
        name: String = "run_command",
        status: ToolActivityStatusUi = ToolActivityStatusUi.Running,
    ) = ToolActivityMessageUi(
        id = id,
        toolName = name,
        status = status,
        argumentsSummary = "args-$id",
        resultSummary = "result-$id",
    )

    private val user = UserMessageUi(id = "user-1", content = "hello")
    private val thinking = ThinkingMessageUi(id = "think-1", content = "secret thinking", isStreaming = true)
    private val tool = tool("tool-1")
    private val toolSummary = ToolSummaryMessageUi(id = "summary-1", tools = listOf("read_file"))
    private val answer = AgentMessageUi(id = "answer-1", content = "final answer")

    @Test
    fun thinkingEnabledKeepsWorkProcessMessages() {
        val messages = listOf(user, thinking, tool, toolSummary, answer)
        val filtered = messages.filterForChatDisplay(showThinkingProcess = true)
        assertEquals(messages, filtered)
    }

    @Test
    fun thinkingDisabledRemovesThinkingToolsAndSummariesBeforeTimeline() {
        val messages = listOf<AgentChatMessageUi>(
            user,
            thinking,
            tool,
            tool("image-tool", ImageGenToolCatalog.TOOL_NAME, ToolActivityStatusUi.Success),
            toolSummary,
            SystemNoticeMessageUi(id = "notice-1", code = SystemNoticeCode.Stopped),
            SystemNoticeMessageUi(id = "compact-1", code = SystemNoticeCode.ContextCompaction),
            SuggestionChipsMessageUi(id = "chips-1", prompts = listOf("next")),
            answer,
            AgentMessageUi(id = "blank-1", content = "", isStreaming = true),
            UserMessageUi(id = "hidden-user", content = "hidden", hiddenFromUi = true),
        )
        val filtered = messages.filterForChatDisplay(showThinkingProcess = false)
        assertEquals(
            listOf("user-1", "notice-1", "compact-1", "chips-1", "answer-1"),
            filtered.map { it.id },
        )
        val timeline = filtered.toTimelineEntries()
        assertTrue(timeline.none { it is AgentTimelineEntry.WorkProcess })
        assertEquals(listOf("user-1", "notice-1", "compact-1", "chips-1", "answer-1"), timeline.map { it.key })
    }

    @Test
    fun thinkingOnlyTurnLeavesNoWorkProcessEntry() {
        val filtered = listOf(user, thinking, tool).filterForChatDisplay(showThinkingProcess = false)
        assertEquals(listOf("user-1"), filtered.map { it.id })
        val timeline = filtered.toTimelineEntries()
        assertEquals(1, timeline.size)
        assertTrue(timeline.single() is AgentTimelineEntry.Message)
    }

    @Test
    fun placeholderShownWhileWaitingForFirstTextWhenThinkingHidden() {
        val visible = listOf(user, thinking, tool).filterForChatDisplay(showThinkingProcess = false)
        assertTrue(shouldShowStreamingPlaceholder(visible, isStreaming = true, showThinkingProcess = false))
        assertFalse(shouldShowStreamingPlaceholder(visible, isStreaming = false, showThinkingProcess = false))
    }

    @Test
    fun placeholderHiddenOnceStreamingAnswerTextArrives() {
        val streaming = AgentMessageUi(id = "answer-stream", content = "partial", isStreaming = true)
        val visible = listOf(user, streaming).filterForChatDisplay(showThinkingProcess = false)
        assertFalse(shouldShowStreamingPlaceholder(visible, isStreaming = true, showThinkingProcess = false))
        assertFalse(shouldShowStreamingPlaceholder(visible, isStreaming = true, showThinkingProcess = true))
    }

    @Test
    fun placeholderShownWhenWaitingForNextBlockAfterFinalizedAnswerAndHiddenTools() {
        val visible = listOf(
            user,
            AgentMessageUi(id = "old-answer", content = "first part", isStreaming = false),
            tool("tool-2"),
        ).filterForChatDisplay(showThinkingProcess = false)
        assertTrue(shouldShowStreamingPlaceholder(visible, isStreaming = true, showThinkingProcess = false))
    }

    @Test
    fun thinkingEnabledUsesWorkProcessInsteadOfPlaceholderOnceThinkingOrToolAppears() {
        assertTrue(
            shouldShowStreamingPlaceholder(
                listOf(user),
                isStreaming = true,
                showThinkingProcess = true,
            ),
        )
        assertTrue(
            shouldShowStreamingPlaceholder(
                emptyList(),
                isStreaming = true,
                showThinkingProcess = true,
            ),
        )
        assertFalse(
            shouldShowStreamingPlaceholder(
                listOf(user, thinking),
                isStreaming = true,
                showThinkingProcess = true,
            ),
        )
        assertFalse(
            shouldShowStreamingPlaceholder(
                listOf(user, tool),
                isStreaming = true,
                showThinkingProcess = true,
            ),
        )
    }

    @Test
    fun assistantBubbleMirrorsUserBubbleCornerTokensAndSharesPadding() {
        // 用户气泡靠右：小收角在右下角；助手气泡靠左：小收角在左下角。
        assertEquals(22.dp, UserBubbleCorners.topStart)
        assertEquals(22.dp, UserBubbleCorners.topEnd)
        assertEquals(4.dp, UserBubbleCorners.bottomEnd)
        assertEquals(22.dp, UserBubbleCorners.bottomStart)
        assertEquals(14.dp, OverlayUserBubbleCorners.topStart)
        assertEquals(14.dp, OverlayUserBubbleCorners.topEnd)
        assertEquals(4.dp, OverlayUserBubbleCorners.bottomEnd)
        assertEquals(14.dp, OverlayUserBubbleCorners.bottomStart)

        assertEquals(22.dp, AssistantBubbleCorners.topStart)
        assertEquals(22.dp, AssistantBubbleCorners.topEnd)
        assertEquals(22.dp, AssistantBubbleCorners.bottomEnd)
        assertEquals(4.dp, AssistantBubbleCorners.bottomStart)
        assertEquals(14.dp, OverlayAssistantBubbleCorners.topStart)
        assertEquals(14.dp, OverlayAssistantBubbleCorners.topEnd)
        assertEquals(14.dp, OverlayAssistantBubbleCorners.bottomEnd)
        assertEquals(4.dp, OverlayAssistantBubbleCorners.bottomStart)

        assertEquals(UserBubbleShape, userBubbleShape(assistantOverlay = false))
        assertEquals(OverlayUserBubbleShape, userBubbleShape(assistantOverlay = true))
        assertEquals(AssistantBubbleShape, assistantBubbleShape(assistantOverlay = false))
        assertEquals(OverlayAssistantBubbleShape, assistantBubbleShape(assistantOverlay = true))
        assertEquals(
            RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomEnd = 22.dp, bottomStart = 4.dp),
            AssistantBubbleShape,
        )
        assertEquals(
            RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomEnd = 14.dp, bottomStart = 4.dp),
            OverlayAssistantBubbleShape,
        )
        assertTrue("assistant shape must mirror user shape", AssistantBubbleShape != UserBubbleShape)
        assertTrue("overlay assistant shape must mirror overlay user shape", OverlayAssistantBubbleShape != OverlayUserBubbleShape)

        assertEquals(ChatBubblePaddingHorizontal, chatBubbleHorizontalPadding(assistantOverlay = false))
        assertEquals(ChatBubblePaddingVertical, chatBubbleVerticalPadding(assistantOverlay = false))
        assertEquals(OverlayChatBubblePaddingHorizontal, chatBubbleHorizontalPadding(assistantOverlay = true))
        assertEquals(OverlayChatBubblePaddingVertical, chatBubbleVerticalPadding(assistantOverlay = true))
        assertEquals(16.dp, chatBubbleHorizontalPadding(assistantOverlay = false))
        assertEquals(10.5.dp, chatBubbleVerticalPadding(assistantOverlay = false))
        assertEquals(14.dp, chatBubbleHorizontalPadding(assistantOverlay = true))
        assertEquals(9.dp, chatBubbleVerticalPadding(assistantOverlay = true))
    }

    @Test
    fun assistantBubblePaletteIsFixedWhiteWithDarkReadableInk() {
        val normal = assistantBubblePalette()
        assertEquals(Color.White, normal.container)
        assertEquals(AssistantBubbleInk, normal.content)
        assertTrue("white bubble content must be dark", normal.content.luminance() < 0.2f)

        val weak = assistantBubblePalette(isSystemNotice = true)
        assertTrue(weak.container != normal.container)
        assertEquals(AssistantBubbleWeakWhite, weak.container)
        assertEquals(AssistantBubbleWeakInk, weak.content)
        assertTrue("weak bubble content must stay dark", weak.content.luminance() < 0.5f)
        assertTrue("weak bubble must stay in white family", weak.container.luminance() > 0.7f)
    }

    @Test
    fun assistantBubbleWidthsStayBounded() {
        // 手机：可用宽度 92% 与 316dp 上限取较小值；短回复可收缩。
        assertEquals(316.dp, chatBubbleMaxWidth(400.dp, assistantOverlay = false, wideScreen = false))
        assertEquals(276.dp, chatBubbleMaxWidth(300.dp, assistantOverlay = false, wideScreen = false))
        assertEquals(294.4f, chatBubbleMaxWidth(320.dp, assistantOverlay = false, wideScreen = false).value, 0.001f)
        // 宽屏：上限 520dp。
        assertEquals(520.dp, chatBubbleMaxWidth(800.dp, assistantOverlay = false, wideScreen = true))
        // 浮窗：248dp 上限且不超过可用宽度 92%。
        assertEquals(248.dp, chatBubbleMaxWidth(320.dp, assistantOverlay = true, wideScreen = false))
        assertEquals(184.dp, chatBubbleMaxWidth(200.dp, assistantOverlay = true, wideScreen = false))
        assertTrue(chatBubbleMaxWidth(300.dp, assistantOverlay = false, wideScreen = false) <= 300.dp)
        assertTrue(chatBubbleMaxWidth(200.dp, assistantOverlay = true, wideScreen = false) <= 200.dp)
    }
}
