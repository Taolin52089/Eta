package io.github.qilaiwing.eta.agent.runtime.ipc

import io.github.qilaiwing.eta.agent.userform.AskUserQuestionToolCatalog
import io.github.qilaiwing.eta.agent.userform.UserFormActivityPayload
import io.github.qilaiwing.eta.agent.userform.UserFormAnswer
import io.github.qilaiwing.eta.agent.userform.UserFormCodec
import io.github.qilaiwing.eta.agent.userform.UserFormLimits
import io.github.qilaiwing.eta.agent.userform.UserFormOption
import io.github.qilaiwing.eta.agent.userform.UserFormQuestion
import io.github.qilaiwing.eta.agent.userform.UserFormState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UserFormRuntimeWireTest {
    private val spec = UserFormCodec.parseSpec(
        """
        {
          "title": "选择",
          "questions": [{
            "id": "q1",
            "question": "选哪个？",
            "options": [{"id": "a", "label": "甲"}, {"id": "b", "label": "乙"}]
          }]
        }
        """.trimIndent(),
    )

    @Test
    fun toolEventsRoundTripPendingAndTerminalUserFormCommands() {
        val pendingCommand = UserFormActivityPayload.pending(
            requestId = "run-1:call-1",
            runId = "run-1",
            toolCallId = "call-1",
            spec = spec,
        ).encodeBounded()
        val answeredCommand = UserFormActivityPayload.terminal(
            requestId = "run-1:call-1",
            state = UserFormState.ANSWERED,
            spec = spec,
            answers = listOf(UserFormAnswer("q1", listOf("b"), note = "备注")),
            runId = "run-1",
            toolCallId = "call-1",
        ).encodeBounded()
        val events = listOf(
            AgentEvent.ToolStarted(
                round = 1,
                toolCallId = "call-1",
                name = AskUserQuestionToolCatalog.TOOL_NAME,
                argsPreview = "等待选择 · 1 个问题",
                command = pendingCommand,
            ),
            AgentEvent.ToolFinished(
                round = 1,
                toolCallId = "call-1",
                name = AskUserQuestionToolCatalog.TOOL_NAME,
                resultSummary = "已选择 · 1 项",
                imageCount = 0,
                imageBytes = 0,
                success = true,
                command = answeredCommand,
            ),
        )
        events.forEach { event ->
            val restored = AgentRuntimeWire.eventFromBundle(AgentRuntimeWire.eventToBundle(event))
            assertEquals(event, restored)
            val codecRestored = AgentEventJsonCodec.decode(AgentEventJsonCodec.encode(event))
            assertEquals(event, codecRestored)
        }
        val started = AgentRuntimeWire.eventFromBundle(AgentRuntimeWire.eventToBundle(events[0])) as AgentEvent.ToolStarted
        val pending = UserFormActivityPayload.decode(started.command)
        assertEquals(UserFormState.PENDING, pending?.state)
        assertEquals(UserFormState.PENDING_WIRE_VALUE, pending?.state?.wireValue)
        assertEquals("run-1:call-1", pending?.requestId)
        assertEquals("选择", pending?.spec?.title)

        val finished = AgentRuntimeWire.eventFromBundle(AgentRuntimeWire.eventToBundle(events[1])) as AgentEvent.ToolFinished
        val answered = UserFormActivityPayload.decode(finished.command)
        assertEquals(UserFormState.ANSWERED, answered?.state)
        assertEquals(listOf("b"), answered?.answers?.single()?.selected)
    }

    @Test
    fun oversizedUserFormCommandsAreSanitizedAndMalformedPayloadsStaySafe() {
        val hugeSpec = spec.copy(
            description = "描".repeat(400),
            questions = (1..5).map { q ->
                UserFormQuestion(
                    id = "q$q",
                    question = "问".repeat(400),
                    description = "说".repeat(250),
                    options = (1..8).map { o ->
                        UserFormOption("o$o", "选".repeat(70), "明".repeat(180))
                    },
                )
            },
        )
        val hugePayload = UserFormActivityPayload.terminal(
            requestId = "run-huge:call-huge",
            state = UserFormState.ANSWERED,
            spec = hugeSpec,
            answers = (1..5).map { q -> UserFormAnswer("q$q", listOf("o1", "o2"), otherText = "文".repeat(50)) },
        )
        // 绕过 encodeBounded 直接生成超长但合法 JSON，验证 Wire 层会校验并压到上限内。
        val rawOversized = UserFormCodec.encodePayload(hugePayload)
        assertTrue(rawOversized.length > UserFormLimits.MAX_PAYLOAD_CHARS)

        val started = AgentEvent.ToolStarted(
            round = 1,
            toolCallId = "call-huge",
            name = AskUserQuestionToolCatalog.TOOL_NAME,
            argsPreview = "等待选择 · 5 个问题",
            command = rawOversized,
        )
        val startedBundle = AgentRuntimeWire.eventToBundle(started)
        val restoredStarted = AgentRuntimeWire.eventFromBundle(startedBundle) as AgentEvent.ToolStarted
        val wireCommand = restoredStarted.command.orEmpty()
        assertTrue(wireCommand.length <= UserFormLimits.MAX_PAYLOAD_CHARS)
        val decoded = UserFormActivityPayload.decode(wireCommand)
        assertNotNull(decoded)
        assertEquals(UserFormState.ANSWERED, decoded!!.state)

        val malformed = AgentEvent.ToolFinished(
            round = 1,
            toolCallId = "call-bad",
            name = AskUserQuestionToolCatalog.TOOL_NAME,
            resultSummary = "失败",
            imageCount = 0,
            imageBytes = 0,
            success = false,
            command = "not-json-" + "x".repeat(40_000),
        )
        val restoredMalformed = AgentRuntimeWire.eventFromBundle(AgentRuntimeWire.eventToBundle(malformed)) as AgentEvent.ToolFinished
        val safeCommand = restoredMalformed.command.orEmpty()
        assertTrue(safeCommand.length <= 16_000)
        assertNull(UserFormActivityPayload.decode(safeCommand))
    }
}
