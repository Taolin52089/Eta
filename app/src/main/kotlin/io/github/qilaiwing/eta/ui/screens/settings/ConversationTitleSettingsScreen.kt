package io.github.qilaiwing.eta.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.ui.coui.EtaButton
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Footer
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.layout.Scaffold
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaMenu
import io.github.qilaiwing.eta.ui.coui.EtaMenuItem
import com.itos.coui.scroll.couiVerticalScroll
import com.itos.coui.switch.Switch
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.LargeTopAppBar
import com.itos.coui.topappbar.TopAppBar
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.ConversationTitleSettings
import io.github.qilaiwing.eta.data.model.ReasoningEffort
import io.github.qilaiwing.eta.data.model.enabledModel
import io.github.qilaiwing.eta.data.repository.ProviderRepository
import io.github.qilaiwing.eta.data.repository.RuntimeConfigRepository
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaItemSummary
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.layout.WidePageContent
import io.github.qilaiwing.eta.ui.layout.rememberIsWideScreen
import io.github.qilaiwing.eta.ui.model.AgentModelPickerProjector
import kotlinx.coroutines.launch

/**
 * 设置类试点页：整页使用 COUI 组件与 Eta/COUI 主题，不包含任何 Miuix 引用。
 *
 * 覆盖 COUI Scaffold + TopAppBar/LargeTopAppBar + TopAppBarButton、Group/Item/Divider/Footer、
 * Switch、Menu（行锚点 + 选中勾）与 COUI Icon/Text；浅/深色、纯黑、Monet 均由根主题统一驱动。
 */
@Composable
internal fun ConversationTitleSettingsScreen(
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val providers by ProviderRepository.providersFlow().collectAsStateWithLifecycle(initialValue = emptyList())
    val primaryProviderId by RuntimeConfigRepository.selectedProviderIdFlow().collectAsStateWithLifecycle(initialValue = null)
    val primaryModelId by RuntimeConfigRepository.selectedModelIdFlow().collectAsStateWithLifecycle(initialValue = null)
    val titleSettings by RuntimeConfigRepository.conversationTitleSettingsFlow()
        .collectAsStateWithLifecycle(initialValue = ConversationTitleSettings())

    LaunchedEffect(Unit) {
        RuntimeConfigRepository.ensureDefaults(EtaApp.serviceInstance)
    }

    val pickerState = remember(providers, primaryProviderId, primaryModelId) {
        AgentModelPickerProjector.project(providers, primaryProviderId, primaryModelId)
    }
    val resolvedCustom = remember(providers, titleSettings.modelId) {
        titleSettings.modelId?.takeIf { it.isNotBlank() }?.let { id ->
            providers.enabledModel(id)
        }
    }
    val primaryModelName = pickerState.selectedModel?.displayName
    val followTitle = stringResource(R.string.conversation_title_settings_follow_conversation)
    val followSubtitle = primaryModelName?.let {
        stringResource(R.string.conversation_title_settings_follow_conversation_with_name, it)
    } ?: stringResource(R.string.conversation_title_settings_follow_conversation_hint)
    val modelSummary = when {
        resolvedCustom != null -> "${resolvedCustom.provider.name} / ${resolvedCustom.model.displayName}"
        !primaryModelName.isNullOrBlank() ->
            stringResource(R.string.conversation_title_settings_follow_conversation_with_name, primaryModelName)
        else -> followTitle
    }

    val effectiveCapabilities = remember(providers, resolvedCustom, primaryModelId) {
        val target = resolvedCustom ?: providers.enabledModel(primaryModelId)
        target?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }
    }
    val effortOptions = remember(effectiveCapabilities) {
        val efforts = effectiveCapabilities?.selectableEfforts.orEmpty()
        listOf<ReasoningEffort?>(null) + efforts
    }
    val autoMinimalLabel = stringResource(R.string.conversation_title_settings_reasoning_auto_minimal)
    val providerDefaultLabel = stringResource(R.string.conversation_title_settings_reasoning_provider_default)
    val effortLabels = remember(effortOptions, autoMinimalLabel, providerDefaultLabel) {
        effortOptions.map { effort ->
            when (effort) {
                null -> autoMinimalLabel
                ReasoningEffort.DEFAULT -> providerDefaultLabel
                else -> effort.displayName
            }
        }
    }
    val selectedEffortIndex = remember(effortOptions, titleSettings.reasoningEffort) {
        val current = titleSettings.resolvedReasoningEffort
        effortOptions.indexOf(current).takeIf { it >= 0 } ?: 0
    }

    val onToggleEnabled: (Boolean) -> Unit = { checked ->
        scope.launch {
            RuntimeConfigRepository.setConversationTitleSettings(
                titleSettings.copy(enabled = checked),
            )
        }
    }
    val onSelectModel: (String?) -> Unit = { modelId ->
        val nextTarget = modelId?.let { providers.enabledModel(it) } ?: providers.enabledModel(primaryModelId)
        val nextCapabilities = nextTarget?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }
        val currentEffort = titleSettings.resolvedReasoningEffort
        val keepEffort = currentEffort != null &&
            nextCapabilities?.selectableEfforts?.contains(currentEffort) == true
        scope.launch {
            RuntimeConfigRepository.setConversationTitleSettings(
                titleSettings.copy(
                    modelId = modelId,
                    reasoningEffort = if (keepEffort) currentEffort.wireValue else null,
                ),
            )
        }
    }
    val onEffortChange: (Int) -> Unit = { index ->
        val chosen = effortOptions.getOrNull(index)
        scope.launch {
            RuntimeConfigRepository.setConversationTitleSettings(
                titleSettings.copy(reasoningEffort = chosen?.wireValue),
            )
        }
    }

    val pageTitle = stringResource(R.string.conversation_title_settings_title)
    val groupTitle = stringResource(R.string.conversation_title_settings_group)
    val enabledTitle = stringResource(R.string.conversation_title_settings_enabled)
    val modelTitle = stringResource(R.string.conversation_title_settings_model)
    val effortTitle = stringResource(R.string.conversation_title_settings_reasoning_effort)
    val unsupportedSummary = stringResource(R.string.conversation_title_settings_reasoning_unsupported)
    val noteText = stringResource(R.string.conversation_title_settings_note)
    val backDescription = stringResource(R.string.action_back)

    val dark = CouiTheme.isDark
    val pageColors = CouiPageDefaults.themeColors(dark)
    val etaColors = EtaTheme.colors
    val isWide = rememberIsWideScreen()
    val scrollState = rememberScrollState()
    val behavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        canScroll = { scrollState.maxValue > 0 },
    )
    val density = LocalDensity.current

    var modelMenuExpanded by remember { mutableStateOf(false) }
    var effortMenuExpanded by remember { mutableStateOf(false) }
    val modelAnchor = rememberCouiMenuAnchor()
    val effortAnchor = rememberCouiMenuAnchor()

    val modelMenuItems = remember(pickerState, resolvedCustom, followTitle) {
        buildList<EtaMenuItem<String?>> {
            add(
                EtaMenuItem(
                    value = null,
                    text = followTitle,
                    selected = resolvedCustom == null,
                ),
            )
            pickerState.providerGroups.forEach { group ->
                group.models.forEach { model ->
                    add(
                        EtaMenuItem(
                            value = model.id,
                            text = "${group.providerName} / ${model.displayName}",
                            selected = resolvedCustom?.model?.id == model.id,
                        ),
                    )
                }
            }
        }
    }
    val effortMenuItems = remember(effortLabels, selectedEffortIndex) {
        effortLabels.mapIndexed { index, label ->
            EtaMenuItem(
                value = index,
                text = label,
                selected = index == selectedEffortIndex,
            )
        }
    }

    val navigationIcon: @Composable () -> Unit = {
        // 顶栏槽位内的 COUI 透明圆形按钮：使用 COUI Button + coui-icons 返回图标。
        EtaButton(
            modifier = Modifier.size(48.dp),
            onClick = onBack,
            dark = dark,
            style = CouiButtonStyle.Transparent,
            contentPadding = PaddingValues(0.dp),
        ) {
            Icon(
                modifier = Modifier.size(24.dp),
                imageVector = CouiIcons.Filled.Back,
                contentDescription = backDescription,
            )
        }
    }
    val barColors = CouiTopAppBarDefaults.colors(
        titleColor = pageColors.title,
        dark = dark,
    )
    val titleContent: @Composable () -> Unit = {
        BasicText(
            text = pageTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = LocalCouiTextStyle.current,
        )
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(pageColors.background)
            .nestedScroll(behavior.nestedScrollConnection),
        containerColor = pageColors.background,
        topBar = {
            if (isWide) {
                TopAppBar(
                    title = titleContent,
                    navigationIcon = navigationIcon,
                    dark = dark,
                    colors = barColors,
                )
            } else {
                LargeTopAppBar(
                    title = titleContent,
                    navigationIcon = navigationIcon,
                    scrollBehavior = behavior,
                    dark = dark,
                    colors = barColors,
                )
            }
        },
    ) { innerPadding ->
        val contentPadding = remember(behavior, innerPadding, density, isWide) {
            if (isWide) innerPadding else behavior.state.contentPadding(innerPadding, density)
        }
        WidePageContent { sidePadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .couiVerticalScroll(scrollState)
                    .padding(contentPadding)
                    .consumeWindowInsets(innerPadding)
                    .padding(horizontal = sidePadding)
                    .padding(bottom = 24.dp),
            ) {
                Group(
                    title = groupTitle,
                    colors = pageColors,
                ) {
                    Item(
                        title = {
                            Text(
                                text = enabledTitle,
                                kind = CouiTextKind.ItemTitle,
                                color = etaColors.onSurface,
                            )
                        },
                        trailing = {
                            Switch(
                                checked = titleSettings.enabled,
                                onCheckedChange = onToggleEnabled,
                                dark = dark,
                            )
                        },
                        dark = dark,
                    )
                    Divider()
                    Item(
                        modifier = Modifier.couiMenuAnchor(modelAnchor),
                        title = {
                            Text(
                                text = modelTitle,
                                kind = CouiTextKind.ItemTitle,
                                color = if (titleSettings.enabled) etaColors.onSurface else etaColors.disabledOnSurface,
                            )
                        },
                        summary = {
                            EtaItemSummary(
                                text = modelSummary,
                                color = if (titleSettings.enabled) {
                                    etaColors.onSurfaceVariantSummary
                                } else {
                                    etaColors.disabledOnSurface
                                },
                            )
                        },
                        trailing = {
                            EtaIcon(
                                imageVector = EtaIcons.ChevronForward,
                                contentDescription = null,
                                modifier = Modifier.size(EtaIconSizes.Inline),
                                tint = if (titleSettings.enabled) pageColors.summary else pageColors.disabled,
                            )
                        },
                        onClick = { modelAnchor.open { modelMenuExpanded = true } },
                        enabled = titleSettings.enabled,
                        dark = dark,
                    )
                    Divider()
                    if (effortOptions.size > 1) {
                        val currentEffortLabel = effortLabels.getOrElse(selectedEffortIndex) { "" }
                        Item(
                            modifier = Modifier.couiMenuAnchor(effortAnchor),
                            title = {
                                Text(
                                    text = effortTitle,
                                    kind = CouiTextKind.ItemTitle,
                                    color = if (titleSettings.enabled) etaColors.onSurface else etaColors.disabledOnSurface,
                                )
                            },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = currentEffortLabel,
                                        kind = CouiTextKind.ItemValue,
                                        color = if (titleSettings.enabled) {
                                            etaColors.onSurfaceVariantSummary
                                        } else {
                                            etaColors.disabledOnSurface
                                        },
                                    )
                                    EtaIcon(
                                        imageVector = EtaIcons.ExpandList,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .padding(start = 4.dp)
                                            .size(EtaIconSizes.Inline),
                                        tint = if (titleSettings.enabled) pageColors.summary else pageColors.disabled,
                                    )
                                }
                            },
                            onClick = { effortAnchor.open { effortMenuExpanded = true } },
                            enabled = titleSettings.enabled,
                            dark = dark,
                        )
                    } else {
                        Item(
                            title = {
                                Text(
                                    text = effortTitle,
                                    kind = CouiTextKind.ItemTitle,
                                    color = etaColors.disabledOnSurface,
                                )
                            },
                            summary = {
                                EtaItemSummary(
                                    text = unsupportedSummary,
                                    color = etaColors.disabledOnSurface,
                                )
                            },
                            enabled = false,
                            dark = dark,
                        )
                    }
                }
                Footer(
                    text = noteText,
                    color = etaColors.onSurfaceVariantSummary,
                )
            }
        }
    }

    EtaMenu(
        expanded = modelMenuExpanded && titleSettings.enabled,
        onDismissRequest = { modelMenuExpanded = false },
        items = modelMenuItems,
        onItemClick = { item ->
            modelMenuExpanded = false
            onSelectModel(item.value)
        },
        anchor = modelAnchor,
        headerText = modelTitle,
    )
    if (effortOptions.size > 1) {
        EtaMenu(
            expanded = effortMenuExpanded && titleSettings.enabled,
            onDismissRequest = { effortMenuExpanded = false },
            items = effortMenuItems,
            onItemClick = { item ->
                effortMenuExpanded = false
                onEffortChange(item.value)
            },
            anchor = effortAnchor,
            headerText = effortTitle,
        )
    }
}
