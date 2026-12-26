/*
 * Ported from eta-flat (GPL-3.0), source:
 *   app/src/main/kotlin/io/github/mangi/eta/ui/screens/tools/AppInspectSettingsScreen.kt
 * Modified for Eta:
 * - package renamed; COUI layout, "App Inspector" wording, mode selection cards with clear
 *   selected state, compact status card, app-list picker sheet backed by installed apps
 * - full standard + advanced mode UI restored with risk confirmation dialog, sensitive-field
 *   redaction toggle, FLAG_SECURE allowance toggle, single allowlist card
 * - allowlist-only policy: every app is blocked by default; only apps on the allowlist can be
 *   inspected. Picker filters are compact centered pills; batch actions use COUI Menu
 * - Android 13 branch removed (Eta minSdk 34)
 */
package io.github.qilaiwing.eta.ui.screens.tools

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.textfield.TextField
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.device.BoundedRootCommandExecutor
import io.github.qilaiwing.eta.agent.device.RootAccess
import io.github.qilaiwing.eta.agent.inspect.AppInspectAppEntry
import io.github.qilaiwing.eta.agent.inspect.AppInspectAppFilter
import io.github.qilaiwing.eta.agent.inspect.AppInspectAppPickerModel
import io.github.qilaiwing.eta.agent.inspect.AppInspectCalibrationProbe
import io.github.qilaiwing.eta.agent.inspect.AppInspectConfig
import io.github.qilaiwing.eta.agent.inspect.AppInspectPreferences
import io.github.qilaiwing.eta.agent.inspect.AppInspectTier
import io.github.qilaiwing.eta.agent.inspect.AppInspectToolExecutor
import io.github.qilaiwing.eta.core.AndroidAgentLogger
import io.github.qilaiwing.eta.ui.components.DialogActions
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.components.StatusWarning
import io.github.qilaiwing.eta.ui.components.rememberDraftTextFieldState
import io.github.qilaiwing.eta.ui.coui.EtaAnchoredMenu
import io.github.qilaiwing.eta.ui.coui.EtaBottomSheet
import io.github.qilaiwing.eta.ui.coui.EtaCheckbox
import io.github.qilaiwing.eta.ui.coui.EtaConfirmDialog
import io.github.qilaiwing.eta.ui.coui.EtaCouiText
import io.github.qilaiwing.eta.ui.coui.EtaDivider
import io.github.qilaiwing.eta.ui.coui.EtaFooter
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaMenuItem
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaSwitchItem
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTextFieldSurface
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AppInspectSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val rootState by RootAccess.state.collectAsStateWithLifecycle()
    val prefs: SharedPreferences = remember(context.applicationContext) {
        AppInspectPreferences.preferences(context)
    }

    var config by remember(prefs) {
        mutableStateOf(AppInspectConfig.fromPreferences(prefs))
    }
    var showAdvancedRiskDialog by remember { mutableStateOf(false) }
    var calibrating by remember { mutableStateOf(false) }
    var calibrationResult by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var hasCachedProfile by remember { mutableStateOf(false) }
    var installedApps by remember { mutableStateOf<List<AppInspectLoadedApp>?>(null) }
    var appsLoading by remember { mutableStateOf(false) }
    var appsLoadFailed by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var pickerReloadKey by remember { mutableStateOf(0) }

    val binaryFile = remember(context.applicationContext) {
        File(context.applicationInfo.nativeLibraryDir, AppInspectToolExecutor.BINARY_NAME)
    }

    LaunchedEffect(Unit) {
        if (!rootState.isGranted && !rootState.isChecking) {
            RootAccess.refresh(context)
        }
        hasCachedProfile = withContext(Dispatchers.IO) {
            AppInspectCalibrationProbe.hasCachedProfile(context)
        }
    }

    LaunchedEffect(showPicker, pickerReloadKey) {
        if (!showPicker || installedApps != null) return@LaunchedEffect
        appsLoading = true
        appsLoadFailed = false
        try {
            val loaded = AppInspectInstalledAppsLoader.load(
                context = context,
                allowlistPackages = config.allowedPackages,
            )
            loaded.onSuccess {
                installedApps = it
                appsLoadFailed = false
            }.onFailure {
                appsLoadFailed = true
            }
        } finally {
            appsLoading = false
        }
    }

    fun persist(updated: AppInspectConfig): Boolean {
        val saved = AppInspectConfig.saveToPreferences(prefs, updated)
        if (saved) {
            config = updated
        } else {
            Toast.makeText(
                context.applicationContext,
                resources.getString(R.string.settings_write_failed),
                Toast.LENGTH_SHORT,
            ).show()
        }
        return saved
    }

    fun saveAllowlist(selected: Set<String>) {
        val updated = AppInspectAppPickerModel.applySelectionToConfig(config, selected)
        if (persist(updated)) {
            Toast.makeText(
                context.applicationContext,
                resources.getString(R.string.app_inspect_packages_saved),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val effectiveTier = config.effectiveTier
    val advancedActive = effectiveTier == AppInspectTier.ADVANCED
    val colors = EtaTheme.colors

    ScaffoldPage(
        title = stringResource(R.string.app_inspect_settings_title),
        onBack = onBack,
        modifier = Modifier.imePadding(),
        overlay = {
            if (showPicker) {
                val entries = AppInspectAppPickerModel.normalizeEntries(
                    entries = installedApps?.map { it.entry }.orEmpty(),
                    configuredPackages = config.allowedPackages,
                )
                val iconMap = installedApps?.associate { it.entry.packageName to it.icon }.orEmpty()
                AppInspectAppPickerSheet(
                    entries = entries,
                    icons = iconMap,
                    loading = appsLoading,
                    loadFailed = appsLoadFailed,
                    initialSelected = config.allowedPackages,
                    onDismiss = { showPicker = false },
                    onRetry = {
                        installedApps = null
                        appsLoadFailed = false
                        pickerReloadKey += 1
                    },
                    onConfirm = { selected ->
                        showPicker = false
                        saveAllowlist(selected)
                    },
                )
            }
        },
    ) {
        item(key = "app_inspect_overview") {
            EtaSettingsGroup(title = stringResource(R.string.app_inspect_group_general)) {
                EtaSwitchItem(
                    title = stringResource(R.string.app_inspect_enable_title),
                    summary = stringResource(R.string.app_inspect_enable_summary),
                    checked = config.enabled,
                    onCheckedChange = { checked ->
                        if (checked && !rootState.isGranted) {
                            Toast.makeText(
                                context.applicationContext,
                                resources.getString(R.string.app_inspect_root_required_toast),
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            persist(config.copy(enabled = checked))
                        }
                    },
                )
                EtaDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val engineReady = binaryFile.isFile
                    val statusText = if (!rootState.isGranted) {
                        stringResource(R.string.app_inspect_root_missing_notice)
                    } else {
                        stringResource(
                            R.string.app_inspect_root_ready_notice,
                            stringResource(
                                if (engineReady) R.string.app_inspect_engine_ready
                                else R.string.app_inspect_engine_missing,
                            ),
                        )
                    }
                    val statusTint = when {
                        !rootState.isGranted || !engineReady -> StatusWarning
                        else -> StatusSuccess
                    }
                    val statusIcon = if (statusTint == StatusSuccess) {
                        EtaIcons.Ok
                    } else {
                        EtaIcons.Info
                    }
                    StatusLine(
                        icon = statusIcon,
                        tint = statusTint,
                        text = statusText,
                    )
                    StatusLine(
                        icon = EtaIcons.Security2,
                        tint = colors.primary,
                        text = if (hasCachedProfile) {
                            stringResource(R.string.app_inspect_calibration_cached)
                        } else {
                            stringResource(R.string.app_inspect_calibration_not_run)
                        },
                    )
                }
            }
        }

        item(key = "app_inspect_tier") {
            Column {
                EtaSettingsGroup(title = stringResource(R.string.app_inspect_group_tier)) {
                    ModeOptionCard(
                        title = stringResource(R.string.app_inspect_tier_standard_title),
                        summary = stringResource(R.string.app_inspect_tier_standard_summary),
                        selected = !advancedActive,
                        modifier = Modifier.padding(vertical = 5.dp),
                        onClick = {
                            if (config.tier != AppInspectTier.STANDARD || config.advancedRiskAccepted ||
                                config.allowSecureWindow || !config.redactSensitiveFields
                            ) {
                                persist(
                                    config.copy(
                                        tier = AppInspectTier.STANDARD,
                                        advancedRiskAccepted = false,
                                        allowSecureWindow = false,
                                        redactSensitiveFields = true,
                                    ),
                                )
                            }
                        },
                    )
                    ModeOptionCard(
                        title = stringResource(R.string.app_inspect_tier_advanced_title),
                        summary = stringResource(R.string.app_inspect_tier_advanced_summary),
                        selected = advancedActive,
                        modifier = Modifier.padding(vertical = 5.dp),
                        onClick = {
                            if (!advancedActive) showAdvancedRiskDialog = true
                        },
                    )
                }
                EtaFooter(
                    text = stringResource(
                        if (advancedActive) R.string.app_inspect_advanced_active_notice
                        else R.string.app_inspect_advanced_risk_hint,
                    ),
                    modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                )
            }
        }

        item(key = "app_inspect_guardrails") {
            Column {
                EtaSettingsGroup(title = stringResource(R.string.app_inspect_group_privacy)) {
                    EtaSwitchItem(
                        title = stringResource(R.string.app_inspect_redact_sensitive_title),
                        summary = stringResource(
                            if (advancedActive) R.string.app_inspect_redact_sensitive_summary_adv
                            else R.string.app_inspect_redact_sensitive_summary_std,
                        ),
                        checked = config.effectiveRedactSensitiveFields,
                        onCheckedChange = { checked ->
                            if (advancedActive) {
                                persist(config.copy(redactSensitiveFields = checked))
                            }
                        },
                        enabled = advancedActive,
                    )
                    EtaDivider()
                    EtaSwitchItem(
                        title = stringResource(R.string.app_inspect_allow_secure_title),
                        summary = stringResource(
                            if (advancedActive) R.string.app_inspect_allow_secure_summary_adv
                            else R.string.app_inspect_allow_secure_summary_std,
                        ),
                        checked = config.effectiveAllowSecureWindow,
                        onCheckedChange = { checked ->
                            if (advancedActive) {
                                persist(config.copy(allowSecureWindow = checked))
                            }
                        },
                        enabled = advancedActive,
                    )
                }
                // 仅保留放行名单：默认禁止所有应用，只有放行名单内的应用才可以透视。
                AppListCard(
                    title = stringResource(R.string.app_inspect_allowlist_label),
                    summary = stringResource(R.string.app_inspect_allowlist_summary),
                    hasSelection = config.allowedPackages.isNotEmpty(),
                    warning = if (config.allowedPackages.isEmpty()) {
                        stringResource(R.string.app_inspect_allowlist_empty_warning)
                    } else {
                        null
                    },
                    onChoose = { showPicker = true },
                    onClear = { saveAllowlist(emptySet()) },
                    modifier = Modifier.padding(top = 2.dp),
                )
                EtaFooter(
                    text = stringResource(
                        if (advancedActive) R.string.app_inspect_privacy_footer_advanced
                        else R.string.app_inspect_privacy_footer,
                    ),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 12.dp),
                )
            }
        }

        item(key = "app_inspect_calibration") {
            EtaSettingsGroup(title = stringResource(R.string.app_inspect_group_calibration)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        text = if (calibrating) {
                            stringResource(R.string.app_inspect_calibrating)
                        } else {
                            stringResource(R.string.app_inspect_run_calibration)
                        },
                        onClick = {
                            if (!calibrating && rootState.isGranted) {
                                calibrating = true
                                calibrationResult = null
                                scope.launch {
                                    val outcome = withContext(Dispatchers.IO) {
                                        val exec = BoundedRootCommandExecutor(
                                            logger = AndroidAgentLogger,
                                            rootAvailable = { RootAccess.isGranted },
                                        )
                                        try {
                                            AppInspectCalibrationProbe.recalibrateNow(
                                                context = context,
                                                binaryFile = binaryFile,
                                                runCommand = exec::execute,
                                            )
                                        } finally {
                                            exec.close()
                                        }
                                    }
                                    hasCachedProfile = withContext(Dispatchers.IO) {
                                        AppInspectCalibrationProbe.hasCachedProfile(context)
                                    }
                                    calibrationResult = if (outcome.ok) {
                                        true to resources.getString(R.string.app_inspect_calibration_success)
                                    } else {
                                        false to resources.getString(
                                            R.string.app_inspect_calibration_failed,
                                            "${outcome.errorCode}: ${outcome.message}",
                                        )
                                    }
                                    calibrating = false
                                }
                            }
                        },
                        enabled = rootState.isGranted && !calibrating && binaryFile.isFile,
                        style = CouiButtonStyle.Primary,
                    )

                    calibrationResult?.let { (ok, msg) ->
                        InspectStatusBanner(
                            text = msg,
                            tint = if (ok) StatusSuccess else StatusError,
                            icon = if (ok) EtaIcons.Ok else EtaIcons.Error2,
                        )
                    }
                }
            }
        }
    }

    EtaConfirmDialog(
        visible = showAdvancedRiskDialog,
        title = stringResource(R.string.app_inspect_risk_dialog_title),
        message = stringResource(R.string.app_inspect_risk_dialog_summary) +
            "\n\n" + stringResource(R.string.app_inspect_risk_dialog_bullets),
        confirmText = stringResource(R.string.app_inspect_risk_dialog_confirm),
        destructive = true,
        onConfirm = {
            showAdvancedRiskDialog = false
            persist(
                config.copy(
                    tier = AppInspectTier.ADVANCED,
                    advancedRiskAccepted = true,
                ),
            )
        },
        onDismissRequest = { showAdvancedRiskDialog = false },
        cancelText = stringResource(R.string.action_cancel),
    )
}

@Composable
private fun StatusLine(
    icon: ImageVector,
    tint: Color,
    text: String,
    modifier: Modifier = Modifier,
) {
    val colors = EtaTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        EtaIcon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(18.dp),
        )
        EtaCouiText(
            text = text,
            kind = CouiTextKind.ItemSummary,
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ModeOptionCard(
    title: String,
    summary: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = EtaTheme.colors
    val container = if (selected) colors.primary.copy(alpha = 0.10f) else colors.surfaceContainer
    val borderColor = if (selected) colors.primary else colors.outline
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(container)
            .border(
                width = if (selected) 1.5.dp else 0.5.dp,
                color = borderColor,
                shape = shape,
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .border(2.dp, if (selected) colors.primary else colors.outline, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(colors.primary, CircleShape),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                EtaCouiText(
                    text = title,
                    kind = CouiTextKind.ItemTitle,
                    color = if (selected) colors.primary else colors.onSurface,
                )
                Spacer(modifier = Modifier.height(3.dp))
                EtaCouiText(
                    text = summary,
                    kind = CouiTextKind.ItemSummary,
                    color = colors.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun AppListCard(
    title: String,
    summary: String,
    hasSelection: Boolean,
    warning: String?,
    onChoose: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = EtaTheme.colors
    EtaSettingsGroup(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EtaCouiText(
                text = title,
                kind = CouiTextKind.ItemTitle,
                color = colors.onSurface,
            )
            EtaCouiText(
                text = summary,
                kind = CouiTextKind.ItemSummary,
                color = colors.onSurfaceVariantSummary,
            )
            warning?.let {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    EtaIcon(
                        imageVector = EtaIcons.Info,
                        contentDescription = null,
                        tint = StatusWarning,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(16.dp),
                    )
                    EtaCouiText(
                        text = it,
                        kind = CouiTextKind.ItemSummary,
                        color = StatusWarning,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    text = stringResource(R.string.app_inspect_list_choose),
                    onClick = onChoose,
                    style = CouiButtonStyle.Primary,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                )
                Button(
                    text = stringResource(R.string.app_inspect_list_clear),
                    onClick = onClear,
                    enabled = hasSelection,
                    style = CouiButtonStyle.Secondary,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                )
            }
        }
    }
}

@Composable
private fun InspectStatusBanner(
    text: String,
    tint: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    val colors = EtaTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceContainerHigh)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        EtaIcon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(18.dp),
        )
        EtaCouiText(
            text = text,
            kind = CouiTextKind.ItemSummary,
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun AppInspectAppPickerSheet(
    entries: List<AppInspectAppEntry>,
    icons: Map<String, Bitmap?>,
    loading: Boolean,
    loadFailed: Boolean,
    initialSelected: Set<String>,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onConfirm: (Set<String>) -> Unit,
) {
    val colors = EtaTheme.colors
    val title = stringResource(R.string.app_inspect_picker_title)
    val description = stringResource(R.string.app_inspect_picker_desc)
    var selected by remember(initialSelected) { mutableStateOf(initialSelected) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AppInspectAppFilter.ALL) }
    var showActionsMenu by remember { mutableStateOf(false) }
    val menuBackState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = menuBackState,
        isBackEnabled = showActionsMenu,
        onBackCompleted = { showActionsMenu = false },
    )
    val visible = remember(entries, query, filter, selected) {
        AppInspectAppPickerModel.filterEntries(entries, query, filter, selected)
    }
    val visiblePackages = remember(visible) { visible.map { it.packageName } }
    val hasVisible = visiblePackages.isNotEmpty()
    val density = LocalDensity.current
    val sheetHeight = with(density) {
        LocalWindowInfo.current.containerSize.height.toDp()
    } * 0.92f
    val filters = remember {
        listOf(
            AppInspectAppFilter.ALL to R.string.app_inspect_picker_filter_all,
            AppInspectAppFilter.USER to R.string.app_inspect_picker_filter_user,
            AppInspectAppFilter.SYSTEM to R.string.app_inspect_picker_filter_system,
            AppInspectAppFilter.SELECTED to R.string.app_inspect_picker_filter_selected,
        )
    }
    val actionsButtonDescription = stringResource(R.string.app_inspect_picker_actions_button)
    val selectAllText = stringResource(R.string.app_inspect_picker_select_all_visible)
    val invertText = stringResource(R.string.app_inspect_picker_invert_visible)
    val clearText = stringResource(R.string.app_inspect_picker_clear_selection)
    val actionItems = remember(hasVisible, selectAllText, invertText, clearText) {
        listOf(
            EtaMenuItem(value = PickerBatchAction.SelectAllVisible, text = selectAllText, enabled = hasVisible),
            EtaMenuItem(value = PickerBatchAction.InvertVisible, text = invertText, enabled = hasVisible),
            EtaMenuItem(value = PickerBatchAction.ClearVisible, text = clearText, enabled = hasVisible),
        )
    }

    EtaBottomSheet(
        visible = true,
        onDismissRequest = onDismiss,
        title = title,
        scrollableContent = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = sheetHeight)
                .imePadding()
                .navigationBarsPadding(),
        ) {
            EtaCouiText(
                text = description,
                kind = CouiTextKind.ItemSummary,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 4.dp),
            )
            // 紧凑筛选胶囊：全部 / 用户应用 / 系统应用 / 已选，单行横向滚动
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                filters.forEach { (item, labelRes) ->
                    FilterPill(
                        text = stringResource(labelRes),
                        selected = filter == item,
                        onClick = { filter = item },
                    )
                }
            }
            // 固定搜索框
            EtaTextFieldSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp, bottom = 4.dp),
            ) {
                TextField(
                    modifier = Modifier.fillMaxWidth(),
                    state = rememberDraftTextFieldState(query) { query = it },
                    minLines = 1,
                    maxLines = 1,
                    title = stringResource(R.string.app_inspect_picker_search_hint),
                    leading = {
                        EtaIcon(
                            imageVector = EtaIcons.Search,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = colors.onSurfaceVariantActions,
                        )
                    },
                    trailing = if (query.isNotEmpty()) {
                        {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) { query = "" },
                                contentAlignment = Alignment.Center,
                            ) {
                                EtaIcon(
                                    imageVector = EtaIcons.Close1,
                                    contentDescription = stringResource(R.string.app_inspect_picker_clear_search),
                                    modifier = Modifier.size(18.dp),
                                    tint = colors.onSurfaceVariantActions,
                                )
                            }
                        }
                    } else {
                        null
                    },
                )
            }
            // 固定批量操作区
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EtaText(
                    text = stringResource(
                        R.string.app_inspect_picker_selected_count,
                        selected.size,
                        visible.size,
                    ),
                    style = EtaTheme.textStyles.body2,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                EtaAnchoredMenu(
                    expanded = showActionsMenu,
                    onExpandedChange = { showActionsMenu = it },
                    items = actionItems,
                    onItemClick = { item ->
                        showActionsMenu = false
                        if (hasVisible) {
                            selected = when (item.value) {
                                PickerBatchAction.SelectAllVisible ->
                                    AppInspectAppPickerModel.selectAllVisible(selected, visiblePackages)
                                PickerBatchAction.InvertVisible ->
                                    AppInspectAppPickerModel.invertVisible(selected, visiblePackages)
                                PickerBatchAction.ClearVisible ->
                                    AppInspectAppPickerModel.clearVisible(selected, visiblePackages)
                            }
                        }
                    },
                ) { openMenu ->
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = openMenu),
                        contentAlignment = Alignment.Center,
                    ) {
                        EtaIcon(
                            imageVector = EtaIcons.More,
                            contentDescription = actionsButtonDescription,
                            modifier = Modifier.size(22.dp),
                            tint = colors.onSurface,
                        )
                    }
                }
            }
            BasicText(
                text = stringResource(R.string.app_inspect_picker_scope_hint),
                style = EtaTheme.textStyles.footnote2,
                color = { colors.onSurfaceVariantSummary },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 4.dp),
            )
            // 列表区固定占满剩余高度，独立滚动
            when {
                loading -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        EtaLoadingIndicator(size = 24.dp)
                        EtaCouiText(
                            text = stringResource(R.string.app_inspect_picker_loading),
                            kind = CouiTextKind.ItemSummary,
                            color = colors.onSurfaceVariantSummary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                loadFailed -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EtaCouiText(
                            text = stringResource(R.string.app_inspect_picker_load_failed),
                            kind = CouiTextKind.ItemSummary,
                            color = StatusError,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            text = stringResource(R.string.app_inspect_picker_retry),
                            onClick = onRetry,
                            style = CouiButtonStyle.Secondary,
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
                visible.isEmpty() -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    EtaCouiText(
                        text = stringResource(
                            if (entries.isEmpty()) R.string.app_inspect_picker_empty_all
                            else R.string.app_inspect_picker_empty,
                        ),
                        kind = CouiTextKind.ItemSummary,
                        color = colors.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth(),
                    )
                }
                else -> LazyColumn(
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    itemsIndexed(visible, key = { _, entry -> entry.packageName }) { index, entry ->
                        val checked = entry.packageName in selected
                        AppPickerRow(
                            entry = entry,
                            icon = icons[entry.packageName],
                            checked = checked,
                            onToggle = {
                                selected = AppInspectAppPickerModel.toggle(selected, entry.packageName)
                            },
                        )
                        if (index < visible.lastIndex) {
                            EtaDivider(modifier = Modifier.padding(start = 56.dp, end = 16.dp))
                        }
                    }
                }
            }
            // 底部固定操作栏
            DialogActions(
                confirmText = stringResource(R.string.app_inspect_picker_confirm_count, selected.size),
                cancelText = stringResource(R.string.app_inspect_picker_cancel),
                onCancel = onDismiss,
                onConfirm = { onConfirm(selected) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}

private enum class PickerBatchAction {
    SelectAllVisible,
    InvertVisible,
    ClearVisible,
}

@Composable
private fun FilterPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = EtaTheme.colors
    val container = if (selected) colors.primary else colors.onSurface.copy(alpha = 0.08f)
    val contentColor = if (selected) colors.onPrimary else colors.onSurfaceSecondary
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(container)
            .semantics { this.selected = selected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            kind = CouiTextKind.ItemValue,
            color = contentColor,
            maxLines = 1,
        )
    }
}

@Composable
private fun AppPickerRow(
    entry: AppInspectAppEntry,
    icon: Bitmap?,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val colors = EtaTheme.colors
    val dark = CouiTheme.isDark
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (checked) colors.primary.copy(alpha = 0.06f) else Color.Transparent)
            .clickable(role = Role.Checkbox, onClick = onToggle)
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(icon)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            EtaItemTitle(
                text = entry.label,
                color = colors.onSurface,
            )
            BasicText(
                text = entry.packageName,
                style = EtaTheme.textStyles.footnote2,
                color = { colors.onSurfaceVariantSummary },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        EtaCheckbox(
            checked = checked,
            onCheckedChange = { onToggle() },
            dark = dark,
        )
    }
}

@Composable
private fun AppIcon(icon: Bitmap?) {
    Box(
        modifier = Modifier.size(40.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            val image = remember(icon) { icon.asImageBitmap() }
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
            )
        } else {
            EtaIcon(
                imageVector = EtaIcons.GridView,
                contentDescription = null,
                tint = EtaTheme.colors.onSurfaceVariantSummary,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}
