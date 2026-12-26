package io.github.qilaiwing.eta.ui.screens.mcp

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.mcp.server.EtaMcpServerHost
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.ui.components.ListEmptyState
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.screens.scheduled.ScheduledTaskUiFormatting

/** 调用记录只在内存中保留，页面只展示最近 24 小时。 */
internal const val MCP_CALLS_WINDOW_MS = 24L * 60 * 60 * 1000

@Composable
internal fun McpServerCallsScreen(onBack: () -> Unit) {
    val calls by EtaMcpServerHost.recentCalls.collectAsStateWithLifecycle()
    val now = System.currentTimeMillis()
    val visible = calls.filter { it.atEpochMs >= now - MCP_CALLS_WINDOW_MS }
    val okLabel = stringResource(R.string.mcp_host_call_ok)

    ScaffoldPage(
        title = stringResource(R.string.mcp_host_calls),
        onBack = onBack,
    ) {
        item(key = "calls") {
            EtaSettingsGroup(modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                if (visible.isEmpty()) {
                    ListEmptyState(title = stringResource(R.string.mcp_host_calls_empty))
                } else {
                    visible.forEach { call ->
                        Item(
                            modifier = Modifier.fillMaxWidth(),
                            title = { EtaItemTitle(text = call.toolName) },
                            summary = {
                                Text(
                                    text = stringResource(
                                        R.string.mcp_host_call_summary,
                                        ScheduledTaskUiFormatting.formatTimestamp(call.atEpochMs, now),
                                        call.clientName,
                                        if (call.ok) okLabel else call.code ?: "ERROR",
                                        call.durationMs,
                                    ),
                                    kind = CouiTextKind.ItemSummary,
                                )
                            },
                            dark = CouiTheme.isDark,
                        )
                    }
                }
            }
        }
    }
}
