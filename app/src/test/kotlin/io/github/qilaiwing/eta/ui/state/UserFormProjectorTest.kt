package io.github.qilaiwing.eta.ui.state

import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.model.format.AgentTraceFormatter
import io.github.qilaiwing.eta.agent.runtime.ipc.AgentEvent
import io.github.qilaiwing.eta.agent.userform.AskUserQuestionToolCatalog
import io.github.qilaiwing.eta.agent.userform.UserFormActivityPayload
import io.github.qilaiwing.eta.agent.userform.UserFormAnswer
import io.github.qilaiwing.eta.agent.userform.UserFormCodec
import io.github.qilaiwing.eta.agent.userform.UserFormState
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserFormProjectorTest {
    private val arguments = """
        {
          "title": "选择方案",
          "questions": [{
            "id": "plan",
            "question": "用哪个方案？",
            "options": [
              {"id": "a", "label": "方案 A", "description": "改动小但扩展性一般。"},
              {"id": "b", "label": "方案 B", "description": "改动稍大但长期更稳。"}
            ],
            "recommended_option_id": "b",
            "recommendation_reason": "长期维护成本更低，适合后续继续迭代。"
          }]
        }
    """.trimIndent()

    @Test
    fun projectorKeepsPendingDefinitionThroughImmediateAwaitingUserFinishedEvent() {
        val projector = AgentRunMessageProjector(nowElapsedRealtime = { 1_000L })
        val formatter = AgentTraceFormatter()
        val call = AgentModelClient.ToolCall("call-q1", AskUserQuestionToolCatalog.TOOL_NAME, arguments)
        val pendingCommand = formatter.displayCommand(call, "run-1")
        assertNotNull(pendingCommand)
        val pendingPayload = UserFormActivityPayload.decode(pendingCommand)
        assertEquals(UserFormState.PENDING, pendingPayload?.state)
        assertEquals("run-1:call-q1", pendingPayload?.requestId)
        assertEquals("选择方案", pendingPayload?.spec?.title)
        assertEquals("b", pendingPayload?.spec?.questions?.single()?.recommendedOptionId)
        assertEquals(
            "长期维护成本更低，适合后续继续迭代。",
            pendingPayload?.spec?.questions?.single()?.recommendationReason,
        )

        val runId = "run-1"
        var messages = listOf<io.github.qilaiwing.eta.ui.model.AgentChatMessageUi>()
        messages = projector.startTool(
            runId,
            AgentEvent.ToolStarted(
                round = 1,
                toolCallId = "call-q1",
                name = AskUserQuestionToolCatalog.TOOL_NAME,
                argsPreview = formatter.summarizeArguments(call),
                command = pendingCommand,
            ),
            messages,
        )
        val started = messages.single() as ToolActivityMessageUi
        assertEquals(ToolActivityStatusUi.Running, started.status)
        assertEquals(pendingCommand, started.command)
        assertTrue(started.argumentsSummary.contains("1"))

        val spec = UserFormCodec.parseSpec(arguments)
        val awaitingCommand = UserFormActivityPayload.pending(
            requestId = "run-1:call-q1",
            runId = runId,
            toolCallId = "call-q1",
            spec = spec,
        ).encodeBounded()
        val toolResult = AgentModelClient.ToolResult(
            content = """{"ok":true,"status":"awaiting_user","request_id":"run-1:call-q1","answers":[],"message":"等待用户填写，答案将作为下一条用户消息发送"}""",
            command = awaitingCommand,
        )
        messages = projector.finishTool(
            runId,
            AgentEvent.ToolFinished(
                round = 1,
                toolCallId = "call-q1",
                name = AskUserQuestionToolCatalog.TOOL_NAME,
                resultSummary = formatter.summarizeResult(call, toolResult),
                imageCount = 0,
                imageBytes = 0,
                success = true,
                command = toolResult.command,
            ),
            messages,
        )
        val finished = messages.single() as ToolActivityMessageUi
        assertEquals(ToolActivityStatusUi.Success, finished.status)
        val finishedPayload = UserFormActivityPayload.decode(finished.command)
        assertEquals(UserFormState.PENDING, finishedPayload?.state)
        assertEquals("b", finishedPayload?.spec?.questions?.single()?.recommendedOptionId)
        assertTrue(
            finished.resultSummary.orEmpty().contains("等待填写") ||
                finished.resultSummary.orEmpty().contains("Awaiting"),
        )
    }

    @Test
    fun projectorAppliesTerminalAnswerCommandFromToolFinished() {
        val projector = AgentRunMessageProjector(nowElapsedRealtime = { 1_000L })
        val formatter = AgentTraceFormatter()
        val call = AgentModelClient.ToolCall("call-q1-old", AskUserQuestionToolCatalog.TOOL_NAME, arguments)
        val pendingCommand = formatter.displayCommand(call, "run-old")!!
        var messages = projector.startTool(
            "run-old",
            AgentEvent.ToolStarted(
                round = 1,
                toolCallId = "call-q1-old",
                name = AskUserQuestionToolCatalog.TOOL_NAME,
                argsPreview = formatter.summarizeArguments(call),
                command = pendingCommand,
            ),
            emptyList(),
        )
        val answeredCommand = UserFormActivityPayload.terminal(
            requestId = "run-old:call-q1-old",
            state = UserFormState.ANSWERED,
            spec = UserFormCodec.parseSpec(arguments),
            answers = listOf(UserFormAnswer("plan", listOf("b"))),
            runId = "run-old",
            toolCallId = "call-q1-old",
        ).encodeBounded()
        val toolResult = AgentModelClient.ToolResult(
            content = """{"ok":true,"status":"answered","request_id":"run-old:call-q1-old","answers":[{"question_id":"plan","selected":["b"],"other_text":"","note":""}]}""",
            command = answeredCommand,
        )
        messages = projector.finishTool(
            "run-old",
            AgentEvent.ToolFinished(
                round = 1,
                toolCallId = "call-q1-old",
                name = AskUserQuestionToolCatalog.TOOL_NAME,
                resultSummary = formatter.summarizeResult(call, toolResult),
                imageCount = 0,
                imageBytes = 0,
                success = true,
                command = toolResult.command,
            ),
            messages,
        )
        val finished = messages.single() as ToolActivityMessageUi
        assertEquals(ToolActivityStatusUi.Success, finished.status)
        val finishedPayload = UserFormActivityPayload.decode(finished.command)
        assertEquals(UserFormState.ANSWERED, finishedPayload?.state)
        assertEquals(listOf("b"), finishedPayload?.answers?.single()?.selected)
        assertTrue(
            finished.resultSummary.orEmpty().contains("已选择") ||
                finished.resultSummary.orEmpty().contains("Selected"),
        )
    }

    @Test
    fun interruptedRunTurnsPendingFormIntoMutedTerminalInUi() {
        val projector = AgentRunMessageProjector(nowElapsedRealtime = { 1_000L })
        val formatter = AgentTraceFormatter()
        val call = AgentModelClient.ToolCall("call-q2", AskUserQuestionToolCatalog.TOOL_NAME, arguments)
        val pendingCommand = formatter.displayCommand(call, "run-2")!!
        var messages = projector.startTool(
            "run-2",
            AgentEvent.ToolStarted(
                round = 1,
                toolCallId = "call-q2",
                name = AskUserQuestionToolCatalog.TOOL_NAME,
                argsPreview = formatter.summarizeArguments(call),
                command = pendingCommand,
            ),
            emptyList(),
        )
        messages = projector.finalizeRun("run-2", messages)
        val message = messages.single() as ToolActivityMessageUi
        assertEquals(ToolActivityStatusUi.Unknown, message.status)
        val pending = UserFormActivityPayload.decode(message.command)
        assertEquals(UserFormState.PENDING, pending?.state)
    }

    @Test
    fun cancelledAndSkippedResultsSummarizeDistinctly() {
        val formatter = AgentTraceFormatter()
        val call = AgentModelClient.ToolCall("call-q3", AskUserQuestionToolCatalog.TOOL_NAME, arguments)
        val skipped = formatter.summarizeResult(
            call,
            AgentModelClient.ToolResult(
                content = """{"ok":true,"status":"skipped","request_id":"r:c","answers":[]}""",
            ),
        )
        val cancelled = formatter.summarizeResult(
            call,
            AgentModelClient.ToolResult(
                content = """{"ok":false,"status":"cancelled","request_id":"r:c","code":"USER_CANCELLED","answers":[]}""",
            ),
        )
        val unavailable = formatter.summarizeResult(
            call,
            AgentModelClient.ToolResult(
                content = """{"ok":false,"status":"unavailable","request_id":"r:c","code":"USER_INPUT_UNAVAILABLE","answers":[]}""",
            ),
        )
        listOf(skipped, cancelled, unavailable).forEach { assertTrue(it.isNotBlank()) }
        assertTrue(skipped.contains("跳过") || skipped.contains("Skipped"))
        assertTrue(cancelled.contains("取消") || cancelled.contains("Cancelled"))
        assertTrue(unavailable.contains("不可用") || unavailable.contains("Unavailable"))
    }
}
