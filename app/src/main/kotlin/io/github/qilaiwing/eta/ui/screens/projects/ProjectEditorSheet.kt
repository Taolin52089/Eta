package io.github.qilaiwing.eta.ui.screens.projects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.ui.coui.EtaButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.terminal.linux.SharedFolderMounts
import io.github.qilaiwing.eta.data.model.Project
import io.github.qilaiwing.eta.data.model.ProjectWorkingDirKind
import io.github.qilaiwing.eta.data.repository.ProjectRepository
import io.github.qilaiwing.eta.ui.coui.EtaBottomSheet
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

internal data class ProjectEditorDraft(
    val name: String,
    val workingDirKind: ProjectWorkingDirKind,
    val workingDirPath: String?,
    val createDirIfMissing: Boolean,
)

@Composable
internal fun ProjectEditorSheet(
    show: Boolean,
    editingProject: Project?,
    onDismiss: () -> Unit,
    onSave: (ProjectEditorDraft) -> Unit,
) {
    val sheetTitle = stringResource(
        if (editingProject == null) R.string.project_create else R.string.project_edit,
    )
    val saveFailedMessage = stringResource(R.string.project_save_failed)
    EtaBottomSheet(
        visible = show,
        title = sheetTitle,
        onDismissRequest = onDismiss,
        scrollableContent = false,
    ) {
        val nameState = remember(editingProject?.id) { TextFieldState(editingProject?.name.orEmpty()) }
        val initialChoice = remember(editingProject?.id) {
            when (editingProject?.workingDirKind) {
                ProjectWorkingDirKind.WORKSPACE, ProjectWorkingDirKind.LINUX -> WorkingDirChoice.Linux
                ProjectWorkingDirKind.ANDROID -> WorkingDirChoice.Android
                else -> WorkingDirChoice.None
            }
        }
        var workingDirExpanded by remember(editingProject?.id) {
            mutableStateOf(initialChoice != WorkingDirChoice.None)
        }
        var workingDirChoice by remember(editingProject?.id) { mutableStateOf(initialChoice) }
        val linuxPathState = remember(editingProject?.id) {
            TextFieldState(editingProject?.let(ProjectRepository::linuxPathOf).orEmpty())
        }
        val androidPathState = remember(editingProject?.id) {
            TextFieldState(
                if (editingProject?.workingDirKind == ProjectWorkingDirKind.ANDROID) {
                    editingProject.workingDirPath.orEmpty()
                } else {
                    ""
                },
            )
        }
        var validationError by remember { mutableStateOf<String?>(null) }

        val colors = EtaTheme.colors
        val nameText = nameState.text.toString().trim()
        val canSave = nameText.isNotEmpty()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. 项目名称
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldSectionLabel(text = stringResource(R.string.project_name_label))
                TextField(
                    state = nameState,
                    title = stringResource(R.string.project_name_placeholder),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 1,
                    maxLines = 1,
                )
            }

            // 2. 工作目录（可选，纯主题项目零干扰）
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldSectionLabel(text = stringResource(R.string.project_working_dir_label))
                ProjectWorkingDirSection(
                    expanded = workingDirExpanded,
                    choice = workingDirChoice,
                    projectName = nameText,
                    linuxPathState = linuxPathState,
                    androidPathState = androidPathState,
                    onExpandedChange = { workingDirExpanded = it },
                    onChoiceChange = { workingDirChoice = it },
                    onEdited = { validationError = null },
                )
            }

            if (validationError != null) {
                EtaText(
                    text = validationError.orEmpty(),
                    style = EtaTheme.textStyles.footnote1,
                    color = colors.error,
                )
            }

            Spacer(Modifier.height(4.dp))

            // 底部取消 / 保存操作栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                EtaButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    style = CouiButtonStyle.Secondary,
                ) {
                    Text(text = stringResource(R.string.action_cancel), kind = CouiTextKind.Button)
                }
                EtaButton(
                    onClick = {
                        val draft = buildValidatedDraft(
                            name = nameText,
                            expanded = workingDirExpanded,
                            choice = workingDirChoice,
                            linuxPath = linuxPathState.text.toString(),
                            androidPath = androidPathState.text.toString(),
                        )
                        if (draft == null) {
                            validationError = saveFailedMessage
                            return@EtaButton
                        }
                        onSave(draft)
                    },
                    modifier = Modifier.weight(1f),
                    enabled = canSave,
                    style = CouiButtonStyle.Primary,
                ) {
                    Text(
                        text = stringResource(
                            if (editingProject == null) R.string.project_create_confirm else R.string.action_save,
                        ),
                        kind = CouiTextKind.Button,
                    )
                }
            }
        }
    }
}

private fun buildValidatedDraft(
    name: String,
    expanded: Boolean,
    choice: WorkingDirChoice,
    linuxPath: String,
    androidPath: String,
): ProjectEditorDraft? {
    if (name.isBlank()) return null
    val none = ProjectEditorDraft(
        name = name,
        workingDirKind = ProjectWorkingDirKind.NONE,
        workingDirPath = null,
        createDirIfMissing = false,
    )
    if (!expanded) return none
    return when (choice) {
        WorkingDirChoice.None -> none
        WorkingDirChoice.Linux -> {
            if (linuxPath.isBlank()) return none
            val normalized = ProjectRepository.normalizeLinuxPath(linuxPath) ?: return null
            ProjectEditorDraft(
                name = name,
                workingDirKind = ProjectWorkingDirKind.LINUX,
                workingDirPath = normalized,
                createDirIfMissing = true,
            )
        }
        WorkingDirChoice.Android -> {
            if (androidPath.isBlank()) return none
            val normalized = SharedFolderMounts.normalizeSourcePath(androidPath) ?: return null
            ProjectEditorDraft(
                name = name,
                workingDirKind = ProjectWorkingDirKind.ANDROID,
                workingDirPath = normalized,
                createDirIfMissing = false,
            )
        }
    }
}

@Composable
private fun FieldSectionLabel(text: String) {
    EtaText(
        text = text,
        style = EtaTheme.textStyles.footnote1.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        ),
        color = EtaTheme.colors.onSurfaceVariantSummary,
        modifier = Modifier.padding(horizontal = 2.dp),
    )
}
