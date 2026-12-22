package io.github.qilaiwing.eta.agent.pixiv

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
 * Pixiv 确认卡片的破坏性操作（如取消收藏）执行状态（仓库级内存态）：
 * - 依托仓库级 [CoroutineScope]（`SupervisorJob + Dispatchers.IO`），绝不随 `LazyColumn` 滚屏取消或卡死 `Executing`；
 * - 防重入：正在执行或已成功完成时忽略重复提交。
 */
internal sealed interface PixivConfirmExecutionState {
    data object Executing : PixivConfirmExecutionState

    data class Succeeded(
        val message: String,
    ) : PixivConfirmExecutionState

    data object Cancelled : PixivConfirmExecutionState

    data class Failed(
        val message: String,
        val authRequired: Boolean = false,
    ) : PixivConfirmExecutionState
}

internal class PixivConfirmActionStore(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val maxEntries: Int = MAX_RETAINED_ENTRIES,
) {
    private val lock = Any()
    private val _states = MutableStateFlow<Map<String, PixivConfirmExecutionState>>(emptyMap())
    val states: StateFlow<Map<String, PixivConfirmExecutionState>> = _states.asStateFlow()

    fun stateFor(messageId: String): PixivConfirmExecutionState? = _states.value[messageId]

    fun markCancelled(messageId: String) {
        if (messageId.isBlank()) return
        synchronized(lock) {
            val cur = _states.value[messageId]
            if (cur is PixivConfirmExecutionState.Executing || cur is PixivConfirmExecutionState.Succeeded) {
                return
            }
            updateStateLocked(messageId, PixivConfirmExecutionState.Cancelled)
        }
    }

    fun submit(
        messageId: String,
        action: suspend () -> String,
    ): Job? {
        if (messageId.isBlank()) return null
        synchronized(lock) {
            val cur = _states.value[messageId]
            if (cur is PixivConfirmExecutionState.Executing || cur is PixivConfirmExecutionState.Succeeded) {
                return null
            }
            updateStateLocked(messageId, PixivConfirmExecutionState.Executing)
        }

        return scope.launch {
            val nextState = try {
                val msg = action()
                PixivConfirmExecutionState.Succeeded(msg)
            } catch (_: CancellationException) {
                PixivConfirmExecutionState.Failed(
                    message = "操作已中断，请重试",
                    authRequired = false,
                )
            } catch (e: PixivException) {
                PixivConfirmExecutionState.Failed(
                    message = e.message,
                    authRequired = e.code == PixivErrorCode.AUTH_REQUIRED,
                )
            } catch (t: Throwable) {
                PixivConfirmExecutionState.Failed(
                    message = t.message ?: "操作失败，请稍后重试",
                    authRequired = false,
                )
            }
            synchronized(lock) {
                updateStateLocked(messageId, nextState)
            }
        }
    }

    fun clear() {
        synchronized(lock) {
            _states.value = emptyMap()
        }
    }

    private fun updateStateLocked(messageId: String, state: PixivConfirmExecutionState) {
        val next = LinkedHashMap(_states.value)
        next[messageId] = state
        if (next.size > maxEntries) {
            val iter = next.entries.iterator()
            while (next.size > maxEntries && iter.hasNext()) {
                val entry = iter.next()
                if (entry.key != messageId && entry.value !is PixivConfirmExecutionState.Executing) {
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
