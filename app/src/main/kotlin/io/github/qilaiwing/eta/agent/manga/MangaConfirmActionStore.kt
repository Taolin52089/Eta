package io.github.qilaiwing.eta.agent.manga

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 确认卡片的破坏性操作执行状态（仓库级内存态）：
 * - 不持久化到 SavedState，进程重启后自然恢复为初始待确认态，绝不会永久锁死在 Executing；
 * - 依托仓库级 [CoroutineScope]，即使 LazyColumn item 滚出视口被销毁，确认请求仍会安全完成并更新状态流。
 */
internal sealed interface ConfirmExecutionState {
    data object Executing : ConfirmExecutionState

    data class Succeeded(
        val message: String,
    ) : ConfirmExecutionState

    data object Cancelled : ConfirmExecutionState

    data class Failed(
        val message: String,
        val authRequired: Boolean = false,
    ) : ConfirmExecutionState
}

internal class MangaConfirmActionStore(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val maxEntries: Int = MAX_RETAINED_ENTRIES,
) {
    private val lock = Any()
    private val _states = MutableStateFlow<Map<String, ConfirmExecutionState>>(emptyMap())
    val states: StateFlow<Map<String, ConfirmExecutionState>> = _states.asStateFlow()

    fun stateFor(messageId: String): ConfirmExecutionState? = _states.value[messageId]

    fun markCancelled(messageId: String) {
        if (messageId.isBlank()) return
        synchronized(lock) {
            val cur = _states.value[messageId]
            if (cur is ConfirmExecutionState.Executing || cur is ConfirmExecutionState.Succeeded) {
                return
            }
            updateStateLocked(messageId, ConfirmExecutionState.Cancelled)
        }
    }

    /**
     * 在仓库级协程作用域中执行破坏性确认动作。
     * 若该 [messageId] 正在执行或已成功完成，直接忽略重复提交并返回 `null`。
     */
    fun submit(
        messageId: String,
        action: suspend () -> String,
    ): Job? {
        if (messageId.isBlank()) return null
        synchronized(lock) {
            val cur = _states.value[messageId]
            if (cur is ConfirmExecutionState.Executing || cur is ConfirmExecutionState.Succeeded) {
                return null
            }
            updateStateLocked(messageId, ConfirmExecutionState.Executing)
        }

        return scope.launch {
            val nextState = try {
                val msg = action()
                ConfirmExecutionState.Succeeded(msg)
            } catch (ce: CancellationException) {
                ConfirmExecutionState.Failed(
                    message = "操作已中断，请重试",
                    authRequired = false,
                )
            } catch (e: MangaException) {
                ConfirmExecutionState.Failed(
                    message = e.message,
                    authRequired = e.code == MangaErrorCode.AUTH_REQUIRED,
                )
            } catch (t: Throwable) {
                ConfirmExecutionState.Failed(
                    message = t.message ?: "操作失败，请稍后重试",
                    authRequired = false,
                )
            }
            synchronized(lock) {
                updateStateLocked(messageId, nextState)
            }
        }
    }

    fun fail(
        messageId: String,
        message: String,
        authRequired: Boolean = false,
    ) {
        if (messageId.isBlank()) return
        synchronized(lock) {
            val cur = _states.value[messageId]
            if (cur is ConfirmExecutionState.Executing || cur is ConfirmExecutionState.Succeeded) {
                return
            }
            updateStateLocked(
                messageId,
                ConfirmExecutionState.Failed(
                    message = message.ifBlank { "确认操作已失效，请重新发起操作" },
                    authRequired = authRequired,
                ),
            )
        }
    }

    fun clear() {
        synchronized(lock) {
            _states.value = emptyMap()
        }
    }

    private fun updateStateLocked(messageId: String, state: ConfirmExecutionState) {
        val next = LinkedHashMap(_states.value)
        next[messageId] = state
        if (next.size > maxEntries) {
            val iter = next.entries.iterator()
            while (next.size > maxEntries && iter.hasNext()) {
                val entry = iter.next()
                if (entry.key != messageId && entry.value !is ConfirmExecutionState.Executing) {
                    iter.remove()
                }
            }
        }
        _states.value = next
    }

    companion object {
        private const val MAX_RETAINED_ENTRIES = 128
    }
}
