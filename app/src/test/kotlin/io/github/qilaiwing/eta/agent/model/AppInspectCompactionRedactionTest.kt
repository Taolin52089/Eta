package io.github.qilaiwing.eta.agent.model

import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.model.provider.AgentProviderClient
import io.github.qilaiwing.eta.agent.model.provider.EndpointKind
import io.github.qilaiwing.eta.agent.model.provider.ProviderCapabilities
import io.github.qilaiwing.eta.agent.model.provider.ProviderRequest
import io.github.qilaiwing.eta.agent.model.provider.ProviderResponse
import io.github.qilaiwing.eta.agent.runtime.AgentRunController
import io.github.qilaiwing.eta.data.model.ReasoningEffort
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInspectCompactionRedactionTest {
    private fun fakeProvider(captured: AtomicReference<ProviderRequest>) = object : AgentProviderClient {
        override val id: String = "fake"
        override val capabilities = ProviderCapabilities(EndpointKind.CHAT_COMPLETIONS)
        override fun complete(
            request: ProviderRequest,
            runController: AgentRunController,
            onEvent: (io.github.qilaiwing.eta.agent.model.provider.ProviderEvent) -> Unit,
        ): ProviderResponse {
            captured.set(request)
            return ProviderResponse(AgentMessage.assistant(content = "摘要：已透视页面并完成。"))
        }
    }

    private fun config() = AgentModelClient.ModelConfig(
        baseUrl = "https://example.invalid/v1",
        apiKey = "test",
        model = "test",
        systemPrompt = "",
        reasoningEffort = ReasoningEffort.OFF,
        appInspectTools = true,
        appInspectAdvanced = true,
    )

    private fun messages() = listOf(
        AgentMessage.system("system"),
        AgentMessage.userText("看看当前页面"),
        AgentMessage.assistant(
            toolCalls = listOf(
                AgentModelClient.ToolCall(
                    id = "call-read",
                    name = "read_file",
                    argumentsJson = """{"path":"/sdcard/public.txt"}""",
                ),
            ),
        ),
        AgentMessage.ToolResult(
            toolCallId = "call-read",
            toolName = "read_file",
            content = "PUBLIC_FILE_CONTENT",
        ),
        AgentMessage.assistant(
            toolCalls = listOf(
                AgentModelClient.ToolCall(
                    id = "call-inspect",
                    name = "app_inspect",
                    argumentsJson = """{"action":"view_tree","package_name":"com.example.secret"}""",
                ),
            ),
        ),
        AgentMessage.ToolResult(
            toolCallId = "call-inspect",
            toolName = "app_inspect",
            content = """{"ok":true,"nodes":[{"text":"PRIVATE_PAGE_TEXT"}]}""",
        ),
        AgentMessage.assistant(content = "已完成"),
    )

    @Test
    fun compactionPromptAndSummaryNeverContainRawAppInspectPageText() {
        for (cacheReuse in listOf(true, false)) {
            val captured = AtomicReference<ProviderRequest>()
            val outcome = AgentContextCompactor(
                config = config(),
                provider = fakeProvider(captured),
                controller = AgentRunController(),
                enableCacheReuse = cacheReuse,
            ).compactWithOutcome(
                messages = messages(),
                systemCount = 1,
                retainRecentTail = false,
            )

            val request = requireNotNull(captured.get()) { "summary request not captured for cacheReuse=$cacheReuse" }
            val requestText = request.messages.toString()
            assertFalse("cacheReuse=$cacheReuse", requestText.contains("PRIVATE_PAGE_TEXT"))
            assertFalse("cacheReuse=$cacheReuse", requestText.contains("com.example.secret"))
            assertTrue("cacheReuse=$cacheReuse", requestText.contains(AgentConversationCodec.APP_INSPECT_RESULT_OMITTED))
            // 普通工具内容不受脱敏影响。
            assertTrue("cacheReuse=$cacheReuse", requestText.contains("PUBLIC_FILE_CONTENT"))
            assertFalse(outcome.summaryText.contains("PRIVATE_PAGE_TEXT"))
            assertTrue(outcome.messages.any { it is AgentMessage.Assistant && it.textContent.contains("摘要") })
        }
    }

    @Test
    fun redactSensitiveAgentMessagesOnlyTouchesAppInspect() {
        val redacted = AgentConversationCodec.redactSensitiveAgentMessages(messages())
        val appInspectCall = redacted.filterIsInstance<AgentMessage.Assistant>()
            .flatMap { it.toolCalls }
            .single { it.name == "app_inspect" }
        assertTrue(appInspectCall.argumentsJson.contains("redacted"))
        assertFalse(appInspectCall.argumentsJson.contains("com.example.secret"))
        val readCall = redacted.filterIsInstance<AgentMessage.Assistant>()
            .flatMap { it.toolCalls }
            .single { it.name == "read_file" }
        assertTrue(readCall.argumentsJson.contains("/sdcard/public.txt"))
        val results = redacted.filterIsInstance<AgentMessage.ToolResult>()
        assertTrue(results.single { it.toolCallId == "call-inspect" }.content == AgentConversationCodec.APP_INSPECT_RESULT_OMITTED)
        assertTrue(results.single { it.toolCallId == "call-read" }.content == "PUBLIC_FILE_CONTENT")
    }
}
