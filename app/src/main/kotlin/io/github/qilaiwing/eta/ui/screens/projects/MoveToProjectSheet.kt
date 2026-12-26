package io.github.qilaiwing.eta.ui.screens.projects

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.components.EtaMonospace
import io.github.qilaiwing.eta.ui.coui.EtaBottomSheet
import io.github.qilaiwing.eta.ui.coui.EtaDivider
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.model.ProjectSummaryUi

@Composable
internal fun MoveToProjectSheet(
    show: Boolean,
    projects: List<ProjectSummaryUi>,
    currentProjectId: String?,
    canRemoveFromProject: Boolean,
    onDismiss: () -> Unit,
    onSelectProject: (String) -> Unit,
    onRemoveFromProject: () -> Unit,
    onCreateProjectAndMove: () -> Unit,
) {
    EtaBottomSheet(
        visible = show,
        title = stringResource(R.string.project_move_sheet_title),
        onDismissRequest = onDismiss,
        scrollableContent = false,
    ) {
        val colors = EtaTheme.colors
        // 列表滚动内容置于 EtaBottomSheet 正文区域，底部保留导航栏避让间距。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 12.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            MoveSheetActionRow(
                icon = {
                    EtaIcon(
                        imageVector = EtaIcons.AddFolder,
                        contentDescription = null,
                        modifier = Modifier.size(EtaIconSizes.ListAction),
                        tint = colors.primary,
                    )
                },
                title = stringResource(R.string.project_move_sheet_create_new),
                titleColor = colors.primary,
                onClick = onCreateProjectAndMove,
            )

            if (canRemoveFromProject) {
                MoveSheetActionRow(
                    icon = {
                        EtaIcon(
                            imageVector = EtaIcons.Remove2,
                            contentDescription = null,
                            modifier = Modifier.size(EtaIconSizes.ListAction),
                            tint = colors.onSurfaceVariantSummary,
                        )
                    },
                    title = stringResource(R.string.project_move_sheet_remove),
                    titleColor = colors.onSurface,
                    onClick = onRemoveFromProject,
                )
            }

            if (projects.isNotEmpty()) {
                EtaDivider(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
                projects.forEach { project ->
                    val isCurrent = project.id == currentProjectId
                    MoveSheetActionRow(
                        icon = {
                            EtaIcon(
                                imageVector = EtaIcons.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(EtaIconSizes.ListAction),
                                tint = if (isCurrent) colors.primary else colors.onSurface.copy(alpha = 0.82f),
                            )
                        },
                        title = project.name,
                        subtitle = project.workingDirLabel ?: if (project.conversationCount > 0) {
                            pluralStringResource(
                                R.plurals.project_conversation_count,
                                project.conversationCount,
                                project.conversationCount,
                            )
                        } else null,
                        titleColor = if (isCurrent) colors.primary else colors.onSurface,
                        trailing = if (isCurrent) {
                            {
                                EtaIcon(
                                    imageVector = EtaIcons.Ok,
                                    contentDescription = null,
                                    modifier = Modifier.size(EtaIconSizes.Inline),
                                    tint = colors.primary,
                                )
                            }
                        } else null,
                        onClick = { onSelectProject(project.id) },
                    )
                }
            } else {
                Spacer(Modifier.height(8.dp))
                EtaText(
                    text = stringResource(R.string.project_move_sheet_empty),
                    style = EtaTheme.textStyles.body2.copy(fontSize = 13.5.sp),
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun MoveSheetActionRow(
    icon: @Composable () -> Unit,
    title: String,
    titleColor: androidx.compose.ui.graphics.Color,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon()
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            EtaText(
                text = title,
                style = EtaTheme.textStyles.body1.copy(
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                EtaText(
                    text = subtitle,
                    style = EtaTheme.textStyles.footnote1.copy(fontSize = 12.sp),
                    color = EtaTheme.colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}
