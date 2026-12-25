package io.github.qilaiwing.eta.ui.state

import android.content.Context
import android.os.Looper
import io.github.qilaiwing.eta.agent.runtime.AgentExecutionService
import io.github.qilaiwing.eta.agent.runtime.PendingUserFormNotice
import io.github.qilaiwing.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.qilaiwing.eta.agent.userform.UserFormActivityPayload
import io.github.qilaiwing.eta.agent.userform.UserFormAnswer
import io.github.qilaiwing.eta.agent.userform.UserFormCodec
import io.github.qilaiwing.eta.agent.userform.UserFormLiveState
import io.github.qilaiwing.eta.agent.userform.UserFormState
import io.github.qilaiwing.eta.config.Prefs
import io.github.qilaiwing.eta.data.datastore.SettingsDataStore
import io.github.qilaiwing.eta.data.db.EtaDatabase
import io.github.qilaiwing.eta.data.repository.CharacterRepository
import io.github.qilaiwing.eta.data.repository.ProviderRepository
import io.github.qilaiwing.eta.ui.model.AgentChatHomeUiState
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi
import io.github.qilaiwing.eta.ui.model.UserMessageUi
import io.github.qilaiwing.eta.ui.model.withoutHiddenUserMessages
import org.json.JSONObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN")
class UserFormResolutionStateTest {
    private lateinit var context: Context
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + Dispatchers.Main.immediate)

    private val spec = UserFormCodec.parseSpec(
        """
        {
          "title": "部署方案",
          "questions": [{
            "id": "plan",
            "question": "选哪个方案？",
            "allow_note": true,
            "options": [
              {"id": "a", "label": "快速上线", "description": "改动小但扩展性一般。"},
              {"id": "b", "label": "分阶段迁移", "description": "稍慢但风险更低。"}
            ],
            "recommended_option_id": "b",
            "recommendation_reason": "当前时间有限，分阶段更稳妥。"
          }]
        }
        """.trimIndent(),
    )

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        shadowOf(RuntimeEnvironment.getApplication()).declareActionUnbindable(AgentRuntimeWire.ACTION_BIND)
        AgentExecutionService.updatePendingUserForms(context, emptyList())
        shadowOf(Looper.getMainLooper()).idle()
        EtaDatabase.closeForTests()
        context.deleteDatabase("eta.db")
        Prefs.initLocal(context)
        Prefs.localAgentPreferences()?.edit()?.clear()?.commit()
        SettingsDataStore.init(context)
        ProviderRepository.init(context)
        CharacterRepository.initialize(context)
    }

    @After
    fun tearDown() {
        AgentExecutionService.updatePendingUserForms(context, emptyList())
        shadowOf(Looper.getMainLooper()).idle()
        Prefs.localAgentPreferences()?.edit()?.clear()?.commit()
        scope.cancel()
        EtaDatabase.closeForTests()
    }

    @Test
    fun answeredQueuesStructuredAnswerMessageUpdatesToolCommandAndPreservesDraftWhenRunActive() {
        val payload = pendingPayload("run-busy:call")
        val state = createState(
            conversationId = "conv-busy",
            payload = payload,
            isStreaming = true,
            input = "正在输入的草稿",
        )
        val resolved = UserFormLiveState(
            requestId = payload.requestId,
            runId = "run-busy",
            toolCallId = "call",
            state = UserFormState.ANSWERED,
            spec = spec,
            answers = listOf(
                UserFormAnswer(
                    questionId = "plan",
                    selected = listOf("b"),
                    otherText = "先灰度",
                    note = "今晚发布",
                ),
            ),
        )
        state.resolveUserForm(resolved)

        val toolMessage = state.homeState.messages.filterIsInstance<ToolActivityMessageUi>().single()
        assertEquals(ToolActivityStatusUi.Success, toolMessage.status)
        val terminalPayload = UserFormActivityPayload.decode(toolMessage.command)
        assertEquals(UserFormState.ANSWERED, terminalPayload?.state)
        assertEquals(listOf("b"), terminalPayload?.answers?.single()?.selected)
        assertEquals("先灰度", terminalPayload?.answers?.single()?.otherText)
        assertEquals("今晚发布", terminalPayload?.answers?.single()?.note)
        assertEquals("b", terminalPayload?.spec?.questions?.single()?.recommendedOptionId)
        assertEquals("部署方案", terminalPayload?.spec?.title)

        val queued = state.homeState.queuedMessages.single()
        assertTrue("queued form answer must stay hidden from the visible queue", queued.hiddenFromUi)
        val queuedJson = JSONObject(queued.content)
        assertEquals("user_form_response", queuedJson.getString("type"))
        assertEquals(payload.requestId, queuedJson.getString("request_id"))
        val queuedAnswer = queuedJson.getJSONArray("answers").getJSONObject(0)
        assertEquals("plan", queuedAnswer.getString("question_id"))
        assertEquals("b", queuedAnswer.getJSONArray("selected").getString(0))
        val queuedOption = queuedAnswer.getJSONArray("selected_options").getJSONObject(0)
        assertEquals("b", queuedOption.getString("id"))
        assertEquals("B", queuedOption.getString("letter"))
        assertEquals("分阶段迁移", queuedOption.getString("label"))
        assertEquals("先灰度", queuedAnswer.getString("other_text"))
        assertEquals("今晚发布", queuedAnswer.getString("note"))
        assertFalse(queued.content.contains("我已填写"))
        assertFalse(queued.content.contains("部署方案"))
        assertFalse(queued.content.contains("选哪个方案"))
        assertFalse(queued.content.contains("推荐"))
        assertEquals("正在输入的草稿", state.homeState.input)
        assertFalse(queued.immediateInterrupt)
    }

    @Test
    fun answeredWhenIdleAppendsHiddenContextMessageAndStartsNewRun() {
        val payload = pendingPayload("run-idle:call")
        val state = createState(
            conversationId = "conv-idle",
            payload = payload,
            isStreaming = false,
            input = "保留的输入",
        )
        state.resolveUserForm(
            UserFormLiveState(
                requestId = payload.requestId,
                runId = "run-idle",
                toolCallId = "call",
                state = UserFormState.ANSWERED,
                spec = spec,
                answers = listOf(UserFormAnswer(questionId = "plan", selected = listOf("a"))),
            ),
        )
        val messages = state.homeState.messages
        val toolMessage = messages.filterIsInstance<ToolActivityMessageUi>().single()
        assertEquals(UserFormState.ANSWERED, UserFormActivityPayload.decode(toolMessage.command)?.state)
        val answerMessage = messages.filterIsInstance<UserMessageUi>().single()
        assertTrue("form answer user message must be hidden from chat UI", answerMessage.hiddenFromUi)
        val answerJson = JSONObject(answerMessage.content)
        assertEquals("user_form_response", answerJson.getString("type"))
        assertEquals(payload.requestId, answerJson.getString("request_id"))
        val answer = answerJson.getJSONArray("answers").getJSONObject(0)
        assertEquals("plan", answer.getString("question_id"))
        assertEquals("a", answer.getJSONArray("selected").getString(0))
        val selectedOption = answer.getJSONArray("selected_options").getJSONObject(0)
        assertEquals("a", selectedOption.getString("id"))
        assertEquals("A", selectedOption.getString("letter"))
        assertEquals("快速上线", selectedOption.getString("label"))
        assertTrue(answer.has("other_text"))
        assertTrue(answer.isNull("other_text"))
        assertTrue(answer.has("note"))
        assertTrue(answer.isNull("note"))
        assertFalse(answerMessage.content.contains("我已填写"))
        assertFalse(answerMessage.content.contains("部署方案"))
        assertFalse(answerMessage.content.contains("选哪个方案"))
        assertTrue(messages.withoutHiddenUserMessages().none { it is UserMessageUi })
        // 模型上下文/history 仍完整保留结构化 JSON 事件，供下一轮 run 使用。
        val historyMessage = state.homeState.history.single { it.role == "user" }
        assertEquals(answerMessage.content, historyMessage.content)
        assertEquals("run-idle:call", JSONObject(historyMessage.content).getString("request_id"))
        assertEquals("保留的输入", state.homeState.input)
        assertTrue(state.homeState.isStreaming)
    }

    @Test
    fun answeredMultiSelectEventKeepsSelectedIdsLettersLabelsOtherAndNote() {
        val multiSpec = UserFormCodec.parseSpec(
            """
            {
              "questions": [
                {
                  "id": "style",
                  "question": "选择风格",
                  "multi_select": true,
                  "allow_note": true,
                  "options": [
                    {"id": "a", "label": "极简"},
                    {"id": "b", "label": "复古"},
                    {"id": "c", "label": "科技"}
                  ]
                },
                {
                  "id": "budget",
                  "question": "预算范围？",
                  "required": false,
                  "options": [{"id": "low", "label": "低"}]
                }
              ]
            }
            """.trimIndent(),
        )
        val payload = UserFormActivityPayload.pending(
            requestId = "run-multi:call",
            runId = "run-multi",
            toolCallId = "call",
            spec = multiSpec,
        )
        val state = createState("conv-multi", payload, isStreaming = false, input = "")
        state.resolveUserForm(
            UserFormLiveState(
                requestId = payload.requestId,
                runId = "run-multi",
                toolCallId = "call",
                state = UserFormState.ANSWERED,
                spec = multiSpec,
                answers = listOf(
                    UserFormAnswer(
                        questionId = "style",
                        selected = listOf("b", "a"),
                        otherText = "自定义补充",
                        note = "备注",
                    ),
                ),
            ),
        )
        val hiddenAnswer = state.homeState.messages.filterIsInstance<UserMessageUi>().single()
        assertTrue(hiddenAnswer.hiddenFromUi)
        val json = JSONObject(hiddenAnswer.content)
        val answers = json.getJSONArray("answers")
        assertEquals(2, answers.length())
        val style = answers.getJSONObject(0)
        assertEquals("style", style.getString("question_id"))
        assertEquals(
            listOf("b", "a"),
            style.getJSONArray("selected").let { selected ->
                List(selected.length()) { selected.getString(it) }
            },
        )
        val selectedOptions = style.getJSONArray("selected_options")
        assertEquals(2, selectedOptions.length())
        assertEquals("b", selectedOptions.getJSONObject(0).getString("id"))
        assertEquals("B", selectedOptions.getJSONObject(0).getString("letter"))
        assertEquals("复古", selectedOptions.getJSONObject(0).getString("label"))
        assertEquals("a", selectedOptions.getJSONObject(1).getString("id"))
        assertEquals("A", selectedOptions.getJSONObject(1).getString("letter"))
        assertEquals("极简", selectedOptions.getJSONObject(1).getString("label"))
        assertEquals("自定义补充", style.getString("other_text"))
        assertEquals("备注", style.getString("note"))
        val unanswered = answers.getJSONObject(1)
        assertEquals("budget", unanswered.getString("question_id"))
        assertEquals(0, unanswered.getJSONArray("selected").length())
        assertTrue(unanswered.isNull("other_text"))
        assertTrue(unanswered.isNull("note"))
        assertFalse(hiddenAnswer.content.contains("选择风格"))
        assertFalse(hiddenAnswer.content.contains("预算范围"))
        assertFalse(hiddenAnswer.content.contains("我已填写"))
    }

    @Test
    fun hiddenFilterOnlyRemovesSyntheticFormAnswerMessages() {
        val hiddenAnswer = UserMessageUi(
            id = "user-hidden",
            content = """{"type":"user_form_response","request_id":"run-hidden:call","answers":[]}""",
            hiddenFromUi = true,
        )
        val normalUser = UserMessageUi(id = "user-normal", content = "普通用户消息")
        val visible = listOf(hiddenAnswer, normalUser).withoutHiddenUserMessages()
        assertEquals(listOf(normalUser), visible)
        assertEquals(1, visible.count { it is UserMessageUi && !it.hiddenFromUi })
    }

    @Test
    fun skippedAndCancelledUpdateTerminalSummaryWithoutSendingUserMessageOrStartingRun() {
        val skipPayload = pendingPayload("run-skip-state:call")
        val skipState = createState(
            conversationId = "conv-skip",
            payload = skipPayload,
            isStreaming = false,
            input = "",
        )
        skipState.resolveUserForm(
            UserFormLiveState(
                requestId = skipPayload.requestId,
                runId = "run-skip-state",
                toolCallId = "call",
                state = UserFormState.SKIPPED,
                spec = spec,
                message = "用户跳过了这次提问",
            ),
        )
        val skippedTool = skipState.homeState.messages.filterIsInstance<ToolActivityMessageUi>().single()
        assertEquals(ToolActivityStatusUi.Success, skippedTool.status)
        assertEquals(UserFormState.SKIPPED, UserFormActivityPayload.decode(skippedTool.command)?.state)
        assertTrue(skipState.homeState.messages.none { it is UserMessageUi })
        assertTrue(skipState.homeState.queuedMessages.isEmpty())
        assertFalse(skipState.homeState.isStreaming)

        val cancelPayload = pendingPayload("run-cancel-state:call")
        val cancelState = createState(
            conversationId = "conv-cancel",
            payload = cancelPayload,
            isStreaming = false,
            input = "",
        )
        cancelState.resolveUserForm(
            UserFormLiveState(
                requestId = cancelPayload.requestId,
                runId = "run-cancel-state",
                toolCallId = "call",
                state = UserFormState.CANCELLED,
                spec = spec,
                message = "用户取消了这次提问",
            ),
        )
        val cancelledTool = cancelState.homeState.messages.filterIsInstance<ToolActivityMessageUi>().single()
        assertEquals(ToolActivityStatusUi.Unknown, cancelledTool.status)
        val cancelledPayload = UserFormActivityPayload.decode(cancelledTool.command)
        assertEquals(UserFormState.CANCELLED, cancelledPayload?.state)
        assertEquals("用户取消了这次提问", cancelledPayload?.message)
        assertTrue(cancelState.homeState.messages.none { it is UserMessageUi })
        assertTrue(cancelState.homeState.queuedMessages.isEmpty())
        assertFalse(cancelState.homeState.isStreaming)
    }

    @Test
    fun pendingFormNotificationPrioritizesSelectedConversationAndClearsAsFormsResolve() {
        val payloadA = pendingPayload("run-a:call")
        val payloadB = pendingPayload("run-b:call")
        val state = createMultiConversationState(
            selectedConversationId = "conv-b",
            conversations = linkedMapOf(
                "conv-a" to conversationWithPayload("conv-a", payloadA),
                "conv-b" to conversationWithPayload("conv-b", payloadB),
            ),
            updatedAt = mapOf("conv-a" to 500L, "conv-b" to 1L),
        )
        shadowOf(Looper.getMainLooper()).idle()
        val expectedA = PendingUserFormNotice("conv-a", "run-a:call", "部署方案", 1)
        val expectedB = PendingUserFormNotice("conv-b", "run-b:call", "部署方案", 1)
        assertEquals(listOf(expectedB, expectedA), AgentExecutionService.pendingUserFormsForTest())

        state.resolveUserForm(
            UserFormLiveState(
                requestId = payloadB.requestId,
                runId = "run-b",
                toolCallId = "call",
                state = UserFormState.SKIPPED,
                spec = spec,
            ),
        )
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(expectedA), AgentExecutionService.pendingUserFormsForTest())

        // 应用回前台/权限恢复时强制重推，即使列表未变化也会重新拉起/刷新通知。
        AgentExecutionService.updatePendingUserForms(context, emptyList())
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(AgentExecutionService.pendingUserFormsForTest().isEmpty())
        state.refreshPendingUserFormNotification()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(expectedA), AgentExecutionService.pendingUserFormsForTest())

        state.resolveUserForm(
            UserFormLiveState(
                requestId = payloadA.requestId,
                runId = "run-a",
                toolCallId = "call",
                state = UserFormState.CANCELLED,
                spec = spec,
            ),
        )
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(AgentExecutionService.pendingUserFormsForTest().isEmpty())
    }

    @Test
    fun unloadedConversationPendingFormNoticeSurvivesInSnapshot() {
        val payload = pendingPayload("run-stored:call")
        val unloadedNotice = PendingUserFormNotice("conv-unloaded", payload.requestId, "部署方案", 1)
        val selectedState = AgentChatHomeUiState(
            messages = emptyList(),
            input = "",
            isStreaming = false,
            thinkingEnabled = false,
        )
        val snapshot = AgentConversationStore.Snapshot(
            selectedConversationId = "conv-selected",
            conversationsById = mapOf(
                "conv-selected" to selectedState,
                "conv-unloaded" to selectedState.copy(isConversationLoaded = false),
            ),
            titles = mapOf("conv-selected" to "当前", "conv-unloaded" to "待填表"),
            updatedAt = mapOf("conv-selected" to 1L, "conv-unloaded" to 2L),
            pendingUserForms = listOf(unloadedNotice),
        )
        AgentAppState(context = context, scope = scope, initialConversations = snapshot)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(listOf(unloadedNotice), AgentExecutionService.pendingUserFormsForTest())
    }

    @Test
    fun duplicateResolutionOfAlreadyTerminalPayloadIsNoOp() {
        val payload = pendingPayload("run-once:call")
        val state = createState("conv-once", payload, isStreaming = false, input = "")
        val resolved = UserFormLiveState(
            requestId = payload.requestId,
            runId = "run-once",
            toolCallId = "call",
            state = UserFormState.ANSWERED,
            spec = spec,
            answers = listOf(UserFormAnswer(questionId = "plan", selected = listOf("b"))),
        )
        state.resolveUserForm(resolved)
        val messagesAfterFirst = state.homeState.messages
        val queuedAfterFirst = state.homeState.queuedMessages
        state.resolveUserForm(resolved)
        assertEquals(messagesAfterFirst, state.homeState.messages)
        assertEquals(queuedAfterFirst, state.homeState.queuedMessages)
        assertNotNull(state.homeState.messages.filterIsInstance<UserMessageUi>().singleOrNull())
    }

    private fun pendingPayload(requestId: String): UserFormActivityPayload =
        UserFormActivityPayload.pending(
            requestId = requestId,
            runId = requestId.substringBefore(':'),
            toolCallId = requestId.substringAfter(':'),
            spec = spec,
        )

    private fun createState(
        conversationId: String,
        payload: UserFormActivityPayload,
        isStreaming: Boolean,
        input: String,
    ): AgentAppState {
        val snapshot = AgentConversationStore.Snapshot(
            selectedConversationId = conversationId,
            conversationsById = mapOf(
                conversationId to conversationWithPayload(conversationId, payload, isStreaming, input),
            ),
            titles = mapOf(conversationId to "候选表单"),
            updatedAt = mapOf(conversationId to 1L),
        )
        return AgentAppState(context = context, scope = scope, initialConversations = snapshot)
    }

    private fun conversationWithPayload(
        conversationId: String,
        payload: UserFormActivityPayload,
        isStreaming: Boolean = false,
        input: String = "",
    ): AgentChatHomeUiState = AgentChatHomeUiState(
        messages = listOf(
            ToolActivityMessageUi(
                id = "tool-${payload.requestId}-$conversationId",
                toolName = "ask_user_question",
                status = ToolActivityStatusUi.Success,
                argumentsSummary = "等待选择 · 1 个问题",
                command = payload.encodeBounded(),
                resultSummary = "等待填写",
            ),
        ),
        input = input,
        isStreaming = isStreaming,
        thinkingEnabled = false,
    )

    private fun createMultiConversationState(
        selectedConversationId: String,
        conversations: Map<String, AgentChatHomeUiState>,
        updatedAt: Map<String, Long>,
    ): AgentAppState {
        val snapshot = AgentConversationStore.Snapshot(
            selectedConversationId = selectedConversationId,
            conversationsById = conversations,
            titles = conversations.keys.associateWith { "候选表单" },
            updatedAt = updatedAt,
        )
        return AgentAppState(context = context, scope = scope, initialConversations = snapshot)
    }
}
