package io.github.qilaiwing.eta.ui.screens.skills

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.ui.coui.EtaButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.coui.EtaConfirmDialog
import io.github.qilaiwing.eta.ui.coui.EtaCouiText
import io.github.qilaiwing.eta.ui.coui.EtaDialog
import io.github.qilaiwing.eta.ui.coui.EtaDivider
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaNavItem
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.model.AgentSkillsAction
import io.github.qilaiwing.eta.ui.model.AgentSkillsUiState
import io.github.qilaiwing.eta.ui.model.SkillItemUi
import io.github.qilaiwing.eta.ui.model.canDeleteUserSkill

@Composable
fun AgentSkillsScreen(
    state: AgentSkillsUiState,
    onAction: (AgentSkillsAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var deleteTarget by remember { mutableStateOf<SkillItemUi?>(null) }
    var retainedDeleteTarget by remember { mutableStateOf<SkillItemUi?>(null) }
    if (deleteTarget != null) retainedDeleteTarget = deleteTarget
    var retainedReplacement by remember { mutableStateOf(state.replacement) }
    if (state.replacement != null) retainedReplacement = state.replacement
    var retainedNotice by remember { mutableStateOf(state.notice) }
    if (state.notice != null) retainedNotice = state.notice
    val operationPending = state.isImporting || state.busySkillId != null
    val zipPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onAction(AgentSkillsAction.ImportZip(uri.toString()))
    }
    val openZipPicker = {
        zipPicker.launch(
            arrayOf(
                "application/zip",
                "application/x-zip-compressed",
                "application/octet-stream",
            ),
        )
    }

    val installed = state.skills.filter { it.installed }
    val builtinInstalled = installed.filter { it.source == "builtin" }
    val userInstalled = installed.filter { it.canDeleteUserSkill }
    val removed = state.skills.filter { !it.installed }

    ScaffoldPage(
        title = stringResource(R.string.route_skills),
        onBack = { onAction(AgentSkillsAction.NavigateBack) },
        modifier = modifier,
        overlay = {
            val activeReplacement = state.replacement ?: retainedReplacement
            EtaConfirmDialog(
                visible = state.replacement != null,
                title = stringResource(R.string.ui_replace_user_skills_250e98),
                message = activeReplacement?.let { replacement ->
                    stringResource(R.string.skills_replace_summary, replacement.name, replacement.id)
                },
                confirmText = stringResource(R.string.skills_replace),
                confirmEnabled = !operationPending && activeReplacement != null,
                onConfirm = { onAction(AgentSkillsAction.ConfirmZipReplacement) },
                onDismissRequest = { onAction(AgentSkillsAction.CancelZipReplacement) },
                cancelText = stringResource(R.string.action_cancel),
            )

            val activeDeleteSkill = deleteTarget ?: retainedDeleteTarget
            EtaConfirmDialog(
                visible = deleteTarget != null,
                title = stringResource(R.string.ui_delete_user_skills_f319a9),
                message = activeDeleteSkill?.let { skill ->
                    stringResource(R.string.skills_delete_summary, skill.name)
                },
                confirmText = stringResource(R.string.ui_delete_3755f5),
                destructive = true,
                confirmEnabled = !operationPending && activeDeleteSkill != null,
                onConfirm = {
                    val target = activeDeleteSkill
                    deleteTarget = null
                    if (target != null) onAction(AgentSkillsAction.DeleteSkill(target.id))
                },
                onDismissRequest = { deleteTarget = null },
                cancelText = stringResource(R.string.action_cancel),
            )

            val activeNotice = state.notice ?: retainedNotice
            val dismissNotice = { onAction(AgentSkillsAction.DismissNotice) }
            EtaDialog(
                visible = state.notice != null,
                title = activeNotice?.title,
                message = activeNotice?.message,
                onDismissRequest = dismissNotice,
                confirmAction = CouiDialogAction(
                    text = stringResource(R.string.ui_knew_cb63c6),
                    onClick = dismissNotice,
                    style = if (activeNotice?.isError == true) {
                        CouiButtonStyle.Primary
                    } else {
                        CouiButtonStyle.Secondary
                    },
                ),
            )
        },
    ) {
        item(key = "zip-import") {
            EtaSettingsGroup(title = stringResource(R.string.ui_install_087db6)) {
                EtaNavItem(
                    title = if (state.isImporting) stringResource(R.string.skills_checking_package) else stringResource(R.string.skills_import_zip),
                    summary = if (state.isImporting) {
                        stringResource(R.string.skills_installing_package)
                    } else {
                        stringResource(R.string.skills_choose_package)
                    },
                    trailing = if (state.isImporting) {
                        { EtaLoadingIndicator(size = 20.dp) }
                    } else {
                        null
                    },
                    enabled = !operationPending,
                    onClick = openZipPicker,
                )
            }
        }

        if (builtinInstalled.isNotEmpty()) {
            item(key = "builtin") {
                EtaSettingsGroup(title = stringResource(R.string.ui_built_in_skills_1ceedf)) {
                    builtinInstalled.forEachIndexed { index, skill ->
                        if (index > 0) EtaDivider()
                        key(skill.id) {
                            SkillSwitchRow(
                                skill = skill,
                                enabled = !operationPending,
                                onToggle = { enabled ->
                                    onAction(AgentSkillsAction.ToggleSkill(skill.id, enabled))
                                },
                            )
                        }
                    }
                }
            }
        }

        if (userInstalled.isNotEmpty()) {
            item(key = "user") {
                EtaSettingsGroup(title = stringResource(R.string.ui_user_skills_748e7f)) {
                    userInstalled.forEachIndexed { index, skill ->
                        if (index > 0) EtaDivider()
                        key(skill.id) {
                            SkillSwitchRow(
                                skill = skill,
                                enabled = !operationPending,
                                onToggle = { enabled ->
                                    onAction(AgentSkillsAction.ToggleSkill(skill.id, enabled))
                                },
                                onDelete = { deleteTarget = skill },
                            )
                        }
                    }
                }
            }
        }

        if (removed.isNotEmpty()) {
            item(key = "removed") {
                EtaSettingsGroup(title = stringResource(R.string.ui_removed_4e5c49)) {
                    removed.forEachIndexed { index, skill ->
                        if (index > 0) EtaDivider()
                        key(skill.id) {
                            EtaNavItem(
                                title = skill.name,
                                summary = stringResource(R.string.ui_click_to_reinstall_dc60de),
                                enabled = !operationPending,
                                onClick = {
                                    onAction(AgentSkillsAction.ReinstallBuiltin(skill.id))
                                },
                            )
                        }
                    }
                }
            }
        }

        if (state.skills.isEmpty() && state.isLoading) {
            item(key = "loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    EtaLoadingIndicator(size = 24.dp)
                }
            }
        }
        if (state.skills.isEmpty() && !state.isLoading) {
            item(key = "empty") {
                val colors = EtaTheme.colors
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.size(48.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        EtaIcon(
                            imageVector = EtaIcons.Compress,
                            contentDescription = null,
                            modifier = Modifier.size(EtaIconSizes.Emphasis),
                            tint = colors.onSurfaceVariantSummary,
                        )
                    }
                    EtaCouiText(
                        text = stringResource(R.string.ui_no_skills_installed_yet_4e960f),
                        kind = CouiTextKind.ItemTitle,
                        color = colors.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    EtaCouiText(
                        text = stringResource(R.string.skills_choose_package),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    EtaButton(
                        text = stringResource(R.string.skills_import_zip),
                        onClick = openZipPicker,
                        enabled = !operationPending,
                        style = CouiButtonStyle.Secondary,
                    )
                }
            }
        }
    }
}
