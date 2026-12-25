/*
 * Ported from eta-flat (GPL-3.0), source:
 *   app/src/main/kotlin/io/github/mangi/eta/ui/screens/tools/AppInspectSettingsScreen.kt
 * Modified for Eta:
 * - package renamed; Miuix layout, "App Inspector" wording, mode selection cards with clear
 *   selected state, compact status card, app-list picker sheet backed by installed apps
 * - full standard + advanced mode UI restored with risk confirmation dialog, sensitive-field
 *   redaction toggle, FLAG_SECURE allowance toggle, single allowlist card
 * - allowlist-only policy: every app is blocked by default; only apps on the allowlist can be
 *   inspected. Picker filters are compact centered pills; batch actions use Miuix
 *   GlassTransformPopup + GlassPopupItem directly inside the sheet content BoxScope (same dialog
 *   window as the More anchor, no cross-window TopLayer)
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
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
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
import io.github.qilaiwing.eta.ui.components.FooterHint
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.components.StatusWarning
import io.github.qilaiwing.eta.ui.components.currentGlassOverlayBackdrop
import io.github.qilaiwing.eta.ui.components.glassOverlayTextFieldColors
import io.github.qilaiwing.eta.ui.components.rememberDraftTextFieldState
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun AppInspectSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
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
                context.getString(R.string.settings_write_failed),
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
                context.getString(R.string.app_inspect_packages_saved),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    val effectiveTier = config.effectiveTier
    val advancedActive = effectiveTier == AppInspectTier.ADVANCED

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
            Column {
                SmallTitle(stringResource(R.string.app_inspect_group_general))
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    SwitchPreference(
                        title = stringResource(R.string.app_inspect_enable_title),
                        summary = stringResource(R.string.app_inspect_enable_summary),
                        checked = config.enabled,
                        onCheckedChange = { checked ->
                            if (checked && !rootState.isGranted) {
                                Toast.makeText(
                                    context.applicationContext,
                                    context.getString(R.string.app_inspect_root_required_toast),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            } else {
                                persist(config.copy(enabled = checked))
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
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
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Rounded.WarningAmber
                        }
                        StatusLine(
                            icon = statusIcon,
                            tint = statusTint,
                            text = statusText,
                        )
                        StatusLine(
                            icon = Icons.Rounded.Security,
                            tint = MiuixTheme.colorScheme.primary,
                            text = if (hasCachedProfile) {
                                stringResource(R.string.app_inspect_calibration_cached)
                            } else {
                                stringResource(R.string.app_inspect_calibration_not_run)
                            },
                        )
                    }
                }
            }
        }

        item(key = "app_inspect_tier") {
            Column {
                SmallTitle(stringResource(R.string.app_inspect_group_tier))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ModeOptionCard(
                        title = stringResource(R.string.app_inspect_tier_standard_title),
                        summary = stringResource(R.string.app_inspect_tier_standard_summary),
                        selected = !advancedActive,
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
                        onClick = {
                            if (!advancedActive) showAdvancedRiskDialog = true
                        },
                    )
                }
                FooterHint(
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
                SmallTitle(stringResource(R.string.app_inspect_group_privacy))
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    SwitchPreference(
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
                    SwitchPreference(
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
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                )
                FooterHint(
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
            Column {
                SmallTitle(stringResource(R.string.app_inspect_group_calibration))
                Card(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TextButton(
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
                                            true to context.getString(R.string.app_inspect_calibration_success)
                                        } else {
                                            false to context.getString(
                                                R.string.app_inspect_calibration_failed,
                                                "${outcome.errorCode}: ${outcome.message}",
                                            )
                                        }
                                        calibrating = false
                                    }
                                }
                            },
                            enabled = rootState.isGranted && !calibrating && binaryFile.isFile,
                            minHeight = 48.dp,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        calibrationResult?.let { (ok, msg) ->
                            InspectStatusBanner(
                                text = msg,
                                tint = if (ok) StatusSuccess else StatusError,
                                icon = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAdvancedRiskDialog) {
        GlassDialog(
            show = true,
            backdrop = currentGlassOverlayBackdrop(),
            title = stringResource(R.string.app_inspect_risk_dialog_title),
            summary = stringResource(R.string.app_inspect_risk_dialog_summary),
            onDismissRequest = { showAdvancedRiskDialog = false },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.app_inspect_risk_dialog_bullets),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                DialogActions(
                    confirmText = stringResource(R.string.app_inspect_risk_dialog_confirm),
                    destructive = true,
                    onCancel = { showAdvancedRiskDialog = false },
                    onConfirm = {
                        showAdvancedRiskDialog = false
                        persist(
                            config.copy(
                                tier = AppInspectTier.ADVANCED,
                                advancedRiskAccepted = true,
                            ),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun StatusLine(
    icon: ImageVector,
    tint: Color,
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(18.dp),
        )
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurface,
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
) {
    val colors = MiuixTheme.colorScheme
    val container = if (selected) colors.primary.copy(alpha = 0.10f) else colors.surfaceContainer
    val borderColor = if (selected) colors.primary else colors.outline
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleSurface(color = container, cornerRadius = 16.dp)
            .squircleBorder(
                width = if (selected) 1.5.dp else 0.5.dp,
                color = borderColor,
                cornerRadius = 16.dp,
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
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) colors.primary else colors.onSurface,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = summary,
                    style = MiuixTheme.textStyles.footnote1,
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
    val colors = MiuixTheme.colorScheme
    Card(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                color = colors.onSurface,
            )
            Text(
                text = summary,
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
            )
            warning?.let {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = StatusWarning,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(16.dp),
                    )
                    Text(
                        text = it,
                        style = MiuixTheme.textStyles.footnote1,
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
                TextButton(
                    text = stringResource(R.string.app_inspect_list_choose),
                    onClick = onChoose,
                    minHeight = 48.dp,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.app_inspect_list_clear),
                    onClick = onClear,
                    enabled = hasSelection,
                    minHeight = 48.dp,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f),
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
    Card(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(18.dp),
            )
            Text(
                text = text,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurface,
            )
        }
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
    val colors = MiuixTheme.colorScheme
    val title = stringResource(R.string.app_inspect_picker_title)
    val description = stringResource(R.string.app_inspect_picker_desc)
    var selected by remember(initialSelected) { mutableStateOf(initialSelected) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AppInspectAppFilter.ALL) }
    var showActionsMenu by remember { mutableStateOf(false) }
    val actionsAnchor = rememberGlassPopupAnchor()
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

    GlassBottomSheet(
        show = true,
        backdrop = currentGlassOverlayBackdrop(),
        progressiveBlur = false,
        title = title,
        endAction = {
            // 右上角只保留“更多操作”菜单入口（全选当前/反选当前/清空）。
            IconButton(
                onClick = { showActionsMenu = !showActionsMenu },
                modifier = Modifier
                    .size(48.dp)
                    .glassPopupAnchor(anchor = actionsAnchor, cornerRadius = 24.dp),
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                    contentDescription = stringResource(R.string.app_inspect_picker_actions_button),
                    tint = colors.onSurface,
                    modifier = Modifier
                        .size(24.dp)
                        .glassPopupAnchorContent(actionsAnchor),
                )
            }
        },
        onDismissRequest = onDismiss,
        insideMargin = DpSize(0.dp, 0.dp),
    ) { _ ->
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = sheetHeight)
                .imePadding()
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = description,
                style = MiuixTheme.textStyles.footnote1,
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
            TextField(
                state = rememberDraftTextFieldState(query) { query = it },
                lineLimits = TextFieldLineLimits.SingleLine,
                label = stringResource(R.string.app_inspect_picker_search_hint),
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Close1),
                                contentDescription = stringResource(R.string.app_inspect_picker_clear_search),
                            )
                        }
                    }
                } else {
                    null
                },
                colors = glassOverlayTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp, bottom = 4.dp),
            )
            // 固定批量操作区
            Text(
                text = stringResource(
                    R.string.app_inspect_picker_selected_count,
                    selected.size,
                    visible.size,
                ),
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 4.dp),
            )
            Text(
                text = stringResource(R.string.app_inspect_picker_scope_hint),
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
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
                        InfiniteProgressIndicator(size = 24.dp)
                        Text(
                            text = stringResource(R.string.app_inspect_picker_loading),
                            style = MiuixTheme.textStyles.footnote1,
                            color = colors.onSurfaceVariantSummary,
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
                        Text(
                            text = stringResource(R.string.app_inspect_picker_load_failed),
                            style = MiuixTheme.textStyles.body2,
                            color = StatusError,
                        )
                        TextButton(
                            text = stringResource(R.string.app_inspect_picker_retry),
                            onClick = onRetry,
                            minHeight = 48.dp,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
                visible.isEmpty() -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(
                            if (entries.isEmpty()) R.string.app_inspect_picker_empty_all
                            else R.string.app_inspect_picker_empty,
                        ),
                        style = MiuixTheme.textStyles.body2,
                        color = colors.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 24.dp),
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
                            HorizontalDivider(modifier = Modifier.padding(start = 76.dp, end = 20.dp))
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
            // 与 More anchor 同属 GlassBottomSheet 内部 composition（同一 Dialog 窗口），
            // 直接挂在内容 BoxScope 上，不使用跨窗口 TopLayer；材质/动画/按压/禁用/遮罩由 Miuix 统一提供。
            GlassTransformPopup(
                show = showActionsMenu,
                onDismissRequest = { showActionsMenu = false },
                anchor = actionsAnchor,
                backdrop = currentGlassOverlayBackdrop(),
                anchorContent = {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = colors.onSurface,
                    )
                },
            ) {
                GlassPopupItem(
                    text = stringResource(R.string.app_inspect_picker_select_all_visible),
                    enabled = hasVisible,
                    onClick = {
                        showActionsMenu = false
                        if (hasVisible) {
                            selected = AppInspectAppPickerModel.selectAllVisible(selected, visiblePackages)
                        }
                    },
                )
                GlassPopupItem(
                    text = stringResource(R.string.app_inspect_picker_invert_visible),
                    enabled = hasVisible,
                    onClick = {
                        showActionsMenu = false
                        if (hasVisible) {
                            selected = AppInspectAppPickerModel.invertVisible(selected, visiblePackages)
                        }
                    },
                )
                GlassPopupItem(
                    text = stringResource(R.string.app_inspect_picker_clear_selection),
                    enabled = hasVisible,
                    onClick = {
                        showActionsMenu = false
                        if (hasVisible) {
                            selected = AppInspectAppPickerModel.clearVisible(selected, visiblePackages)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun FilterPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val container = if (selected) colors.primary else colors.onSurface.copy(alpha = 0.08f)
    val contentColor = if (selected) colors.onPrimary else colors.onSurfaceSecondary
    Box(
        modifier = modifier
            .height(36.dp)
            .squircleSurface(color = container, cornerRadius = 18.dp)
            .semantics { this.selected = selected }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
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
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (checked) colors.primary.copy(alpha = 0.06f) else Color.Transparent)
            .clickable(role = Role.Checkbox, onClick = onToggle)
            .heightIn(min = 56.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(icon)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.label,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.packageName,
                style = MiuixTheme.textStyles.footnote2,
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Checkbox(
            state = if (checked) ToggleableState.On else ToggleableState.Off,
            onClick = onToggle,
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
            Icon(
                imageVector = Icons.Rounded.Apps,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}
