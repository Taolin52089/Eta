package io.github.qilaiwing.eta.agent.runtime.archive

import android.content.Context
import io.github.qilaiwing.eta.agent.model.AgentConversationCodec
import io.github.qilaiwing.eta.agent.model.AgentMessage
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.qilaiwing.eta.agent.subagent.SubagentSessionStore
import io.github.qilaiwing.eta.data.db.EtaDatabase
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppInspectPersistenceRedactionTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        EtaDatabase.closeForTests()
        context.deleteDatabase("eta.db")
    }

    private fun rawTranscript() = listOf(
        AgentModelClient.ConversationMessage(role = "user", content = "inspect page"),
        AgentModelClient.ConversationMessage(
            role = "assistant",
            toolCallsJson = """[{"id":"call-inspect","type":"function","function":{"name":"app_inspect","arguments":"{\"action\":\"view_tree\",\"package_name\":\"com.example.secret\"}"}}]""",
        ),
        AgentModelClient.ConversationMessage(
            role = "tool",
            toolCallId = "call-inspect",
            content = """{"ok":true,"nodes":[{"text":"PRIVATE_PAGE_TEXT"}]}""",
        ),
        AgentModelClient.ConversationMessage(role = "assistant", content = "done"),
    )

    private fun rawAgentMessages() = listOf(
        AgentMessage.system("system"),
        AgentMessage.userText("inspect page"),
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
        AgentMessage.assistant(content = "done"),
    )

    private fun assertRedacted(payload: String) {
        assertFalse(payload.contains("PRIVATE_PAGE_TEXT"))
        assertFalse(payload.contains("com.example.secret"))
        assertTrue(payload.contains(AgentConversationCodec.APP_INSPECT_RESULT_OMITTED))
        assertTrue(payload.contains("redacted"))
    }

    @Test
    fun codecTranscriptAndCheckpointRedactAppInspectButKeepOrdinaryTools() {
        val transcript = AgentConversationCodec.transcript(rawAgentMessages(), 0)
        val encoded = AgentConversationCodec.encodeTranscriptForStorage(transcript)
        assertRedacted(encoded)
        val assistantCall = transcript.first { it.role == "assistant" && it.toolCallsJson.isNotBlank() }
        val redactedArgs = JSONObject(
            AgentConversationCodec.parseToolCallsJson(assistantCall.toolCallsJson).single().argumentsJson,
        )
        assertTrue(redactedArgs.getBoolean("redacted"))
        assertEquals(1, redactedArgs.length())
        val toolResult = transcript.single { it.role == "tool" }
        assertEquals(AgentConversationCodec.APP_INSPECT_RESULT_OMITTED, toolResult.content)

        val direct = AgentConversationCodec.encodeConversationCheckpoint(rawTranscript())
        assertRedacted(direct)

        // 普通工具的参数/结果不受影响。
        val ordinary = listOf(
            AgentModelClient.ConversationMessage(
                role = "assistant",
                toolCallsJson = """[{"id":"call-read","type":"function","function":{"name":"read_file","arguments":"{\"path\":\"/sdcard/a.txt\"}"}}]""",
            ),
            AgentModelClient.ConversationMessage(
                role = "tool",
                toolCallId = "call-read",
                content = "PUBLIC_FILE_CONTENT",
            ),
        )
        val ordinaryEncoded = AgentConversationCodec.encodeTranscriptForStorage(ordinary)
        assertTrue(ordinaryEncoded.contains("PUBLIC_FILE_CONTENT"))
        assertTrue(ordinaryEncoded.contains("/sdcard/a.txt"))
        assertFalse(ordinaryEncoded.contains(AgentConversationCodec.APP_INSPECT_RESULT_OMITTED))
    }

    @Test
    fun checkpointResultAndArchiveNeverPersistRawAppInspectTranscript() {
        val raw = rawTranscript()

        val checkpointRequest = AgentRuntimeWire.RunRequest(
            runId = "run-redact",
            prompt = "inspect",
            config = AgentModelClient.ModelConfig(
                baseUrl = "https://example.invalid/v1",
                apiKey = "test",
                model = "test",
                systemPrompt = "",
            ),
            images = emptyList(),
            handoff = AgentRuntimeWire.EntryHandoff(
                id = "run-redact",
                source = AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                payload = "conversation-redact",
            ),
        )
        assertTrue(AgentRunCheckpointStore.start(context, checkpointRequest))
        AgentRunCheckpointStore.saveTranscript(context, "run-redact", raw)
        val checkpoint = AgentRunCheckpointStore.list(context).single { it.runId == "run-redact" }
        assertRedacted(checkpoint.transcript.toString())

        val completedRun = AgentRuntimeWire.CompletedRun(
            handoff = AgentRuntimeWire.EntryHandoff(
                id = "run-redact",
                source = AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE,
                payload = "{}",
            ),
            result = AgentRuntimeWire.RunResult(
                runId = "run-redact",
                ok = true,
                content = "done",
                transcript = raw,
            ),
            createdAt = System.currentTimeMillis(),
        )
        assertTrue(AgentRuntimeResultStore.add(context, completedRun))
        val storedResult = AgentRuntimeResultStore.list(context).single { it.result.runId == "run-redact" }
        assertRedacted(storedResult.result.transcript.toString())

        val archive = AgentRunArchiveStore.ArchivedRun(
            handoff = AgentRuntimeWire.EntryHandoff(
                id = "run-redact-archive",
                source = "external_test",
                payload = AgentExternalArchivePayload(
                    userText = "inspect",
                    conversationKey = "session",
                    title = "archive",
                ).toJson(),
            ),
            events = emptyList(),
            result = AgentRuntimeWire.RunResult(
                runId = "run-redact-archive",
                ok = true,
                content = "done",
                transcript = raw,
            ),
            createdAt = System.currentTimeMillis(),
        )
        AgentRunArchiveStore.add(context, archive)
        val storedArchive = AgentRunArchiveStore.list(context).single { it.result.runId == "run-redact-archive" }
        assertRedacted(storedArchive.result.transcript.toString())
    }

    @Test
    fun wireHistoryAndSubagentTranscriptNeverPersistRawAppInspectData() {
        val request = AgentRuntimeWire.RunRequest(
            runId = "wire-redact",
            prompt = "inspect",
            config = AgentModelClient.ModelConfig(
                baseUrl = "https://example.invalid/v1",
                apiKey = "test",
                model = "test",
                systemPrompt = "",
            ),
            images = emptyList(),
            history = rawTranscript(),
            handoff = AgentRuntimeWire.EntryHandoff(
                id = "wire-redact",
                source = AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                payload = "conversation-redact",
            ),
        )
        val bundle = AgentRuntimeWire.toLegacyBundle(request)
        val restored = AgentRuntimeWire.runRequestFromBundle(bundle)
        val restoredText = restored.history.toString()
        assertRedacted(restoredText)

        val scope = "inspect-scope-${System.nanoTime()}"
        val record = SubagentSessionStore.SessionRecord(
            subagentId = "sub-1",
            sessionScopeKey = scope,
            conversationId = "conversation-sub",
            readonly = false,
            forked = false,
            history = emptyList(),
        )
        SubagentSessionStore.settle(
            context = context,
            record = record,
            parentToolCallId = "parent-call",
            description = "sub",
            prompt = "inspect",
            modelId = "m",
            modelDisplayName = "M",
            status = "completed",
            stopReason = "completed",
            updatedHistory = rawTranscript(),
            fullSteps = emptyList(),
            outputText = "done",
            errorText = null,
            usage = null,
            totalToolSteps = 0,
            hasSensitiveReads = true,
        )
        val stored = kotlinx.coroutines.runBlocking {
            EtaDatabase.get(context).subagentSessionDao().findSession(scope, "sub-1")
        }
        assertTrue(stored != null)
        val transcriptJson = stored!!.transcriptJson
        assertFalse(transcriptJson.contains("PRIVATE_PAGE_TEXT"))
        assertFalse(transcriptJson.contains("com.example.secret"))
        assertTrue(transcriptJson.contains(AgentConversationCodec.APP_INSPECT_RESULT_OMITTED))
    }

    @Test
    fun redactionIsIdempotentAndKeepsJsonValid() {
        val redacted = AgentConversationCodec.encodeTranscriptForStorage(rawTranscript())
        val decoded = AgentConversationCodec.decodeTranscript(redacted)
        val again = AgentConversationCodec.encodeTranscriptForStorage(decoded)
        assertRedacted(again)
        val callArgs = JSONObject(
            AgentConversationCodec.parseToolCallsJson(
                decoded.first { it.role == "assistant" && it.toolCallsJson.isNotBlank() }.toolCallsJson,
            ).single().argumentsJson,
        )
        assertTrue(callArgs.getBoolean("redacted"))
        assertEquals(1, callArgs.length())
    }
}
