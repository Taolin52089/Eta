package io.github.qilaiwing.eta.agent.userform

import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AskUserQuestionToolExecutorTest {
    private val arguments = """
        {
          "title": "选一下",
          "questions": [{
            "id": "q1",
            "header": "口味",
            "question": "想喝什么？",
            "allow_note": true,
            "options": [{"id": "tea", "label": "茶"}, {"id": "coffee", "label": "咖啡"}]
          }]
        }
    """.trimIndent()

    @Test
    fun invalidArgumentsReturnInvalidArgumentWithoutRegisteringPending() {
        val broker = PendingInputBroker()
        val executor = AskUserQuestionToolExecutor(
            runId = "run1",
            broker = broker,
            isAvailable = { true },
            isEnabled = { true },
        )
        val result = executor.execute(
            AgentModelClient.ToolCall("call1", AskUserQuestionToolCatalog.TOOL_NAME, """{"questions":[]}"""),
        )
        val payload = JSONObject(result.content)
        assertFalse(payload.getBoolean("ok"))
        assertEquals("INVALID_ARGUMENT", payload.getString("code"))
        assertTrue(payload.getString("message").contains("不能为空"))
        assertEquals(0, broker.pendingCount())
        assertNull(result.command)
    }

    @Test
    fun returnsAwaitingUserImmediatelyWithoutBlockingAndRegistersPending() {
        val broker = PendingInputBroker()
        val executor = AskUserQuestionToolExecutor(
            runId = "run1",
            broker = broker,
            isAvailable = { true },
            isEnabled = { true },
        )
        val startedAt = System.nanoTime()
        val result = executor.execute(
            AgentModelClient.ToolCall("call1", AskUserQuestionToolCatalog.TOOL_NAME, arguments),
        )
        val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
        assertTrue("ask_user_question must return immediately (elapsed=${elapsedMs}ms)", elapsedMs < 1_000)

        val content = JSONObject(result.content)
        assertTrue(content.getBoolean("ok"))
        assertEquals(AskUserQuestionResultCodec.STATUS_AWAITING_USER, content.getString("status"))
        assertEquals("run1:call1", content.getString("request_id"))
        assertEquals(0, content.getJSONArray("answers").length())
        assertTrue(content.getString("message").contains("下一条用户消息"))

        val command = UserFormActivityPayload.decode(result.command)
        assertNotNull(command)
        assertEquals("run1:call1", command!!.requestId)
        assertEquals(UserFormState.PENDING, command.state)
        assertEquals("选一下", command.spec?.title)
        assertEquals(listOf("q1"), command.spec?.questions?.map { it.id })
        // 表单没有自动超时；待填写状态一直保留到用户提交/跳过/取消。
        assertEquals(UserFormState.PENDING_WIRE_VALUE, command.state.wireValue)
        assertTrue(command.encodeBounded().length <= UserFormLimits.MAX_PAYLOAD_CHARS)

        assertTrue(broker.isPending("run1:call1"))
        assertEquals(1, broker.pendingCount())
        assertEquals(UserFormState.PENDING, broker.stateOf("run1:call1")?.state)

        // 重复同 requestId 调用仍立即返回 awaiting_user，不重复占用名额。
        val replayPending = executor.execute(
            AgentModelClient.ToolCall("call1", AskUserQuestionToolCatalog.TOOL_NAME, arguments),
        )
        assertEquals(AskUserQuestionResultCodec.STATUS_AWAITING_USER, JSONObject(replayPending.content).getString("status"))
        assertEquals(1, broker.pendingCount())

        // 用户提交由本地生命周期/Broker 完成；工具结果不会阻塞等待或改写。
        val accepted = broker.submit(
            "run1:call1",
            listOf(UserFormAnswer("q1", listOf("tea"), otherText = "", note = "少糖")),
        )
        assertTrue(accepted is PendingInputBroker.SubmitOutcome.Accepted)
        assertFalse(broker.isPending("run1:call1"))
        assertEquals(0, broker.pendingCount())
        assertEquals(UserFormState.ANSWERED, broker.stateOf("run1:call1")?.state)

        // 终态后同 requestId 重放返回缓存终态，保持幂等。
        val cached = executor.execute(
            AgentModelClient.ToolCall("call1", AskUserQuestionToolCatalog.TOOL_NAME, arguments),
        )
        val cachedContent = JSONObject(cached.content)
        assertTrue(cachedContent.getBoolean("ok"))
        assertEquals("answered", cachedContent.getString("status"))
        val answer = cachedContent.getJSONArray("answers").getJSONObject(0)
        assertEquals("q1", answer.getString("question_id"))
        assertEquals("tea", answer.getJSONArray("selected").getString(0))
        assertEquals("少糖", answer.getString("note"))
        val cachedCommand = UserFormActivityPayload.decode(cached.command)
        assertEquals(UserFormState.ANSWERED, cachedCommand?.state)
        assertEquals(listOf("tea"), cachedCommand?.answers?.single()?.selected)
    }

    @Test
    fun skipAndUserCancelResolvePendingWithoutBlockingAnyToolThread() {
        val broker = PendingInputBroker()
        val executor = AskUserQuestionToolExecutor(
            runId = "run1",
            broker = broker,
            isAvailable = { true },
            isEnabled = { true },
        )
        val skipAwaiting = executor.execute(
            AgentModelClient.ToolCall("skip1", AskUserQuestionToolCatalog.TOOL_NAME, arguments),
        )
        assertEquals(
            AskUserQuestionResultCodec.STATUS_AWAITING_USER,
            JSONObject(skipAwaiting.content).getString("status"),
        )
        val skipped = broker.skip("run1:skip1")
        assertTrue(skipped is PendingInputBroker.SubmitOutcome.Accepted)
        assertEquals(UserFormState.SKIPPED, (skipped as PendingInputBroker.SubmitOutcome.Accepted).state.state)
        assertFalse(broker.isPending("run1:skip1"))

        val cancelAwaiting = executor.execute(
            AgentModelClient.ToolCall("cancel1", AskUserQuestionToolCatalog.TOOL_NAME, arguments),
        )
        assertEquals(
            AskUserQuestionResultCodec.STATUS_AWAITING_USER,
            JSONObject(cancelAwaiting.content).getString("status"),
        )
        assertTrue(broker.cancel("run1:cancel1"))
        assertEquals(UserFormState.CANCELLED, broker.stateOf("run1:cancel1")?.state)
        assertFalse(broker.isPending("run1:cancel1"))
    }

    @Test
    fun awaitingReturnDoesNotScheduleAutomaticExpiry() {
        val broker = PendingInputBroker()
        val executor = AskUserQuestionToolExecutor(
            runId = "run-no-timeout",
            broker = broker,
            isAvailable = { true },
            isEnabled = { true },
        )
        val result = executor.execute(
            AgentModelClient.ToolCall("call-wait", AskUserQuestionToolCatalog.TOOL_NAME, arguments),
        )
        val content = JSONObject(result.content)
        assertTrue(content.getBoolean("ok"))
        assertEquals(AskUserQuestionResultCodec.STATUS_AWAITING_USER, content.getString("status"))
        assertEquals("run-no-timeout:call-wait", content.getString("request_id"))
        val command = UserFormActivityPayload.decode(result.command)
        assertEquals(UserFormState.PENDING, command?.state)

        // 时间流逝不会自动过期，用户仍可随时提交。
        Thread.sleep(80)
        assertTrue(broker.isPending("run-no-timeout:call-wait"))
        assertEquals(UserFormState.PENDING, broker.stateOf("run-no-timeout:call-wait")?.state)
        val late = broker.submit("run-no-timeout:call-wait", listOf(UserFormAnswer("q1", listOf("tea"))))
        assertTrue(late is PendingInputBroker.SubmitOutcome.Accepted)
        assertEquals(0, broker.pendingCount())
    }

    @Test
    fun unavailableAndDisabledReturnStructuredStatusWithoutRegisteringPending() {
        val broker = PendingInputBroker()
        val unavailable = AskUserQuestionToolExecutor(
            runId = "run1",
            broker = broker,
            isAvailable = { false },
            isEnabled = { true },
        ).execute(AgentModelClient.ToolCall("u1", AskUserQuestionToolCatalog.TOOL_NAME, arguments))
        val unavailableJson = JSONObject(unavailable.content)
        assertFalse(unavailableJson.getBoolean("ok"))
        assertEquals("unavailable", unavailableJson.getString("status"))
        assertEquals("USER_INPUT_UNAVAILABLE", unavailableJson.getString("code"))
        val unavailablePayload = UserFormActivityPayload.decode(unavailable.command)
        assertEquals(UserFormState.UNAVAILABLE, unavailablePayload?.state)
        assertEquals("选一下", unavailablePayload?.spec?.title)
        assertEquals(0, broker.pendingCount())

        val disabled = AskUserQuestionToolExecutor(
            runId = "run1",
            broker = broker,
            isAvailable = { true },
            isEnabled = { false },
        ).execute(AgentModelClient.ToolCall("d1", AskUserQuestionToolCatalog.TOOL_NAME, arguments))
        val disabledJson = JSONObject(disabled.content)
        assertFalse(disabledJson.getBoolean("ok"))
        assertEquals("unavailable", disabledJson.getString("status"))
        assertEquals("TOOL_DISABLED", disabledJson.getString("code"))
        assertEquals(0, broker.pendingCount())
    }

    @Test
    fun secondPendingInSameRunIsRejectedAsBusyWithoutBlocking() {
        val broker = PendingInputBroker()
        val executor = AskUserQuestionToolExecutor(
            runId = "run-busy",
            broker = broker,
            isAvailable = { true },
            isEnabled = { true },
        )
        val first = executor.execute(
            AgentModelClient.ToolCall("call1", AskUserQuestionToolCatalog.TOOL_NAME, arguments),
        )
        assertEquals(
            AskUserQuestionResultCodec.STATUS_AWAITING_USER,
            JSONObject(first.content).getString("status"),
        )
        val busy = executor.execute(
            AgentModelClient.ToolCall("call2", AskUserQuestionToolCatalog.TOOL_NAME, arguments),
        )
        val busyJson = JSONObject(busy.content)
        assertFalse(busyJson.getBoolean("ok"))
        assertEquals("unavailable", busyJson.getString("status"))
        assertEquals("USER_INPUT_BUSY", busyJson.getString("code"))
        assertEquals(UserFormState.UNAVAILABLE, UserFormActivityPayload.decode(busy.command)?.state)
        assertTrue(broker.isPending("run-busy:call1"))
        assertTrue(broker.cancel("run-busy:call1"))
        assertEquals(0, broker.pendingCount())
    }

    @Test
    fun differentCallIdAfterTerminalIsNotDedupedByContent() {
        val broker = PendingInputBroker()
        val executor = AskUserQuestionToolExecutor(
            runId = "run1",
            broker = broker,
            isAvailable = { true },
            isEnabled = { true },
        )
        executor.execute(AgentModelClient.ToolCall("call1", AskUserQuestionToolCatalog.TOOL_NAME, arguments))
        assertTrue(
            broker.submit("run1:call1", listOf(UserFormAnswer("q1", listOf("tea")))) is
                PendingInputBroker.SubmitOutcome.Accepted,
        )
        val second = executor.execute(
            AgentModelClient.ToolCall("call2", AskUserQuestionToolCatalog.TOOL_NAME, arguments),
        )
        val secondJson = JSONObject(second.content)
        assertEquals(AskUserQuestionResultCodec.STATUS_AWAITING_USER, secondJson.getString("status"))
        assertEquals("run1:call2", secondJson.getString("request_id"))
        assertTrue(broker.isPending("run1:call2"))
        assertTrue(broker.cancel("run1:call2"))
    }
}
