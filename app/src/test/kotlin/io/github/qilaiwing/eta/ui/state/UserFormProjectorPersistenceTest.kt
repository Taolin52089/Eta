package io.github.qilaiwing.eta.ui.state

import android.content.Context
import android.os.Looper
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.runtime.AgentExecutionService
import io.github.qilaiwing.eta.agent.runtime.PendingUserFormNotice
import io.github.qilaiwing.eta.agent.userform.UserFormActivityPayload
import io.github.qilaiwing.eta.agent.userform.UserFormAnswer
import io.github.qilaiwing.eta.agent.userform.UserFormCodec
import io.github.qilaiwing.eta.agent.userform.UserFormState
import io.github.qilaiwing.eta.data.db.EtaDatabase
import io.github.qilaiwing.eta.ui.model.AgentChatHomeUiState
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi
import io.github.qilaiwing.eta.ui.model.UserMessageUi
import io.github.qilaiwing.eta.ui.model.withoutHiddenUserMessages
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rUS")
class UserFormProjectorPersistenceTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        AgentExecutionService.updatePendingUserForms(context, emptyList())
        shadowOf(Looper.getMainLooper()).idle()
        EtaDatabase.closeForTests()
        context.deleteDatabase("eta.db")
    }

    @After
    fun tearDown() {
        AgentExecutionService.updatePendingUserForms(context, emptyList())
        shadowOf(Looper.getMainLooper()).idle()
        EtaDatabase.closeForTests()
    }

    @Test
    fun savedAnsweredAndPendingFormsRoundTrip() = runBlocking {
        val spec = UserFormCodec.parseSpec(
            """
            {
              "title": "选择",
              "questions": [{
                "id": "q1",
                "question": "选哪个？",
                "allow_note": true,
                "options": [{"id": "a", "label": "甲"}, {"id": "b", "label": "乙"}]
              }]
            }
            """.trimIndent(),
        )
        val answeredCommand = UserFormActivityPayload.terminal(
            requestId = "run-1:call-1",
            state = UserFormState.ANSWERED,
            spec = spec,
            answers = listOf(UserFormAnswer("q1", listOf("b"), otherText = "其他", note = "备注")),
            runId = "run-1",
            toolCallId = "call-1",
        ).encodeBounded()
        val pendingCommand = UserFormActivityPayload.pending(
            requestId = "run-2:call-2",
            runId = "run-2",
            toolCallId = "call-2",
            spec = spec,
        ).encodeBounded()
        val conversation = AgentChatHomeUiState(
            messages = listOf(
                ToolActivityMessageUi(
                    id = "tool-answered",
                    toolName = "ask_user_question",
                    status = ToolActivityStatusUi.Success,
                    argumentsSummary = "等待选择 · 1 个问题",
                    command = answeredCommand,
                    resultSummary = "已选择 · 1 项",
                ),
                ToolActivityMessageUi(
                    id = "tool-pending",
                    toolName = "ask_user_question",
                    status = ToolActivityStatusUi.Success,
                    argumentsSummary = "等待选择 · 1 个问题",
                    command = pendingCommand,
                    resultSummary = "等待填写",
                ),
                ToolActivityMessageUi(
                    id = "tool-interrupted-running",
                    toolName = "ask_user_question",
                    status = ToolActivityStatusUi.Running,
                    argumentsSummary = "等待选择 · 1 个问题",
                    command = pendingCommand.replace("run-2:call-2", "run-interrupted:call-interrupted"),
                ),
            ),
            input = "",
            isStreaming = false,
            thinkingEnabled = false,
        )
        AgentConversationStore.save(
            context = context,
            selectedConversationId = "conv-form",
            conversationsById = mapOf("conv-form" to conversation),
            titles = mapOf("conv-form" to "表单"),
            updatedAt = mapOf("conv-form" to 1L),
        )

        val restored = AgentConversationStore.load(context).conversationsById.getValue("conv-form")
        assertEquals(3, restored.messages.size)
        val answered = restored.messages[0] as ToolActivityMessageUi
        assertEquals(ToolActivityStatusUi.Success, answered.status)
        assertEquals(answeredCommand, answered.command)
        val answeredPayload = UserFormActivityPayload.decode(answered.command)
        assertNotNull(answeredPayload)
        assertEquals(UserFormState.ANSWERED, answeredPayload!!.state)
        assertEquals(listOf("b"), answeredPayload.answers.single().selected)
        assertEquals("其他", answeredPayload.answers.single().otherText)
        assertEquals("备注", answeredPayload.answers.single().note)
        assertEquals("选择", answeredPayload.spec?.title)

        // 非阻塞 awaiting_user 消息以 Success + pending 载荷持久化，重启后仍可作为待填写表单恢复。
        val pending = restored.messages[1] as ToolActivityMessageUi
        assertEquals(ToolActivityStatusUi.Success, pending.status)
        assertEquals(pendingCommand, pending.command)
        val pendingPayload = UserFormActivityPayload.decode(pending.command)
        assertEquals(UserFormState.PENDING, pendingPayload?.state)
        assertEquals(UserFormState.PENDING_WIRE_VALUE, pendingPayload?.state?.wireValue)
        assertEquals("选择", pendingPayload?.spec?.title)
        assertFalse(restored.isStreaming)

        // 停在 Running 的未完成消息重启后投影为 Unknown，保留载荷供 UI 显示不可用摘要。
        val interrupted = restored.messages[2] as ToolActivityMessageUi
        assertEquals(ToolActivityStatusUi.Unknown, interrupted.status)
        val interruptedPayload = UserFormActivityPayload.decode(interrupted.command)
        assertEquals(UserFormState.PENDING, interruptedPayload?.state)
    }

    @Test
    fun snapshotRecoversPendingFormNoticeForUnloadedConversationWithoutLoadingIt() = runBlocking {
        val spec = UserFormCodec.parseSpec(
            """
            {
              "title": "后台问题",
              "questions": [{
                "id": "q1",
                "question": "继续吗？",
                "options": [{"id": "a", "label": "继续"}, {"id": "b", "label": "停止"}]
              }]
            }
            """.trimIndent(),
        )
        val pendingCommand = UserFormActivityPayload.pending(
            requestId = "run-bg:call-bg",
            runId = "run-bg",
            toolCallId = "call-bg",
            spec = spec,
        ).encodeBounded()
        val normal = AgentChatHomeUiState(
            messages = listOf(UserMessageUi(id = "user-a", content = "普通会话")),
            input = "",
            isStreaming = false,
            thinkingEnabled = false,
        )
        val withForm = AgentChatHomeUiState(
            messages = listOf(
                ToolActivityMessageUi(
                    id = "tool-bg",
                    toolName = "ask_user_question",
                    status = ToolActivityStatusUi.Success,
                    argumentsSummary = "等待选择 · 1 个问题",
                    command = pendingCommand,
                    resultSummary = "等待填写",
                ),
            ),
            input = "",
            isStreaming = false,
            thinkingEnabled = false,
        )
        AgentConversationStore.save(
            context = context,
            selectedConversationId = "conv-a",
            conversationsById = linkedMapOf("conv-a" to normal, "conv-b" to withForm),
            titles = mapOf("conv-a" to "当前会话", "conv-b" to "后台会话"),
            updatedAt = mapOf("conv-a" to 2L, "conv-b" to 1L),
        )

        val snapshot = AgentConversationStore.load(context)
        assertEquals("conv-a", snapshot.selectedConversationId)
        assertTrue(snapshot.conversationsById.getValue("conv-a").isConversationLoaded)
        assertFalse(snapshot.conversationsById.getValue("conv-b").isConversationLoaded)
        assertEquals(
            listOf(PendingUserFormNotice("conv-b", "run-bg:call-bg", "后台问题", 1)),
            snapshot.pendingUserForms,
        )
    }

    @Test
    fun hiddenFormAnswerUserMessageRoundTripsWithoutRenderingWhileNormalUserStaysVisible() = runBlocking {
        val normalUser = UserMessageUi(id = "user-normal", content = "普通用户的提问")
        val structuredAnswer = """{"type":"user_form_response","request_id":"run-1:call-1","answers":[{"question_id":"q1","selected":["b"],"selected_options":[{"id":"b","letter":"B","label":"乙"}],"other_text":null,"note":"备注"}]}"""
        val hiddenAnswer = UserMessageUi(
            id = "user-form-answer",
            content = structuredAnswer,
            hiddenFromUi = true,
        )
        val conversation = AgentChatHomeUiState(
            messages = listOf(normalUser, hiddenAnswer),
            history = listOf(AgentModelClient.ConversationMessage(role = "user", content = structuredAnswer)),
            input = "",
            isStreaming = false,
            thinkingEnabled = false,
        )
        AgentConversationStore.save(
            context = context,
            selectedConversationId = "conv-hidden",
            conversationsById = mapOf("conv-hidden" to conversation),
            titles = mapOf("conv-hidden" to "隐藏回复"),
            updatedAt = mapOf("conv-hidden" to 1L),
        )

        val restored = AgentConversationStore.load(context).conversationsById.getValue("conv-hidden")
        assertEquals(2, restored.messages.size)
        val restoredNormal = restored.messages[0] as UserMessageUi
        val restoredHidden = restored.messages[1] as UserMessageUi
        assertEquals(false, restoredNormal.hiddenFromUi)
        assertEquals("普通用户的提问", restoredNormal.content)
        assertEquals(true, restoredHidden.hiddenFromUi)
        assertEquals(structuredAnswer, restoredHidden.content)
        val restoredJson = JSONObject(restoredHidden.content)
        assertEquals("user_form_response", restoredJson.getString("type"))
        assertEquals("run-1:call-1", restoredJson.getString("request_id"))
        val restoredAnswer = restoredJson.getJSONArray("answers").getJSONObject(0)
        assertEquals("b", restoredAnswer.getJSONArray("selected").getString(0))
        assertEquals("B", restoredAnswer.getJSONArray("selected_options").getJSONObject(0).getString("letter"))
        assertEquals("备注", restoredAnswer.getString("note"))
        assertFalse(restoredHidden.content.contains("我已填写"))
        // 模型上下文 checkpoint 同样保留结构化 JSON 事件。
        assertTrue(
            restored.history.any { it.role == "user" && it.content == structuredAnswer },
        )
        // UI 可见列表过滤隐藏的合成回复；普通用户消息保留。
        val visibleMessages = restored.messages.withoutHiddenUserMessages()
        assertEquals(listOf(normalUser), visibleMessages)
    }
}
