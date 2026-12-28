package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.scroll.couiVerticalScroll
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.tasklist.TaskListSnapshot
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaTheme

/**
 * 「工作过程」时间线里已归档的任务清单。
 *
 * 折叠时只占一行摘要：`任务清单 · 3/5`（有标题则补 ` · 标题`），
 * 展开后复用同一条时间线下方的命令卡/结果卡样式：`WorkProcessCardStyle` 的 10dp 圆角浅底卡片、
 * 0.5dp 描边与内缩分隔线，步骤行继续复用共享 [TaskListItemRow]；不使用输入框玻璃胶囊或外阴影。
 */
@Composable
internal fun ArchivedTaskListWorkRow(
    snapshot: TaskListSnapshot,
    running: Boolean,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(snapshot.title) { mutableStateOf(false) }
    val onExpandItem = LocalOnChatItemExpand.current
    val colors = EtaTheme.colors
    val isDark = colors.surface.luminance() < 0.5f
    val fraction = taskListProgressFraction(snapshot)
    val progressColor = if (snapshot.allCompleted) StatusSuccess else colors.primary
    val summary = buildString {
        append(
            stringResource(
                R.string.task_list_archived_summary,
                snapshot.completedCount,
                snapshot.totalCount,
            ),
        )
        val title = snapshot.title
        if (!title.isNullOrBlank()) {
            append(" · ")
            append(title)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .workProcessCardSurface(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = WorkProcessCardStyle.HeaderMinHeight)
                .clip(
                    RoundedCornerShape(
                        topStart = WorkProcessCardStyle.CornerRadius,
                        topEnd = WorkProcessCardStyle.CornerRadius,
                    ),
                )
                .clickable {
                    val next = !expanded
                    if (next) onExpandItem()
                    expanded = next
                }
                .padding(
                    start = WorkProcessCardStyle.HeaderStartPadding,
                    end = 4.dp,
                    top = 2.dp,
                    bottom = 2.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EtaIcon(
                imageVector = EtaIcons.MultiSelect,
                contentDescription = null,
                modifier = Modifier.size(EtaIconSizes.Meta),
                tint = if (running) colors.primary else colors.onSurfaceVariantSummary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            ShimmerText(
                text = summary,
                active = running,
                style = EtaTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            MiniProgressBar(
                fraction = fraction,
                color = progressColor,
                isDark = isDark,
            )
            ExpandChevron(
                expanded = expanded,
                contentDescription = stringResource(
                    if (expanded) R.string.task_list_collapse else R.string.task_list_expand,
                ),
                modifier = Modifier.padding(start = 6.dp, end = 4.dp),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = ExpandDownEnter,
            exit = CollapseUpExit,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                WorkProcessCardDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .couiVerticalScroll(rememberScrollState())
                        .padding(
                            horizontal = WorkProcessCardStyle.ContentHorizontalPadding,
                            vertical = WorkProcessCardStyle.ContentVerticalPadding,
                        ),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    snapshot.items.forEach { item ->
                        key(item.id) {
                            TaskListItemRow(item = item, isDark = isDark)
                        }
                    }
                }
            }
        }
    }
}
