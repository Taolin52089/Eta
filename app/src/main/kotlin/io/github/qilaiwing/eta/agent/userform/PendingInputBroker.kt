package io.github.qilaiwing.eta.agent.userform

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 进程内待回答用户表单的协调器（单例，可测试替换/重置）。
 *
 * 非阻塞、无自动超时语义（对齐 OpenChamber：一直等待用户回答）：
 * - requestId = "$runId:$toolCallId"，同 requestId 已终态直接返回缓存结果，不按内容去重；
 * - 每个 run 同时最多 1 个待填写表单；
 * - 不持有等待线程/Future，工具调用登记后立即返回 awaiting_user；run 正常结束；
 * - 表单没有自动超时：待填写状态一直保留，直到用户 submit/skip/cancel；
 * - submit/skip/cancel 通过 CAS 保证仅第一次生效，重复/迟到提交失败；
 * - 活动请求最终清理，终态状态保留在有界缓存中供 UI 折叠展示与幂等重放；
 * - [adopt] 用于进程重建/切换会话后从消息 payload 恢复待填写状态。
 */
internal class PendingInputBroker {
    private data class PendingEntry(
        val requestId: String,
        val runId: String,
        val toolCallId: String,
        val spec: UserFormSpec,
        val settled: AtomicBoolean = AtomicBoolean(false),
    )

    sealed interface OpenOutcome {
        data class Pending(val requestId: String) : OpenOutcome
        data class Cached(val state: UserFormLiveState) : OpenOutcome
        data class Rejected(val code: String, val message: String) : OpenOutcome
    }

    sealed interface SubmitOutcome {
        data class Accepted(val state: UserFormLiveState) : SubmitOutcome
        data class Rejected(val code: String, val message: String) : SubmitOutcome
    }

    private val lock = Any()
    private val pending = LinkedHashMap<String, PendingEntry>()
    private val completed = LinkedHashMap<String, UserFormLiveState>()
    private val completedOrder = ArrayDeque<String>()

    private val mutableStates = MutableStateFlow<Map<String, UserFormLiveState>>(emptyMap())
    val states: StateFlow<Map<String, UserFormLiveState>> = mutableStates.asStateFlow()

    fun open(
        requestId: String,
        runId: String,
        toolCallId: String,
        spec: UserFormSpec,
    ): OpenOutcome = registerPending(
        requestId = requestId,
        runId = runId,
        toolCallId = toolCallId,
        spec = spec,
    )

    /** 从持久化消息载荷恢复待填写表单（进程重启/切换会话后）；终态载荷直接返回缓存。 */
    fun adopt(payload: UserFormActivityPayload): OpenOutcome {
        if (payload.state != UserFormState.PENDING) {
            return OpenOutcome.Cached(UserFormLiveState.fromPayload(payload))
        }
        val spec = payload.spec ?: return OpenOutcome.Rejected(
            code = "INVALID_ARGUMENT",
            message = "表单定义缺失",
        )
        return registerPending(
            requestId = payload.requestId,
            runId = payload.runId,
            toolCallId = payload.toolCallId,
            spec = spec,
        )
    }

    private fun registerPending(
        requestId: String,
        runId: String,
        toolCallId: String,
        spec: UserFormSpec,
    ): OpenOutcome {
        val entry = PendingEntry(
            requestId = requestId,
            runId = runId,
            toolCallId = toolCallId,
            spec = spec,
        )
        synchronized(lock) {
            completed[requestId]?.let { return OpenOutcome.Cached(it) }
            if (pending.containsKey(requestId)) return OpenOutcome.Pending(requestId)
            if (runId.isNotBlank() && pending.values.any { it.runId == runId }) {
                return OpenOutcome.Rejected(
                    code = "USER_INPUT_BUSY",
                    message = "同一任务已有等待回答的问题，请先完成或取消当前问题",
                )
            }
            pending[requestId] = entry
            publishStateLocked(
                UserFormLiveState(
                    requestId = requestId,
                    runId = runId,
                    toolCallId = toolCallId,
                    state = UserFormState.PENDING,
                    spec = spec,
                    answers = emptyList(),
                ),
            )
        }
        return OpenOutcome.Pending(requestId)
    }

    fun submit(requestId: String, answers: List<UserFormAnswer>): SubmitOutcome {
        val entry = synchronized(lock) {
            pending[requestId] ?: return SubmitOutcome.Rejected(
                code = if (completed.containsKey(requestId)) "ALREADY_SETTLED" else "NOT_PENDING",
                message = "该提问已结束或不存在",
            )
        }
        val normalized = try {
            UserFormCodec.validateAnswers(entry.spec, answers)
        } catch (failure: UserFormValidationException) {
            return SubmitOutcome.Rejected(
                code = "INVALID_ANSWERS",
                message = failure.message ?: "答案不合法",
            )
        }
        val settled = settle(requestId, expected = entry) { active ->
            UserFormLiveState(
                requestId = active.requestId,
                runId = active.runId,
                toolCallId = active.toolCallId,
                state = UserFormState.ANSWERED,
                spec = active.spec,
                answers = normalized,
            )
        } ?: return SubmitOutcome.Rejected(
            code = "NOT_PENDING",
            message = "该提问已结束或不存在",
        )
        return SubmitOutcome.Accepted(settled)
    }

    fun skip(requestId: String): SubmitOutcome {
        val entry = synchronized(lock) {
            pending[requestId] ?: return SubmitOutcome.Rejected(
                code = if (completed.containsKey(requestId)) "ALREADY_SETTLED" else "NOT_PENDING",
                message = "该提问已结束或不存在",
            )
        }
        if (!entry.spec.allowSkip) {
            return SubmitOutcome.Rejected(code = "SKIP_NOT_ALLOWED", message = "该提问不允许跳过")
        }
        val settled = settle(requestId, expected = entry) { active ->
            terminalState(active, UserFormState.SKIPPED, message = "用户跳过了这次提问")
        } ?: return SubmitOutcome.Rejected(code = "NOT_PENDING", message = "该提问已结束或不存在")
        return SubmitOutcome.Accepted(settled)
    }

    fun cancel(requestId: String, message: String? = null): Boolean {
        val entry = synchronized(lock) { pending[requestId] } ?: return false
        return settle(requestId, expected = entry) { active ->
            terminalState(active, UserFormState.CANCELLED, message = message ?: "用户取消了这次提问")
        } != null
    }

    fun cancelByRun(runId: String, message: String? = null): Int {
        val targets = synchronized(lock) {
            pending.values.filter { it.runId == runId }.map { it.requestId }
        }
        return targets.count { requestId -> cancel(requestId, message) }
    }

    fun isPending(requestId: String): Boolean = synchronized(lock) { pending.containsKey(requestId) }

    fun pendingCount(): Int = synchronized(lock) { pending.size }

    fun stateOf(requestId: String): UserFormLiveState? =
        mutableStates.value[requestId] ?: synchronized(lock) {
            pending[requestId]?.let { entry ->
                UserFormLiveState(
                    requestId = entry.requestId,
                    runId = entry.runId,
                    toolCallId = entry.toolCallId,
                    state = UserFormState.PENDING,
                    spec = entry.spec,
                )
            } ?: completed[requestId]
        }

    private fun terminalState(
        entry: PendingEntry,
        state: UserFormState,
        message: String? = null,
    ): UserFormLiveState = UserFormLiveState(
        requestId = entry.requestId,
        runId = entry.runId,
        toolCallId = entry.toolCallId,
        state = state,
        spec = entry.spec,
        answers = emptyList(),
        message = message,
    )

    /**
     * CAS 单次落定：只有仍为同一活动条目且 settled 0->1 的调用能移除 pending 并写缓存。
     */
    private fun settle(
        requestId: String,
        expected: PendingEntry,
        build: (PendingEntry) -> UserFormLiveState,
    ): UserFormLiveState? {
        val result: UserFormLiveState
        synchronized(lock) {
            val current = pending[requestId] ?: return null
            if (current !== expected) return null
            if (!current.settled.compareAndSet(false, true)) return null
            pending.remove(requestId)
            result = build(current)
            rememberCompletedLocked(result)
            publishStateLocked(result)
        }
        return result
    }

    private fun rememberCompletedLocked(state: UserFormLiveState) {
        completed[state.requestId] = state
        completedOrder.remove(state.requestId)
        completedOrder.addLast(state.requestId)
        while (completedOrder.size > MAX_COMPLETED_STATES) {
            val oldest = completedOrder.removeFirst()
            if (!pending.containsKey(oldest)) completed.remove(oldest)
        }
    }

    private fun publishStateLocked(state: UserFormLiveState) {
        val updated = LinkedHashMap(mutableStates.value)
        updated[state.requestId] = state
        if (updated.size > MAX_PUBLISHED_STATES) {
            val protectedIds = pending.keys + state.requestId
            val iterator = updated.keys.iterator()
            while (iterator.hasNext() && updated.size > MAX_PUBLISHED_STATES) {
                val key = iterator.next()
                if (key !in protectedIds) iterator.remove()
            }
        }
        mutableStates.value = updated
    }

    companion object {
        private const val MAX_COMPLETED_STATES = 128
        private const val MAX_PUBLISHED_STATES = 256

        @Volatile
        private var current: PendingInputBroker = PendingInputBroker()

        fun get(): PendingInputBroker = current

        /** 测试替换当前进程单例；返回被替换的旧实例，便于 finally 恢复。 */
        fun resetForTest(broker: PendingInputBroker = PendingInputBroker()): PendingInputBroker {
            val previous = current
            current = broker
            return previous
        }
    }
}
