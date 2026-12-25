package io.github.qilaiwing.eta.agent.userform

import io.github.qilaiwing.eta.agent.model.AgentMessage
import io.github.qilaiwing.eta.agent.model.catalog.AgentToolCatalog
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.model.provider.AgentProviderClient
import io.github.qilaiwing.eta.agent.model.provider.AssistantStopReason
import io.github.qilaiwing.eta.agent.model.provider.EndpointKind
import io.github.qilaiwing.eta.agent.model.provider.ProviderCapabilities
import io.github.qilaiwing.eta.agent.model.provider.ProviderEvent
import io.github.qilaiwing.eta.agent.model.provider.ProviderRequest
import io.github.qilaiwing.eta.agent.model.provider.ProviderResponse
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import io.github.qilaiwing.eta.agent.runtime.ipc.AgentEvent
import io.github.qilaiwing.eta.agent.tool.AgentToolCapabilities
import java.util.Collections
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AskUserQuestionAgentLoopTest {
    private val questionArgs = """
        {
          "title": "饮料偏好",
          "description": "帮我选一杯适合现在的饮料。",
          "questions": [{
            "id": "drink",
            "question": "想喝什么？",
            "options": [
              {"id": "tea", "label": "茶", "description": "清爽低负担，适合不想摄入太多糖分时。"},
              {"id": "coffee", "label": "咖啡", "description": "提神快，但下午晚些时候可能影响睡眠。"}
            ],
            "recommended_option_id": "tea",
            "recommendation_reason": "现在已接近傍晚，茶更稳妥，咖啡可能影响今晚睡眠。"
          }]
        }
    """.trimIndent()

    @Test
    fun loopReturnsAwaitingUserImmediatelyAndFinishesNormallyWithoutBlocking() {
        val broker = PendingInputBroker()
        val controller = AgentRunController()
        val events = Collections.synchronizedList(mutableListOf<AgentEvent>())
        val provider = ScriptedProvider(
            first = assistant(
                toolCalls = listOf(
                    AgentModelClient.ToolCall("q_call1", AskUserQuestionToolCatalog.TOOL_NAME, questionArgs),
                ),
            ),
            second = { request ->
                val toolResult = request.messages.filterIsInstance<AgentMessage.ToolResult>().last()
                val payload = JSONObject(toolResult.content)
                assertTrue(payload.getBoolean("ok"))
                assertEquals("awaiting_user", payload.getString("status"))
                assertEquals("run-loop:q_call1", payload.getString("request_id"))
                assertEquals(0, payload.getJSONArray("answers").length())
                assertTrue(payload.getString("message").contains("下一条用户消息"))
                assistant(content = "已请你选择饮料，填好后我会继续。")
            },
        )
        val executor = AskUserQuestionToolExecutor(
            runId = "run-loop",
            broker = broker,
            isAvailable = { true },
            isEnabled = { true },
        )
        val startedAt = System.nanoTime()
        val completed = AgentModelClient.complete(
            config = modelConfig(),
            prompt = "帮我点一杯",
            toolExecutor = executor,
            provider = provider,
            runController = controller,
            operationId = "run-loop",
            capabilitiesProvider = { AgentToolCapabilities(rootAvailable = false, userInputAvailable = true) },
            onEvent = { event -> events += event },
        )
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
        assertTrue("loop must not block waiting for user input (elapsed=${elapsedMs}ms)", elapsedMs < 2_500)
        assertEquals("已请你选择饮料，填好后我会继续。", completed.content)
        assertFalse(controller.isCancelled)

        val started = events.filterIsInstance<AgentEvent.ToolStarted>().single()
        val startedPayload = UserFormActivityPayload.decode(started.command)
        assertNotNull(startedPayload)
        assertEquals("run-loop:q_call1", startedPayload!!.requestId)
        assertEquals(UserFormState.PENDING, startedPayload.state)
        assertEquals("饮料偏好", startedPayload.spec?.title)
        assertEquals("tea", startedPayload.spec?.questions?.single()?.recommendedOptionId)
        val argumentSummary = started.summaryForTest()
        assertTrue(
            argumentSummary,
            argumentSummary.contains("等待选择") || argumentSummary.contains("Waiting for input"),
        )
        assertTrue(argumentSummary.contains("1"))

        val finishedEvent = events.filterIsInstance<AgentEvent.ToolFinished>().single()
        val finishedPayload = UserFormActivityPayload.decode(finishedEvent.command)
        assertEquals(UserFormState.PENDING, finishedPayload?.state)
        assertEquals("run-loop:q_call1", finishedPayload?.requestId)
        assertEquals(UserFormState.PENDING_WIRE_VALUE, finishedPayload?.state?.wireValue)
        assertEquals("tea", finishedPayload?.spec?.questions?.single()?.recommendedOptionId)
        assertTrue(
            finishedEvent.resultSummary,
            finishedEvent.resultSummary.contains("等待填写") || finishedEvent.resultSummary.contains("Awaiting"),
        )
        assertTrue(finishedEvent.success == true)
        assertEquals(2, provider.requestCount)
        assertTrue(provider.firstRequestTools.any { it == AskUserQuestionToolCatalog.TOOL_NAME })

        // run 已正常完成，但待填写表单仍保留在 Broker 中等待用户填写后再进入下一轮用户消息。
        assertTrue(broker.isPending("run-loop:q_call1"))
        assertEquals(1, broker.pendingCount())
        val submitted = broker.submit(
            "run-loop:q_call1",
            listOf(UserFormAnswer("drink", listOf("tea"))),
        )
        assertTrue(submitted is PendingInputBroker.SubmitOutcome.Accepted)
        assertEquals(UserFormState.ANSWERED, (submitted as PendingInputBroker.SubmitOutcome.Accepted).state.state)
        assertEquals(0, broker.pendingCount())
    }

    @Test
    fun unavailableCapabilityHidesToolFromCatalogAndNeverReachesBroker() {
        val broker = PendingInputBroker()
        val provider = ScriptedProvider(
            first = assistant(
                toolCalls = listOf(
                    AgentModelClient.ToolCall("q_hidden", AskUserQuestionToolCatalog.TOOL_NAME, questionArgs),
                ),
            ),
            second = { request ->
                val toolResult = request.messages.filterIsInstance<AgentMessage.ToolResult>().last()
                val payload = JSONObject(toolResult.content)
                assertFalse(payload.getBoolean("ok"))
                assertEquals("TOOL_NOT_AVAILABLE", payload.getString("code"))
                assistant(content = "无法提问，继续执行。")
            },
        )
        val result = AgentModelClient.complete(
            config = modelConfig(),
            prompt = "定时任务",
            toolExecutor = AskUserQuestionToolExecutor(
                runId = "run-scheduled",
                broker = broker,
                isAvailable = { false },
                isEnabled = { true },
            ),
            provider = provider,
            operationId = "run-scheduled",
            capabilitiesProvider = { AgentToolCapabilities(rootAvailable = false, userInputAvailable = false) },
        )
        assertEquals("无法提问，继续执行。", result.content)
        assertFalse(provider.firstRequestTools.any { it == AskUserQuestionToolCatalog.TOOL_NAME })
        assertEquals(0, broker.pendingCount())
    }

    @Test
    fun exposedButNotExecutableReturnsStructuredUnavailable() {
        val broker = PendingInputBroker()
        val provider = ScriptedProvider(
            first = assistant(
                toolCalls = listOf(
                    AgentModelClient.ToolCall("q_compact", AskUserQuestionToolCatalog.TOOL_NAME, questionArgs),
                ),
            ),
            second = { request ->
                val toolResult = request.messages.filterIsInstance<AgentMessage.ToolResult>().last()
                val payload = JSONObject(toolResult.content)
                assertFalse(payload.getBoolean("ok"))
                assertEquals("unavailable", payload.getString("status"))
                assertEquals("USER_INPUT_UNAVAILABLE", payload.getString("code"))
                assistant(content = "继续。")
            },
        )
        val result = AgentModelClient.complete(
            config = modelConfig(),
            prompt = "压缩场景",
            toolExecutor = AskUserQuestionToolExecutor(
                runId = "run-compact",
                broker = broker,
                isAvailable = { false },
                isEnabled = { true },
            ),
            provider = provider,
            operationId = "run-compact",
            capabilitiesProvider = { AgentToolCapabilities(rootAvailable = false, userInputAvailable = true) },
        )
        assertEquals("继续。", result.content)
        assertTrue(provider.firstRequestTools.any { it == AskUserQuestionToolCatalog.TOOL_NAME })
        assertEquals(0, broker.pendingCount())
    }

    @Test
    fun availabilityGateAndCatalogProjectionKeepToolToMainChat() {
        assertTrue(UserQuestionAvailability.isExposedInCatalog("agent_ui", scheduledRun = false))
        assertFalse(UserQuestionAvailability.isExposedInCatalog("agent_ui", scheduledRun = true))
        assertFalse(UserQuestionAvailability.isExposedInCatalog("eta_voice", scheduledRun = false))
        assertFalse(UserQuestionAvailability.isExposedInCatalog(null, scheduledRun = false))
        assertTrue(UserQuestionAvailability.isExecutable("chat", "agent_ui", scheduledRun = false))
        assertFalse(UserQuestionAvailability.isExecutable("compact", "agent_ui", scheduledRun = false))
        assertFalse(UserQuestionAvailability.isExecutable("chat", "agent_ui", scheduledRun = true))

        val exposedCatalog = AgentToolCatalog.build(
            terminalTools = false,
            browserTools = false,
            capabilities = AgentToolCapabilities(rootAvailable = false, userInputAvailable = true),
        )
        assertTrue(UserQuestionAvailability.containsUserQuestion(exposedCatalog))
        val hiddenCatalog = AgentToolCatalog.build(
            terminalTools = false,
            browserTools = false,
            capabilities = AgentToolCapabilities(rootAvailable = false, userInputAvailable = false),
        )
        assertFalse(UserQuestionAvailability.containsUserQuestion(hiddenCatalog))
        val disabledCatalog = AgentToolCatalog.build(
            terminalTools = false,
            browserTools = false,
            capabilities = AgentToolCapabilities(rootAvailable = false, userInputAvailable = true),
            disabledTools = setOf(AskUserQuestionToolCatalog.TOOL_NAME),
        )
        assertFalse(UserQuestionAvailability.containsUserQuestion(disabledCatalog))

        val subagentFiltered = UserQuestionAvailability.subagentToolFilter().invoke(exposedCatalog)
        assertFalse(UserQuestionAvailability.containsUserQuestion(subagentFiltered))
        assertEquals(exposedCatalog.length() - 1, subagentFiltered.length())
        assertNull(McpServerToolPolicyProbe.tierOf(AskUserQuestionToolCatalog.TOOL_NAME))
    }

    private fun AgentEvent.ToolStarted.summaryForTest(): String =
        io.github.qilaiwing.eta.agent.model.format.AgentTraceFormatter().let { formatter ->
            formatter.summarizeArguments(
                AgentModelClient.ToolCall(
                    id = toolCallId,
                    name = name,
                    argumentsJson = questionArgs,
                ),
            ).takeIf { name == AskUserQuestionToolCatalog.TOOL_NAME } ?: argsPreview
        }

    private fun modelConfig(): AgentModelClient.ModelConfig = AgentModelClient.ModelConfig(
        baseUrl = "https://example.invalid/v1",
        apiKey = "test-key",
        model = "test-model",
        contextWindow = 128_000,
        systemPrompt = "",
        terminalTools = false,
        browserTools = false,
    )

    private fun assistant(
        content: String = "",
        toolCalls: List<AgentModelClient.ToolCall> = emptyList(),
    ): AgentMessage.Assistant = AgentMessage.assistant(
        content = content,
        toolCalls = toolCalls,
        stopReason = if (toolCalls.isEmpty()) AssistantStopReason.END_TURN else AssistantStopReason.TOOL_USE,
        rawStopReason = if (toolCalls.isEmpty()) "stop" else "tool_calls",
    )

    private class ScriptedProvider(
        private val first: AgentMessage.Assistant,
        private val second: (ProviderRequest) -> AgentMessage.Assistant,
    ) : AgentProviderClient {
        override val id: String = "scripted-question"
        override val capabilities: ProviderCapabilities = ProviderCapabilities(
            endpoint = EndpointKind.CHAT_COMPLETIONS,
            toolResultImages = false,
        )
        val firstRequestTools = mutableListOf<String>()
        var requestCount: Int = 0
            private set

        override fun complete(
            request: ProviderRequest,
            runController: AgentRunController,
            onEvent: (ProviderEvent) -> Unit,
        ): ProviderResponse {
            requestCount += 1
            if (requestCount == 1) {
                firstRequestTools += request.tools.map { it.name }
                return ProviderResponse(first)
            }
            return ProviderResponse(second(request))
        }
    }

    /** 避免测试直接依赖 MCP server 包可见性细节的窄探针。 */
    private object McpServerToolPolicyProbe {
        fun tierOf(name: String) = io.github.qilaiwing.eta.agent.mcp.server.McpServerToolPolicy.tierOf(name)
    }
}
