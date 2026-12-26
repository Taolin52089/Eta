/*
 * Ported from eta-flat (GPL-3.0), source:
 *   app/src/main/kotlin/io/github/mangi/eta/ui/screens/tools/AppInspectSettingsScreen.kt
 * Modified for Eta:
 * - package renamed; COUI / ColorOS 17 layout (ScaffoldPage + EtaSettingsGroup + EtaSwitchItem +
 *   EtaRadioButtonVisual + EtaCheckboxVisual + EtaButton), single-layer groups without nested cards
 * - full standard + advanced mode UI with risk confirmation dialog, sensitive-field redaction toggle,
 *   FLAG_SECURE allowance toggle, single allowlist entry card
 * - allowlist-only policy: every app is blocked by default; only apps on the allowlist can be inspected
 * - picker sheet uses EtaBottomSheet + EtaSearchBar + EtaSegmentedControl + COUI Checkbox rows; buttons
 *   inside the sheet sample an isolated solid-color backdrop rather than LocalCouiMenuBackdrop (which
 *   inside COUI BottomSheet records the sheet's own content and causes RenderNode self-recursion)
 * - Android 13 branch removed (Eta minSdk 34)
 */
package io.github.qilaiwing.eta.ui.screens.tools

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.button.CouiButtonColors
import com.itos.coui.button.CouiButtonDefaults
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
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
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.components.StatusWarning
import io.github.qilaiwing.eta.ui.coui.EtaBottomSheet
import io.github.qilaiwing.eta.ui.coui.EtaButton
import io.github.qilaiwing.eta.ui.coui.EtaCheckboxVisual
import io.github.qilaiwing.eta.ui.coui.EtaConfirmDialog
import io.github.qilaiwing.eta.ui.coui.EtaCouiText
import io.github.qilaiwing.eta.ui.coui.EtaDivider
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaItemSummary
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaRadioButtonVisual
import io.github.qilaiwing.eta.ui.coui.EtaSearchBar
import io.github.qilaiwing.eta.ui.coui.EtaSegmentedControl
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaSwitchItem
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AppInspectSettingsScreen(
    onBack: () -> Unit,
    loadInstalledApps: suspend (Context, Set<String>) -> Result<List<AppInspectLoadedApp>> =
        { context, allowlist -> AppInspectInstalledAppsLoader.load(context, allowlist) },
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val currentLoader by rememberUpdatedState(loadInstalledApps)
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
    var pickerReloadKey by remember { mutableIntStateOf(0) }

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
            val loaded = currentLoader(context, config.allowedPackages)
            loaded.onSuccess {
                installedApps = it
                appsLoadFailed = false
            }.onFailure {
                appsLoadFailed = true
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // 防御注入加载器或未捕获的 ROM 异常：转为错误态与重试入口，绝不闪退。
            appsLoadFailed = true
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
            val entries = AppInspectAppPickerModel.normalizeEntries(
                entries = installedApps?.map { it.entry }.orEmpty(),
                configuredPackages = config.allowedPackages,
            )
            val iconMap = remember(installedApps) {
                installedApps?.associate { it.entry.packageName to it.icon }.orEmpty()
            }
            AppInspectAppPickerSheet(
                visible = showPicker,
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
        },
    ) {
        item(key = "app_inspect_overview") {
            EtaSettingsGroup(title = stringResource(R.string.app_inspect_group_general)) {
                EtaSwitchItem(
                    title = stringResource(R.string.app_inspect_enable_title),
                    summary = stringResource(R.string.app_inspect_enable_summary),
                    summaryMaxLines = 4,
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
                    verticalArrangement = Arrangement.spacedBy(10.dp),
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
            EtaSettingsGroup(
                title = stringResource(R.string.app_inspect_group_tier),
                footer = stringResource(
                    if (advancedActive) R.string.app_inspect_advanced_active_notice
                    else R.string.app_inspect_advanced_risk_hint,
                ),
            ) {
                ModeRadioRow(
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
                EtaDivider()
                ModeRadioRow(
                    title = stringResource(R.string.app_inspect_tier_advanced_title),
                    summary = stringResource(R.string.app_inspect_tier_advanced_summary),
                    selected = advancedActive,
                    onClick = {
                        if (!advancedActive) showAdvancedRiskDialog = true
                    },
                )
            }
        }

        item(key = "app_inspect_guardrails") {
            EtaSettingsGroup(
                title = stringResource(R.string.app_inspect_group_privacy),
                footer = stringResource(
                    if (advancedActive) R.string.app_inspect_privacy_footer_advanced
                    else R.string.app_inspect_privacy_footer,
                ),
            ) {
                EtaSwitchItem(
                    title = stringResource(R.string.app_inspect_redact_sensitive_title),
                    summary = stringResource(
                        if (advancedActive) R.string.app_inspect_redact_sensitive_summary_adv
                        else R.string.app_inspect_redact_sensitive_summary_std,
                    ),
                    summaryMaxLines = 4,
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
                    summaryMaxLines = 4,
                    checked = config.effectiveAllowSecureWindow,
                    onCheckedChange = { checked ->
                        if (advancedActive) {
                            persist(config.copy(allowSecureWindow = checked))
                        }
                    },
                    enabled = advancedActive,
                )
                EtaDivider()
                // 仅保留放行名单：默认禁止所有应用，只有放行名单内的应用才可以透视。
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    EtaItemTitle(text = stringResource(R.string.app_inspect_allowlist_label))
                    EtaItemSummary(
                        text = stringResource(R.string.app_inspect_allowlist_summary),
                        maxLines = 4,
                    )
                    if (config.allowedPackages.isEmpty()) {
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
                                    .padding(top = 2.dp)
                                    .size(EtaIconSizes.Meta),
                            )
                            EtaItemSummary(
                                text = stringResource(R.string.app_inspect_allowlist_empty_warning),
                                color = StatusWarning,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EtaButton(
                            text = stringResource(R.string.app_inspect_list_choose),
                            onClick = { showPicker = true },
                            style = CouiButtonStyle.Primary,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        )
                        EtaButton(
                            text = stringResource(R.string.app_inspect_list_clear),
                            onClick = { saveAllowlist(emptySet()) },
                            enabled = config.allowedPackages.isNotEmpty(),
                            style = CouiButtonStyle.Secondary,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        )
                    }
                }
            }
        }

        item(key = "app_inspect_calibration") {
            EtaSettingsGroup(title = stringResource(R.string.app_inspect_group_calibration)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    EtaButton(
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
                .padding(top = 2.dp)
                .size(EtaIconSizes.Inline),
        )
        EtaCouiText(
            text = text,
            kind = CouiTextKind.ItemSummary,
            color = colors.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

/** COUI 单选行：整行可点、单一 Role.RadioButton 语义，尾部 EtaRadioButtonVisual，不叠加嵌套卡片。 */
@Composable
private fun ModeRadioRow(
    title: String,
    summary: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = EtaTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .selectable(
                selected = selected,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            EtaItemTitle(
                text = title,
                color = if (selected) colors.primary else colors.onSurface,
            )
            Spacer(modifier = Modifier.height(4.dp))
            EtaItemSummary(text = summary, maxLines = 6)
        }
        EtaRadioButtonVisual(
            selected = selected,
            modifier = Modifier.size(24.dp),
        )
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
                .size(EtaIconSizes.Inline),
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
    visible: Boolean,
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
    var selected by remember { mutableStateOf(initialSelected) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(AppInspectAppFilter.ALL) }
    var searchExpanded by remember { mutableStateOf(false) }

    // 每次重新打开时同步外部放行名单并清空上次临时搜索；关闭动画期间保留旧内容不闪烁。
    LaunchedEffect(visible) {
        if (visible) {
            selected = initialSelected
            query = ""
            filter = AppInspectAppFilter.ALL
            searchExpanded = false
        }
    }

    val visibleEntries = remember(entries, query, filter, selected) {
        AppInspectAppPickerModel.filterEntries(entries, query, filter, selected)
    }
    val visiblePackages = remember(visibleEntries) { visibleEntries.map { it.packageName } }
    val hasVisible = visiblePackages.isNotEmpty()
    val density = LocalDensity.current
    val sheetHeight = run {
        // 浮层刚创建/测试环境下 containerSize 可能为 0：回退到固定 640dp，保证 LazyColumn 始终有确定且充足的视口。
        val containerHeightPx = LocalWindowInfo.current.containerSize.height
        val windowHeight = if (containerHeightPx > 0) {
            with(density) { containerHeightPx.toDp() }
        } else {
            640.dp
        }
        (windowHeight * 0.88f).coerceIn(360.dp, 780.dp)
    }
    val filters = remember {
        listOf(
            AppInspectAppFilter.ALL to R.string.app_inspect_picker_filter_all,
            AppInspectAppFilter.USER to R.string.app_inspect_picker_filter_user,
            AppInspectAppFilter.SYSTEM to R.string.app_inspect_picker_filter_system,
            AppInspectAppFilter.SELECTED to R.string.app_inspect_picker_filter_selected,
        )
    }
    val filterLabels = filters.map { (_, labelRes) -> stringResource(labelRes) }
    val selectedIndex = filters.indexOfFirst { it.first == filter }.coerceAtLeast(0)
    val batchActionsLabel = stringResource(R.string.app_inspect_picker_actions_button)

    EtaBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        title = title,
        draggable = false,
        scrollableContent = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(sheetHeight)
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
            EtaSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = stringResource(R.string.app_inspect_picker_search_hint),
                modifier = Modifier.fillMaxWidth(),
                expanded = searchExpanded,
                onExpandedChange = { next -> searchExpanded = next },
                // 与底部“取消”区分，避免搜索栏与 Sheet 同时出现两个“取消”按钮。
                cancelText = stringResource(R.string.app_inspect_picker_clear_search),
                clearDescription = stringResource(R.string.app_inspect_picker_clear_search),
            )
            EtaSegmentedControl(
                labels = filterLabels,
                selectedIndex = selectedIndex,
                onSelected = { index ->
                    filters.getOrNull(index)?.let { filter = it.first }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 6.dp),
                small = true,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                EtaCouiText(
                    text = stringResource(
                        R.string.app_inspect_picker_selected_count,
                        selected.size,
                        visibleEntries.size,
                    ),
                    kind = CouiTextKind.ItemSummary,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = batchActionsLabel },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SheetBackdropButton(
                        text = stringResource(R.string.app_inspect_picker_select_all_visible),
                        onClick = {
                            selected = AppInspectAppPickerModel.selectAllVisible(selected, visiblePackages)
                        },
                        enabled = hasVisible,
                        modifier = Modifier.weight(1f),
                    )
                    SheetBackdropButton(
                        text = stringResource(R.string.app_inspect_picker_invert_visible),
                        onClick = {
                            selected = AppInspectAppPickerModel.invertVisible(selected, visiblePackages)
                        },
                        enabled = hasVisible,
                        modifier = Modifier.weight(1f),
                    )
                    SheetBackdropButton(
                        text = stringResource(R.string.app_inspect_picker_clear_selection),
                        onClick = {
                            selected = AppInspectAppPickerModel.clearVisible(selected, visiblePackages)
                        },
                        enabled = hasVisible,
                        modifier = Modifier.weight(1f),
                    )
                }
                EtaCouiText(
                    text = stringResource(R.string.app_inspect_picker_scope_hint),
                    kind = CouiTextKind.GroupFooter,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // 列表区占据固定高度 Sheet 的剩余空间，高度有界，独立滚动。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 4.dp),
            ) {
                when {
                    loading -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(horizontal = 24.dp),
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
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            EtaCouiText(
                                text = stringResource(R.string.app_inspect_picker_load_failed),
                                kind = CouiTextKind.ItemSummary,
                                color = StatusError,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            SheetBackdropButton(
                                text = stringResource(R.string.app_inspect_picker_retry),
                                onClick = onRetry,
                                style = CouiButtonStyle.Secondary,
                                modifier = Modifier.widthIn(min = 120.dp),
                            )
                        }
                    }
                    visibleEntries.isEmpty() -> Box(
                        modifier = Modifier.fillMaxSize(),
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
                        contentPadding = PaddingValues(vertical = 4.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(
                            items = visibleEntries,
                            key = { _, entry -> entry.packageName },
                            contentType = { _, _ -> "app_inspect_app" },
                        ) { index, entry ->
                            val checked = entry.packageName in selected
                            AppPickerRow(
                                entry = entry,
                                icon = icons[entry.packageName],
                                checked = checked,
                                onToggle = {
                                    selected = AppInspectAppPickerModel.toggle(selected, entry.packageName)
                                },
                            )
                            if (index < visibleEntries.lastIndex) {
                                EtaDivider(modifier = Modifier.padding(start = 68.dp, end = 16.dp))
                            }
                        }
                    }
                }
            }

            // 底部固定操作栏（COUI 胶囊按钮 + 隔离背景源）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SheetBackdropButton(
                    text = stringResource(R.string.app_inspect_picker_cancel),
                    onClick = onDismiss,
                    style = CouiButtonStyle.Secondary,
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                )
                SheetBackdropButton(
                    text = stringResource(R.string.app_inspect_picker_confirm_count, selected.size),
                    onClick = { onConfirm(selected) },
                    style = CouiButtonStyle.Primary,
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                )
            }
        }
    }
}

/**
 * BottomSheet 内的安全 EtaButton：
 * EtaButton 在浮层内默认回退到 rememberCouiWindowBackdrop()（COUI BottomSheet 内为 menu-window 背景源，
 * 记录整个 Sheet 内容），按钮采样包含自身的 RenderNode 会造成 prepareTreeImpl 无限递归栈溢出。
 * 这里给 EtaButton 显式传入只绘制兄弟纯色背景层（不含按钮自身）的独立 backdrop，既保留 COUI 胶囊材质又杜绝自采样。
 */
@Composable
private fun SheetBackdropButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    style: CouiButtonStyle = CouiButtonStyle.Secondary,
) {
    val dark = EtaTheme.isDark
    val surfaceColor = CouiDialogDefaults.themeColors(dark).surface
    val backdrop = rememberCouiBackdrop()
    val colors: CouiButtonColors = when (style) {
        CouiButtonStyle.Primary -> CouiButtonDefaults.primaryColors(dark)
        CouiButtonStyle.Secondary -> CouiButtonDefaults.secondaryColors(dark)
        CouiButtonStyle.Transparent -> CouiButtonDefaults.transparentColors(dark)
    }
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(CouiCapsuleShape)
                .couiBackdrop(backdrop)
                .background(surfaceColor),
        )
        EtaButton(
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
            onClick = onClick,
            enabled = enabled,
            backdrop = backdrop,
            dark = dark,
            style = style,
            colors = colors,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        ) {
            EtaCouiText(
                text = text,
                kind = CouiTextKind.Button,
                color = if (enabled) colors.content else colors.disabledContent,
                maxLines = 2,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .toggleable(
                value = checked,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = true,
                role = Role.Checkbox,
                onValueChange = { onToggle() },
            )
            .background(if (checked) colors.primary.copy(alpha = 0.06f) else Color.Transparent)
            .padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(icon)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            EtaItemTitle(
                text = entry.label,
                maxLines = 1,
            )
            EtaItemSummary(
                text = entry.packageName,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        EtaCheckboxVisual(checked = checked)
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
                modifier = Modifier.size(EtaIconSizes.ListAction),
            )
        }
    }
}
