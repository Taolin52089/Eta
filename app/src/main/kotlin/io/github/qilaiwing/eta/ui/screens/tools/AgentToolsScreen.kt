package io.github.qilaiwing.eta.ui.screens.tools

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.config.Prefs
import io.github.qilaiwing.eta.ui.components.PageBottomSpacer
import io.github.qilaiwing.eta.ui.components.PageScaffold
import io.github.qilaiwing.eta.ui.coui.EtaDivider
import io.github.qilaiwing.eta.ui.coui.EtaNavItem
import io.github.qilaiwing.eta.ui.coui.EtaSegmentedControl
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.layout.MaxPageContentWidth
import io.github.qilaiwing.eta.ui.layout.horizontalCutoutPadding
import io.github.qilaiwing.eta.ui.model.AgentToolsAction
import io.github.qilaiwing.eta.ui.model.AgentToolsUiState
import io.github.qilaiwing.eta.ui.model.ToolGroupUi
import io.github.qilaiwing.eta.ui.model.projectToolGroups
import io.github.qilaiwing.eta.ui.state.rememberDeviceCapabilities
import kotlinx.coroutines.launch

private const val ALL_GROUP_FILTER = "__all__"

@Composable
fun AgentToolsScreen(
    state: AgentToolsUiState,
    onAction: (AgentToolsAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    remember(context.applicationContext) {
        Prefs.initLocal(context)
        true
    }
    val localPrefs = remember { Prefs.localAgentPreferences() }
    var disabledTools by remember { mutableStateOf(Prefs.disabledTools(localPrefs)) }
    DisposableEffect(localPrefs) {
        val target = localPrefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (key == Prefs.Keys.AGENT_DISABLED_TOOLS_JSON) {
                disabledTools = Prefs.disabledTools(changed)
            }
        }
        target.registerOnSharedPreferenceChangeListener(listener)
        onDispose { target.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val setToolEnabled: (String, Boolean) -> Unit = { toolId, enabled ->
        disabledTools = Prefs.applyToolToggle(disabledTools, listOf(toolId), enabled)
        Prefs.setToolEnabled(toolId, enabled, EtaApp.serviceInstance)
    }

    val setGroupEnabled: (Collection<String>, Boolean) -> Unit = { toolIds, enabled ->
        disabledTools = Prefs.applyToolToggle(disabledTools, toolIds, enabled)
        Prefs.setToolsEnabled(toolIds, enabled, EtaApp.serviceInstance)
    }

    val capabilities = rememberDeviceCapabilities()
    var showAll by rememberSaveable { mutableStateOf(false) }
    var selectedGroupId by rememberSaveable { mutableStateOf(ALL_GROUP_FILTER) }
    val currentListState = rememberLazyListState()
    val allListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = if (showAll) 1 else 0, pageCount = { 2 })
    val currentPage by remember { derivedStateOf { pagerState.currentPage } }
    val activeListState = if (currentPage == 1) allListState else currentListState
    val currentScrollBehavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(scrollState = currentListState)
    val allScrollBehavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(scrollState = allListState)
    val scrollBehavior = if (currentPage == 1) allScrollBehavior else currentScrollBehavior
    PageScaffold(
        title = stringResource(R.string.ui_tool_ability_9f0f80),
        onBack = { onAction(AgentToolsAction.NavigateBack) },
        modifier = modifier,
        scrollBehavior = scrollBehavior,
        topBarBottomContent = {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                EtaSegmentedControl(
                    labels = listOf(
                        stringResource(R.string.capability_current_device),
                        stringResource(R.string.capability_all),
                    ),
                    selectedIndex = pagerState.targetPage,
                    onSelected = { index ->
                        showAll = index == 1
                        coroutineScope.launch { pagerState.animateScrollToPage(index) }
                    },
                    modifier = Modifier
                        .widthIn(max = MaxPageContentWidth)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 6.dp, bottom = 12.dp),
                )
            }
        },
    ) { innerPadding, activeScrollBehavior, sidePadding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = false,
            beyondViewportPageCount = 1,
            key = { it },
        ) { page ->
            val pageShowAll = page == 1
            val pageListState = if (pageShowAll) allListState else currentListState
            val pageVisibleGroups = projectToolGroups(
                state.groups,
                pageShowAll,
                capabilities.root.isGranted,
                capabilities.tools.colorOs,
            )
            val pageFilterId = if (selectedGroupId == ALL_GROUP_FILTER || pageVisibleGroups.any { it.id == selectedGroupId }) {
                selectedGroupId
            } else {
                ALL_GROUP_FILTER
            }
            val pageDisplayedGroups = if (pageFilterId == ALL_GROUP_FILTER) {
                pageVisibleGroups
            } else {
                pageVisibleGroups.filter { it.id == pageFilterId }
            }
            val overscrollEffect = rememberCouiOverscrollEffect()
            LazyColumn(
                state = pageListState,
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalCutoutPadding()
                    .nestedScroll(activeScrollBehavior.nestedScrollConnection),
                contentPadding = PaddingValues(
                    start = sidePadding,
                    top = innerPadding.calculateTopPadding(),
                    end = sidePadding,
                ),
                overscrollEffect = overscrollEffect,
            ) {
                item(key = "category-filter") {
                    ToolCategoryFilterStrip(
                        groups = pageVisibleGroups,
                        disabledTools = disabledTools,
                        selectedGroupId = pageFilterId,
                        onSelectGroup = { selectedGroupId = it },
                    )
                }
                if (pageFilterId == ALL_GROUP_FILTER) {
                    item(key = "capability-discovery") {
                        EtaSettingsGroup {
                            EtaNavItem(
                                title = stringResource(R.string.capability_enhancements),
                                summary = stringResource(R.string.capability_enhancements_summary),
                                onClick = { onAction(AgentToolsAction.OpenEnhancements) },
                            )
                        }
                    }
                }
                pageDisplayedGroups.forEach { group ->
                    val enabledCount = group.tools.count { Prefs.isToolEnabledInSet(it.id, disabledTools) }
                    val allEnabled = enabledCount == group.tools.size
                    item(key = "${group.id}-group") {
                        EtaSettingsGroup(
                            title = "${group.title} · $enabledCount/${group.tools.size}",
                            headerActions = {
                                GroupBatchTogglePill(
                                    allEnabled = allEnabled,
                                    onToggleAll = {
                                        setGroupEnabled(group.tools.map { it.id }, !allEnabled)
                                    },
                                )
                            },
                        ) {
                            group.tools.forEachIndexed { index, tool ->
                                if (index > 0) EtaDivider()
                                key(tool.id) {
                                    ToolSwitchRow(
                                        tool = tool,
                                        checked = Prefs.isToolEnabledInSet(tool.id, disabledTools),
                                        onCheckedChange = { enabled -> setToolEnabled(tool.id, enabled) },
                                        rootGranted = capabilities.root.isGranted,
                                        capabilities = capabilities.tools,
                                        onAction = onAction,
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "bottom_spacer") {
                    PageBottomSpacer()
                }
            }
        }
    }
}

@Composable
private fun ToolCategoryFilterStrip(
    groups: List<ToolGroupUi>,
    disabledTools: Set<String>,
    selectedGroupId: String,
    onSelectGroup: (String) -> Unit,
) {
    val totalCount = groups.sumOf { it.tools.size }
    val totalEnabled = groups.sumOf { group ->
        group.tools.count { Prefs.isToolEnabledInSet(it.id, disabledTools) }
    }
    val allLabel = stringResource(R.string.ui_misc_filter_all)
    val chips = remember(groups, totalEnabled, totalCount, disabledTools, allLabel) {
        buildList {
            add(ALL_GROUP_FILTER to "$allLabel $totalEnabled/$totalCount")
            groups.forEach { group ->
                val enabled = group.tools.count { Prefs.isToolEnabledInSet(it.id, disabledTools) }
                add(group.id to "${group.title} $enabled/${group.tools.size}")
            }
        }
    }

    val colors = EtaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        chips.forEach { (key, label) ->
            val selected = key == selectedGroupId
            val bg = if (selected) colors.primary else colors.surfaceContainer
            val fg = if (selected) colors.onPrimary else colors.onSurfaceVariantSummary
            val source = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .heightIn(min = 32.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(bg)
                    .then(
                        if (selected) {
                            Modifier
                        } else {
                            Modifier.border(
                                width = 0.5.dp,
                                color = colors.outline.copy(alpha = 0.28f),
                                shape = RoundedCornerShape(18.dp),
                            )
                        },
                    )
                    .selectable(
                        selected = selected,
                        interactionSource = source,
                        indication = null,
                        enabled = true,
                        role = Role.Tab,
                        onClick = { onSelectGroup(key) },
                    )
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    kind = CouiTextKind.ItemValue,
                    color = fg,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun GroupBatchTogglePill(
    allEnabled: Boolean,
    onToggleAll: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val label = stringResource(if (allEnabled) R.string.ui_misc_disable_all else R.string.ui_misc_enable_all)
    val colors = EtaTheme.colors
    val textColor = when {
        !enabled -> colors.disabledOnSecondaryVariant
        allEnabled -> colors.onSurfaceVariantSummary
        else -> colors.primary
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onToggleAll,
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            kind = CouiTextKind.ItemValue,
            color = textColor,
            maxLines = 1,
        )
    }
}
