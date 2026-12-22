package io.github.qilaiwing.eta.ui.components.chat.dock.skills

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.skill.SkillIndexEntry
import io.github.qilaiwing.eta.agent.skill.SkillRuntime
import io.github.qilaiwing.eta.ui.components.ChoiceChip
import io.github.qilaiwing.eta.ui.components.ListEmptyState
import io.github.qilaiwing.eta.ui.components.PreferenceGroupItem
import io.github.qilaiwing.eta.ui.components.glassOverlayFieldBackgroundColor
import io.github.qilaiwing.eta.ui.model.AgentSkillsUiState
import io.github.qilaiwing.eta.ui.model.SkillItemUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ai
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Error2
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.GlobalVpn
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Rocket
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 当前会话的技能快捷箱正文。
 *
 * 只负责有界高度内的内容：搜索、收藏、最近使用、快捷工具和技能管理入口。
 * 面板外壳、标题、关闭、手势和导航由集成人提供，这里不包弹窗、不采样页面背景。
 *
 * @param skills 现有技能管理状态（[io.github.qilaiwing.eta.ui.model.AgentSkillsUiState.skills]）。
 *   已安装、已停用和已移除的内置占位都需要传入；本组件据此决定能否插入。
 * @param conversationKey 会话标识；搜索词、筛选和滚动位置按会话隔离。
 * @param onInsertText 将可继续编辑的文本追加到当前输入框。宿主通常直接接
 *   [io.github.qilaiwing.eta.ui.components.chat.dock.DockPanelActions.insertIntoDraft]；输入器会在本地
 *   草稿末尾插入并聚焦，不会自动发送。
 * @param onOpenSkillManagement 打开原技能管理页。
 * @param isLoading 技能索引是否仍在读取；只有列表为空时才展示整页加载态。
 * @param errorMessage 读取失败时的说明；非空时展示错误态，若有 [onRefresh] 则提供重试。
 * @param onRefresh 重新读取技能索引。
 */
@Composable
internal fun SkillsDockContent(
    skills: List<SkillItemUi>,
    conversationKey: String?,
    onInsertText: (String) -> Unit,
    onOpenSkillManagement: () -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    errorMessage: String? = null,
    onRefresh: (() -> Unit)? = null,
) {
    SkillsDockBody(
        skills = skills,
        conversationKey = conversationKey,
        isLoading = isLoading,
        errorMessage = errorMessage,
        onRefresh = onRefresh,
        autoRefreshOnOpen = onRefresh != null,
        onInsertText = onInsertText,
        onOpenSkillManagement = onOpenSkillManagement,
        modifier = modifier,
    )
}

/**
 * 直接接现有 [AgentSkillsUiState] 的便捷入口：把列表、加载态和错误提示一次传进来。
 * 宿主已经持有 AgentSkillsStore 时优先用这个重载。
 *
 * @param onRefresh 重新读取技能索引；面板每次打开都会调用，确保新装/移除的技能及时出现。
 */
@Composable
internal fun SkillsDockContent(
    state: AgentSkillsUiState,
    conversationKey: String?,
    onInsertText: (String) -> Unit,
    onOpenSkillManagement: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SkillsDockContent(
        skills = state.skills,
        conversationKey = conversationKey,
        onInsertText = onInsertText,
        onOpenSkillManagement = onOpenSkillManagement,
        modifier = modifier,
        isLoading = state.isLoading,
        errorMessage = state.notice
            ?.takeIf { it.isError && state.skills.isEmpty() }
            ?.message,
        onRefresh = onRefresh,
    )
}

/**
 * 自加载入口：宿主没有现成技能状态时可直接使用，数据仍来自 [SkillRuntime] 的真实索引。
 * 已接入 AgentSkillsStore 的宿主优先使用上面的显式状态重载，避免重复扫描。
 */
@Composable
internal fun SkillsDockContent(
    conversationKey: String?,
    onInsertText: (String) -> Unit,
    onOpenSkillManagement: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var generation by remember(conversationKey) { mutableIntStateOf(0) }
    var loaded by remember(conversationKey) { mutableStateOf<List<SkillItemUi>?>(null) }
    var loading by remember(conversationKey) { mutableStateOf(true) }
    var failed by remember(conversationKey) { mutableStateOf(false) }

    LaunchedEffect(conversationKey, generation) {
        loading = true
        failed = false
        val result = withContext(Dispatchers.IO) {
            try {
                Result.success(
                    SkillRuntime.createIndexService(context)
                        .listSkillsForManagement(forceRefresh = true)
                        .map { entry -> entry.toSkillItemUi() },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
        }
        loading = false
        result.onSuccess {
            loaded = it
            failed = false
        }.onFailure {
            loaded = null
            failed = true
        }
    }

    SkillsDockBody(
        skills = loaded.orEmpty(),
        conversationKey = conversationKey,
        isLoading = loading,
        errorMessage = if (failed) stringResource(R.string.dock_skills_error_summary) else null,
        onRefresh = { generation++ },
        autoRefreshOnOpen = false,
        onInsertText = onInsertText,
        onOpenSkillManagement = onOpenSkillManagement,
        modifier = modifier,
    )
}

private fun SkillIndexEntry.toSkillItemUi(): SkillItemUi = SkillItemUi(
    id = id,
    name = name,
    description = description,
    source = source,
    enabled = enabled,
    installed = installed,
    capabilities = buildList {
        if (hasScripts) add("scripts")
        if (hasReferences) add("references")
        if (hasAssets) add("assets")
        if (hasEvals) add("evals")
    },
)

@Composable
private fun SkillsDockBody(
    skills: List<SkillItemUi>,
    conversationKey: String?,
    isLoading: Boolean,
    errorMessage: String?,
    onRefresh: (() -> Unit)?,
    autoRefreshOnOpen: Boolean,
    onInsertText: (String) -> Unit,
    onOpenSkillManagement: () -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val preferencesFlow = remember(context) { SkillsDockPreferencesStore.stateFlow(context) }
    val preferences by preferencesFlow.collectAsStateWithLifecycle(
        initialValue = SkillsDockPreferences(),
    )
    var query by rememberSaveable(conversationKey) { mutableStateOf("") }
    var filterName by rememberSaveable(conversationKey) {
        mutableStateOf(SkillsDockFilter.All.name)
    }
    val activeFilter = SkillsDockFilter.entries.firstOrNull { it.name == filterName }
        ?: SkillsDockFilter.All
    val listState = rememberSaveable(conversationKey, saver = LazyListState.Saver) {
        LazyListState()
    }

    // 面板每次打开都请求一次真实索引：首次可避免 AgentSkillsStore 的初始 loading 卡住，
    // 之后也能看到 Agent 新装或移除的技能；失败态交给用户点重试。
    LaunchedEffect(Unit) {
        if (autoRefreshOnOpen && errorMessage == null && (!isLoading || skills.isEmpty())) {
            onRefresh?.invoke()
        }
    }

    LaunchedEffect(query, activeFilter) {
        listState.scrollToItem(0)
    }

    val shortcuts = skillsDockShortcutPresentations()
    val visibleShortcuts = if (activeFilter == SkillsDockFilter.All) {
        shortcuts.filter { presentation ->
            dockTextMatchesQuery(
                "${presentation.title} ${presentation.summary}",
                query,
            )
        }
    } else {
        emptyList()
    }
    val visibleSkills = remember(
        skills,
        preferences.favoriteIds,
        preferences.recentIds,
        activeFilter,
        query,
    ) {
        resolveDockSkills(
            skills = skills,
            favoriteIds = preferences.favoriteIds,
            recentIds = preferences.recentIds,
            filter = activeFilter,
            query = query,
        )
    }
    val emptyState = resolveEmptyState(
        filter = activeFilter,
        query = query,
        hasSkills = visibleSkills.isNotEmpty(),
        hasShortcuts = visibleShortcuts.isNotEmpty(),
    )

    Column(modifier = modifier.fillMaxWidth()) {
        InputField(
            query = query,
            onQueryChange = { query = it },
            onSearch = { keyboard?.hide() },
            expanded = false,
            onExpandedChange = {},
            label = stringResource(R.string.dock_skills_search_hint),
            color = glassOverlayFieldBackgroundColor(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(top = 2.dp, bottom = 6.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SkillsDockFilter.entries.forEach { filter ->
                ChoiceChip(
                    text = stringResource(filter.labelRes()),
                    selected = activeFilter == filter,
                    onClick = {
                        filterName = filter.name
                    },
                )
            }
        }

        when {
            isLoading && skills.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        InfiniteProgressIndicator(size = 24.dp)
                        Text(
                            text = stringResource(R.string.dock_skills_loading),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }

            errorMessage != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    val retryText = stringResource(R.string.dock_skills_retry)
                    val refresh = onRefresh
                    val retryAction: (@Composable () -> Unit)? = if (refresh == null) {
                        null
                    } else {
                        {
                            TextButton(
                                text = retryText,
                                onClick = refresh,
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                    ListEmptyState(
                        title = stringResource(R.string.dock_skills_error_title),
                        summary = errorMessage,
                        icon = MiuixIcons.Symbol.Error2,
                        action = retryAction,
                    )
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(bottom = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    if (visibleShortcuts.isNotEmpty()) {
                        item(key = "shortcuts-header", contentType = "header") {
                            SkillsDockSectionTitle(
                                text = stringResource(R.string.dock_skills_section_shortcuts),
                            )
                        }
                        itemsIndexed(
                            items = visibleShortcuts,
                            key = { _, item -> "shortcut-${item.shortcut.name}" },
                            contentType = { _, _ -> "shortcut" },
                        ) { index, presentation ->
                            PreferenceGroupItem(
                                isFirst = index == 0,
                                isLast = index == visibleShortcuts.lastIndex,
                            ) {
                                if (index > 0) SkillsDockRowDivider()
                                SkillsDockShortcutRow(
                                    presentation = presentation,
                                    onInsert = { onInsertText(presentation.prompt) },
                                )
                            }
                        }
                    }

                    if (activeFilter == SkillsDockFilter.All &&
                        (visibleSkills.isNotEmpty() || emptyState != null)
                    ) {
                        item(key = "skills-header", contentType = "header") {
                            SkillsDockSectionTitle(
                                text = stringResource(R.string.dock_skills_section_skills),
                            )
                        }
                    }

                    itemsIndexed(
                        items = visibleSkills,
                        key = { _, item -> "skill-${item.skill.id}" },
                        contentType = { _, _ -> "skill" },
                    ) { index, item ->
                        val invocationPrompt = stringResource(
                            R.string.dock_skills_invocation_prompt,
                            item.skill.name,
                            item.skill.id,
                        )
                        PreferenceGroupItem(
                            isFirst = index == 0,
                            isLast = index == visibleSkills.lastIndex,
                        ) {
                            if (index > 0) SkillsDockRowDivider()
                            SkillsDockSkillRow(
                                item = item,
                                onInsert = {
                                    onInsertText(invocationPrompt)
                                    SkillsDockPreferencesStore.recordUse(
                                        context,
                                        item.skill.id,
                                    )
                                },
                                onToggleFavorite = {
                                    SkillsDockPreferencesStore.toggleFavorite(
                                        context = context,
                                        skillId = item.skill.id,
                                    )
                                },
                                onOpenManagement = onOpenSkillManagement,
                            )
                        }
                    }

                    if (emptyState != null) {
                        item(key = "empty", contentType = "empty") {
                            SkillsDockEmptyState(
                                state = emptyState,
                                onOpenSkillManagement = onOpenSkillManagement,
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = stringResource(R.string.dock_skills_insert_hint),
            style = MiuixTheme.textStyles.footnote1.copy(fontSize = 11.sp, lineHeight = 15.sp),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
        )
        PreferenceGroupItem(isFirst = true, isLast = true) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onOpenSkillManagement)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .squircleBackground(
                            color = MiuixTheme.colorScheme.surfaceContainerHigh,
                            cornerRadius = 9.dp,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Settings),
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.dock_skills_manage),
                        style = MiuixTheme.textStyles.body1.copy(
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.dock_skills_manage_summary),
                        style = MiuixTheme.textStyles.footnote1.copy(
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        ),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
        }
    }
}

@Composable
private fun SkillsDockRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 54.dp, end = 14.dp),
        thickness = 0.5.dp,
        color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.55f),
    )
}

@Composable
private fun SkillsDockSectionTitle(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1.copy(
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
        ),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 6.dp),
    )
}

@Composable
private fun SkillsDockShortcutRow(
    presentation: SkillsDockShortcutPresentation,
    onInsert: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onInsert)
            .padding(start = 14.dp, end = 12.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .squircleBackground(
                    color = MiuixTheme.colorScheme.surfaceContainerHigh,
                    cornerRadius = 9.dp,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(presentation.shortcut.icon()),
                contentDescription = null,
                modifier = Modifier.size(17.dp),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = presentation.title,
                style = MiuixTheme.textStyles.body1.copy(
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = presentation.summary,
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                ),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
        Icon(
            painter = rememberSymbolPainter(MiuixIcons.Symbol.Edit),
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
        )
    }
}

@Composable
private fun SkillsDockSkillRow(
    item: SkillsDockSkillItem,
    onInsert: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenManagement: () -> Unit,
) {
    val skill = item.skill
    val colors = MiuixTheme.colorScheme
    val enabled = item.callable
    val description = skill.description.trim().ifBlank {
        stringResource(R.string.dock_skills_no_description)
    }
    val unavailableText = when {
        item.removed -> stringResource(R.string.dock_skills_removed_summary)
        item.disabled -> stringResource(R.string.dock_skills_disabled_summary)
        else -> null
    }
    val badgeText = when {
        item.removed -> stringResource(R.string.dock_skills_badge_removed)
        item.disabled -> stringResource(R.string.dock_skills_badge_disabled)
        else -> null
    }
    val onClick = if (enabled) onInsert else onOpenManagement
    val favoriteDescription = stringResource(
        if (item.favorite) R.string.dock_skills_unfavorite_named else R.string.dock_skills_favorite_named,
        skill.name,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                unavailableText?.let { stateDescription = it }
            }
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .squircleBackground(
                    color = colors.surfaceContainerHigh,
                    cornerRadius = 9.dp,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = rememberSymbolPainter(
                    if (skill.source == "builtin") MiuixIcons.Symbol.Rocket else MiuixIcons.Symbol.Ai,
                ),
                contentDescription = null,
                modifier = Modifier.size(17.dp),
                tint = if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSecondaryVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = skill.name,
                    style = MiuixTheme.textStyles.body1.copy(
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = if (enabled) colors.onSurface else colors.disabledOnSecondaryVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (badgeText != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = badgeText,
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                        ),
                        color = if (item.removed) colors.error else colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        modifier = Modifier
                            .squircleSurface(
                                color = colors.onSurface.copy(alpha = 0.07f),
                                cornerRadius = 6.dp,
                            )
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            Text(
                text = description,
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                ),
                color = if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSecondaryVariant,
                maxLines = if (unavailableText == null) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp),
            )
            if (unavailableText != null) {
                Text(
                    text = unavailableText,
                    style = MiuixTheme.textStyles.footnote2.copy(
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    ),
                    color = if (item.removed) colors.error else colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
        IconButton(
            onClick = onToggleFavorite,
            minWidth = 36.dp,
            minHeight = 36.dp,
        ) {
            Icon(
                painter = rememberSymbolPainter(
                    if (item.favorite) MiuixIcons.Symbol.FavoritesFill else MiuixIcons.Symbol.Favorites,
                ),
                contentDescription = favoriteDescription,
                modifier = Modifier.size(18.dp),
                tint = if (item.favorite) colors.primary else colors.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun SkillsDockEmptyState(
    state: SkillsDockEmpty,
    onOpenSkillManagement: () -> Unit,
) {
    val title: String
    val summary: String
    val icon: VariableSymbol
    val action: (@Composable () -> Unit)?
    when (state) {
        SkillsDockEmpty.NoSkills -> {
            title = stringResource(R.string.dock_skills_empty_all_title)
            summary = stringResource(R.string.dock_skills_empty_all_summary)
            icon = MiuixIcons.Symbol.Rocket
            action = {
                TextButton(
                    text = stringResource(R.string.dock_skills_manage),
                    onClick = onOpenSkillManagement,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }

        SkillsDockEmpty.NoFavorites -> {
            title = stringResource(R.string.dock_skills_empty_favorites_title)
            summary = stringResource(R.string.dock_skills_empty_favorites_summary)
            icon = MiuixIcons.Symbol.Favorites
            action = null
        }

        SkillsDockEmpty.NoRecent -> {
            title = stringResource(R.string.dock_skills_empty_recent_title)
            summary = stringResource(R.string.dock_skills_empty_recent_summary)
            icon = MiuixIcons.Symbol.Rocket
            action = null
        }

        SkillsDockEmpty.NoSearch -> {
            title = stringResource(R.string.dock_skills_empty_search_title)
            summary = stringResource(R.string.dock_skills_empty_search_summary)
            icon = MiuixIcons.Symbol.Search
            action = null
        }
    }
    ListEmptyState(
        title = title,
        summary = summary,
        icon = icon,
        action = action,
    )
}

private enum class SkillsDockEmpty {
    NoSkills,
    NoFavorites,
    NoRecent,
    NoSearch,
}

private fun resolveEmptyState(
    filter: SkillsDockFilter,
    query: String,
    hasSkills: Boolean,
    hasShortcuts: Boolean,
): SkillsDockEmpty? = when (filter) {
    SkillsDockFilter.All -> when {
        hasSkills -> null
        query.isNotBlank() && hasShortcuts -> null
        query.isNotBlank() -> SkillsDockEmpty.NoSearch
        else -> SkillsDockEmpty.NoSkills
    }

    SkillsDockFilter.Favorites -> when {
        hasSkills -> null
        query.isBlank() -> SkillsDockEmpty.NoFavorites
        else -> SkillsDockEmpty.NoSearch
    }

    SkillsDockFilter.Recent -> when {
        hasSkills -> null
        query.isBlank() -> SkillsDockEmpty.NoRecent
        else -> SkillsDockEmpty.NoSearch
    }
}

private fun SkillsDockFilter.labelRes(): Int = when (this) {
    SkillsDockFilter.All -> R.string.dock_skills_filter_all
    SkillsDockFilter.Favorites -> R.string.dock_skills_filter_favorites
    SkillsDockFilter.Recent -> R.string.dock_skills_filter_recent
}

private fun SkillsDockShortcut.icon(): VariableSymbol = when (this) {
    SkillsDockShortcut.Image -> MiuixIcons.Symbol.Image
    SkillsDockShortcut.Document -> MiuixIcons.Symbol.Document
    SkillsDockShortcut.Web -> MiuixIcons.Symbol.GlobalVpn
}

@Composable
private fun skillsDockShortcutPresentations(): List<SkillsDockShortcutPresentation> {
    val imageTitle = stringResource(R.string.dock_skills_shortcut_image_title)
    val imageSummary = stringResource(R.string.dock_skills_shortcut_image_summary)
    val imagePrompt = stringResource(R.string.dock_skills_shortcut_image_prompt)
    val documentTitle = stringResource(R.string.dock_skills_shortcut_document_title)
    val documentSummary = stringResource(R.string.dock_skills_shortcut_document_summary)
    val documentPrompt = stringResource(R.string.dock_skills_shortcut_document_prompt)
    val webTitle = stringResource(R.string.dock_skills_shortcut_web_title)
    val webSummary = stringResource(R.string.dock_skills_shortcut_web_summary)
    val webPrompt = stringResource(R.string.dock_skills_shortcut_web_prompt)
    return listOf(
        SkillsDockShortcutPresentation(
            shortcut = SkillsDockShortcut.Image,
            title = imageTitle,
            summary = imageSummary,
            prompt = imagePrompt,
        ),
        SkillsDockShortcutPresentation(
            shortcut = SkillsDockShortcut.Document,
            title = documentTitle,
            summary = documentSummary,
            prompt = documentPrompt,
        ),
        SkillsDockShortcutPresentation(
            shortcut = SkillsDockShortcut.Web,
            title = webTitle,
            summary = webSummary,
            prompt = webPrompt,
        ),
    )
}
