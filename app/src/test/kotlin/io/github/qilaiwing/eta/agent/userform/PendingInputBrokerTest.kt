package io.github.qilaiwing.eta.agent.userform

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingInputBrokerTest {
    private val spec = UserFormCodec.parseSpec(
        """
        {
          "questions": [{
            "id": "q1",
            "question": "选一个",
            "options": [{"id": "a", "label": "A"}, {"id": "b", "label": "B"}]
          }]
        }
        """.trimIndent(),
    )

    @Test
    fun submitResolvesPendingAndLateOrDuplicateSubmitsFail() {
        val broker = PendingInputBroker()
        val opened = broker.open("run1:call1", "run1", "call1", spec)
        assertEquals(PendingInputBroker.OpenOutcome.Pending("run1:call1"), opened)
        assertTrue(broker.isPending("run1:call1"))
        assertEquals(1, broker.pendingCount())

        val answer = listOf(UserFormAnswer("q1", listOf("a")))
        val accepted = broker.submit("run1:call1", answer)
        assertTrue(accepted is PendingInputBroker.SubmitOutcome.Accepted)
        val state = (accepted as PendingInputBroker.SubmitOutcome.Accepted).state
        assertEquals(UserFormState.ANSWERED, state.state)
        assertEquals(answer, state.answers)
        assertFalse(broker.isPending("run1:call1"))
        assertEquals(0, broker.pendingCount())
        assertEquals(state, broker.stateOf("run1:call1"))

        val duplicate = broker.submit("run1:call1", answer)
        assertTrue(duplicate is PendingInputBroker.SubmitOutcome.Rejected)
        assertEquals("ALREADY_SETTLED", (duplicate as PendingInputBroker.SubmitOutcome.Rejected).code)
        assertEquals(UserFormState.ANSWERED, broker.stateOf("run1:call1")?.state)
        assertEquals(state, broker.states.value["run1:call1"])
    }

    @Test
    fun cachedTerminalResultIsIdempotentButDifferentRequestIdsWithSameContentAreNotDeduped() {
        val broker = PendingInputBroker()
        broker.open("run1:call1", "run1", "call1", spec)
        broker.submit("run1:call1", listOf(UserFormAnswer("q1", listOf("a"))))

        val cached = broker.open("run1:call1", "run1", "call1", spec)
        assertTrue(cached is PendingInputBroker.OpenOutcome.Cached)
        assertEquals(UserFormState.ANSWERED, (cached as PendingInputBroker.OpenOutcome.Cached).state.state)
        assertEquals(0, broker.pendingCount())

        val second = broker.open("run2:call1", "run2", "call1", spec)
        assertEquals(PendingInputBroker.OpenOutcome.Pending("run2:call1"), second)
        assertTrue(broker.isPending("run2:call1"))
        val rejectedLate = broker.submit("run1:call1", listOf(UserFormAnswer("q1", listOf("b"))))
        assertTrue(rejectedLate is PendingInputBroker.SubmitOutcome.Rejected)
        assertEquals(1, broker.pendingCount())
    }

    @Test
    fun concurrentSubmitsOnlyFirstOneWins() {
        val broker = PendingInputBroker()
        broker.open("run:call", "run", "call", spec)
        val workers = 8
        val ready = CountDownLatch(workers)
        val go = CountDownLatch(1)
        val accepted = AtomicInteger(0)
        val rejected = AtomicInteger(0)
        val failures = AtomicReference<Throwable?>()
        val threads = (0 until workers).map { index ->
            thread {
                try {
                    ready.countDown()
                    go.await(2, TimeUnit.SECONDS)
                    val outcome = broker.submit(
                        "run:call",
                        listOf(UserFormAnswer("q1", listOf(if (index % 2 == 0) "a" else "b"))),
                    )
                    when (outcome) {
                        is PendingInputBroker.SubmitOutcome.Accepted -> accepted.incrementAndGet()
                        is PendingInputBroker.SubmitOutcome.Rejected -> rejected.incrementAndGet()
                    }
                } catch (failure: Throwable) {
                    failures.set(failure)
                }
            }
        }
        assertTrue(ready.await(2, TimeUnit.SECONDS))
        go.countDown()
        threads.forEach { it.join(2_000) }
        assertNull(failures.get())
        assertEquals(1, accepted.get())
        assertEquals(workers - 1, rejected.get())
        assertEquals(1, broker.states.value["run:call"]?.answers?.single()?.selected?.size)
        assertFalse(broker.isPending("run:call"))
    }

    @Test
    fun skipRespectsAllowSkipAndCancelWorksForUserDismissal() {
        val noSkip = UserFormCodec.parseSpec(
            """{"allow_skip":false,"questions":[{"id":"q","question":"必答","options":[{"id":"a","label":"A"}]}]}""",
        )
        val broker = PendingInputBroker()
        broker.open("run:skip", "run", "skip", noSkip)
        val rejected = broker.skip("run:skip")
        assertTrue(rejected is PendingInputBroker.SubmitOutcome.Rejected)
        assertEquals("SKIP_NOT_ALLOWED", (rejected as PendingInputBroker.SubmitOutcome.Rejected).code)
        assertTrue(broker.isPending("run:skip"))

        broker.open("run:skip2", "run2", "skip2", spec)
        val skipped = broker.skip("run:skip2")
        assertTrue(skipped is PendingInputBroker.SubmitOutcome.Accepted)
        assertEquals(UserFormState.SKIPPED, (skipped as PendingInputBroker.SubmitOutcome.Accepted).state.state)

        broker.open("run:cancel", "run3", "cancel", spec)
        assertTrue(broker.cancel("run:cancel", "用户取消"))
        assertEquals(UserFormState.CANCELLED, broker.stateOf("run:cancel")?.state)
        assertFalse(broker.cancel("run:cancel"))
        assertFalse(broker.isPending("run:cancel"))
    }

    @Test
    fun cancelByRunCancelsOnlyThatRunAndIgnoresAlreadySettled() {
        val broker = PendingInputBroker()
        broker.open("runA:call1", "runA", "call1", spec)
        broker.open("runB:call1", "runB", "call1", spec)
        assertEquals(1, broker.cancelByRun("runA", "任务已停止"))
        assertFalse(broker.isPending("runA:call1"))
        assertEquals(UserFormState.CANCELLED, broker.stateOf("runA:call1")?.state)
        assertTrue(broker.isPending("runB:call1"))
        assertEquals(0, broker.cancelByRun("runA"))
        assertTrue(broker.cancel("runB:call1"))
        assertEquals(0, broker.pendingCount())
    }

    @Test
    fun pendingNeverExpiresAutomaticallyAndStaysSubmittableUntilResolved() {
        val broker = PendingInputBroker()
        broker.open("run:wait", "run", "wait", spec)
        // 没有定时器/自动过期：时间流逝后仍保持可填写。
        Thread.sleep(80)
        assertEquals(UserFormState.PENDING, broker.stateOf("run:wait")?.state)
        assertTrue(broker.isPending("run:wait"))
        assertEquals(1, broker.pendingCount())
        val accepted = broker.submit("run:wait", listOf(UserFormAnswer("q1", listOf("a"))))
        assertTrue(accepted is PendingInputBroker.SubmitOutcome.Accepted)
        assertEquals(UserFormState.ANSWERED, broker.stateOf("run:wait")?.state)
    }

    @Test
    fun adoptRestoresPendingFromPayloadAndReturnsCachedTerminalForTerminalPayload() {
        val broker = PendingInputBroker()
        val pending = UserFormActivityPayload.pending(
            requestId = "run:adopt",
            runId = "run",
            toolCallId = "adopt",
            spec = spec,
        )
        assertEquals(PendingInputBroker.OpenOutcome.Pending("run:adopt"), broker.adopt(pending))
        assertTrue(broker.isPending("run:adopt"))
        val accepted = broker.submit("run:adopt", listOf(UserFormAnswer("q1", listOf("b"))))
        assertTrue(accepted is PendingInputBroker.SubmitOutcome.Accepted)
        val cached = broker.adopt(pending)
        assertTrue(cached is PendingInputBroker.OpenOutcome.Cached)
        assertEquals(UserFormState.ANSWERED, (cached as PendingInputBroker.OpenOutcome.Cached).state.state)

        val answeredPayload = UserFormActivityPayload.terminal(
            requestId = "run:adopt",
            state = UserFormState.ANSWERED,
            spec = spec,
            answers = listOf(UserFormAnswer("q1", listOf("b"))),
        )
        val adoptedTerminal = broker.adopt(answeredPayload)
        assertTrue(adoptedTerminal is PendingInputBroker.OpenOutcome.Cached)
        assertEquals(
            UserFormState.ANSWERED,
            (adoptedTerminal as PendingInputBroker.OpenOutcome.Cached).state.state,
        )
        assertFalse(broker.isPending("run:adopt"))
    }

    @Test
    fun atMostOnePendingPerRunButDifferentRunsMayWaitConcurrently() {
        val broker = PendingInputBroker()
        assertEquals(
            PendingInputBroker.OpenOutcome.Pending("run1:call1"),
            broker.open("run1:call1", "run1", "call1", spec),
        )
        // 同 requestId 重复打开复用现有 pending，不额外占用名额。
        assertEquals(
            PendingInputBroker.OpenOutcome.Pending("run1:call1"),
            broker.open("run1:call1", "run1", "call1", spec),
        )
        val busy = broker.open("run1:call2", "run1", "call2", spec)
        assertTrue(busy is PendingInputBroker.OpenOutcome.Rejected)
        assertEquals("USER_INPUT_BUSY", (busy as PendingInputBroker.OpenOutcome.Rejected).code)
        assertEquals(PendingInputBroker.OpenOutcome.Pending("run2:call1"), broker.open("run2:call1", "run2", "call1", spec))
        assertEquals(2, broker.pendingCount())

        assertTrue(broker.submit("run1:call1", listOf(UserFormAnswer("q1", listOf("a")))) is PendingInputBroker.SubmitOutcome.Accepted)
        assertEquals(
            PendingInputBroker.OpenOutcome.Pending("run1:call2"),
            broker.open("run1:call2", "run1", "call2", spec),
        )
    }

    @Test
    fun invalidAnswersAreRejectedWithoutDroppingPending() {
        val broker = PendingInputBroker()
        broker.open("run:invalid", "run", "invalid", spec)
        val rejected = broker.submit("run:invalid", listOf(UserFormAnswer("q1", listOf("missing"))))
        assertTrue(rejected is PendingInputBroker.SubmitOutcome.Rejected)
        assertEquals("INVALID_ANSWERS", (rejected as PendingInputBroker.SubmitOutcome.Rejected).code)
        assertTrue(broker.isPending("run:invalid"))
        val missing = broker.submit("run:invalid", emptyList())
        assertTrue(missing is PendingInputBroker.SubmitOutcome.Rejected)
        assertEquals("INVALID_ANSWERS", (missing as PendingInputBroker.SubmitOutcome.Rejected).code)
        assertTrue(broker.isPending("run:invalid"))
    }

    @Test
    fun resetForTestSwapsSingleton() {
        val original = PendingInputBroker.get()
        val replacement = PendingInputBroker()
        try {
            assertEquals(original, PendingInputBroker.resetForTest(replacement))
            assertEquals(replacement, PendingInputBroker.get())
        } finally {
            PendingInputBroker.resetForTest(original)
        }
        assertEquals(original, PendingInputBroker.get())
        assertNotNull(PendingInputBroker.get())
    }
}
