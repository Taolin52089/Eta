package io.github.qilaiwing.eta.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.runtime.AgentRuntimeService
import io.github.qilaiwing.eta.agent.virtualdisplay.VirtualDisplayController

/**
 * 流体云通知点击的透明中转页：不渲染任何界面，只请求 Runtime 展开现有悬浮窗画廊舞台
 * （深色流体云样式），随后立即 finish；虚拟屏已结束或悬浮窗不可用时优雅回退到会话/主界面。
 */
class VirtualDisplayStageEntryActivity : Activity() {
    private var settled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val conversationId = intent?.getStringExtra(MainActivity.EXTRA_CONVERSATION_ID)
            ?.takeIf(String::isNotBlank)
        if (!VirtualDisplayController.snapshots.value.active) {
            applyDecision(
                VirtualDisplayStageEntryPolicy.resolve(
                    snapshotActive = false,
                    conversationId = conversationId,
                    stageOpened = false,
                ),
            )
            return
        }
        AgentRuntimeService.requestOpenVirtualDisplayStage { opened ->
            if (isFinishing || isDestroyed || settled) return@requestOpenVirtualDisplayStage
            applyDecision(
                VirtualDisplayStageEntryPolicy.resolve(
                    snapshotActive = true,
                    conversationId = conversationId,
                    stageOpened = opened,
                ),
            )
        }
    }

    private fun applyDecision(decision: VirtualDisplayStageEntryDecision) {
        if (settled) return
        settled = true
        when (decision) {
            is VirtualDisplayStageEntryDecision.OpenStage -> {
                // Runtime 已展开悬浮窗舞台，中转页直接退出。
                finish()
            }
            is VirtualDisplayStageEntryDecision.OpenConversation -> {
                if (decision.showPermissionHint) {
                    Toast.makeText(
                        applicationContext,
                        R.string.virtual_display_stage_permission_required,
                        Toast.LENGTH_LONG,
                    ).show()
                }
                openConversation(decision.conversationId)
                finish()
            }
            is VirtualDisplayStageEntryDecision.OpenHome -> {
                if (decision.showPermissionHint) {
                    Toast.makeText(
                        applicationContext,
                        R.string.virtual_display_stage_permission_required,
                        Toast.LENGTH_LONG,
                    ).show()
                }
                openConversation(null)
                finish()
            }
            VirtualDisplayStageEntryDecision.Ended -> {
                Toast.makeText(
                    applicationContext,
                    R.string.virtual_display_stage_ended,
                    Toast.LENGTH_SHORT,
                ).show()
                finish()
            }
        }
    }

    private fun openConversation(conversationId: String?) {
        val id = conversationId?.takeIf(String::isNotBlank)
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (id != null) {
                action = MainActivity.ACTION_OPEN_CONVERSATION_ID
                putExtra(MainActivity.EXTRA_CONVERSATION_ID, id)
            } else {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
        }
        try {
            startActivity(intent)
        } catch (_: RuntimeException) {
            // 后台启动限制或目标 Activity 不可用时静默结束，避免中转页崩溃。
        }
    }

    @Suppress("DEPRECATION")
    override fun finish() {
        super.finish()
        overridePendingTransition(0, 0)
    }

    companion object {
        const val ACTION_OPEN_VIRTUAL_DISPLAY_STAGE =
            "io.github.qilaiwing.eta.action.OPEN_VIRTUAL_DISPLAY_STAGE"

        internal fun intent(context: Context, conversationId: String? = null): Intent =
            Intent(context, VirtualDisplayStageEntryActivity::class.java)
                .setAction(ACTION_OPEN_VIRTUAL_DISPLAY_STAGE)
                .apply {
                    conversationId?.takeIf(String::isNotBlank)?.let {
                        putExtra(MainActivity.EXTRA_CONVERSATION_ID, it)
                    }
                }
    }
}
