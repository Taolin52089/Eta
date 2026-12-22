package io.github.qilaiwing.eta.ui.components.chat.dock.library

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.terminal.files.FileActivityPayload
import io.github.qilaiwing.eta.ui.components.ChoiceChip
import io.github.qilaiwing.eta.ui.components.ListEmptyState
import io.github.qilaiwing.eta.ui.components.LocalChatImagePreviewer
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.chat.rememberChatImageBitmap
import io.github.qilaiwing.eta.ui.components.chat.shortPathTail
import io.github.qilaiwing.eta.ui.model.AgentChatMessageUi
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Document
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Error2
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.FolderFill
import top.yukonga.miuix.kmp.icon.symbol.Forward
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Play
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.SearchBoxClear
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.Waiting
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 会话底栏「资源库」面板正文。
 *
 * 宿主负责玻璃面板外壳、标题、关闭、上滑全屏与下滑收起手势；这里只输出有界高度内的正文，
 * 因此 `modifier` 会被原样接收，调用方必须给出有界高度（例如 `Modifier.weight(1f)` 或固定高度）。
 * 键盘避让由外壳（`DockPanelScaffold` 的 `GlassBottomSheet`）统一处理，面板内不重复消费 IME insets。
 * 分享/另存/外部打开只对受管生成图、Eta 工作区与公共共享存储开放；其他私有路径不参与外发。
 *
 * @param conversationKey 会话标识；搜索词、筛选、展开项和滚动位置都按会话隔离。
 * @param messages 当前会话的消息时间线。建议宿主用
 *   `AgentConversationStore.loadAllMessages(context, conversationKey)` 取全量消息，
 *   退化为 `AgentChatUiState.messages` 时只能看到当前已加载窗口内的产出。
 * @param onReferenceResource 把资源重新引用到当前输入框：图片给 [LibraryReference.Image]，
 *   其他文件给 [LibraryReference.File]。
 * @param onJumpToMessage 跳回产出该资源的工具消息；参数是稳定的消息 id
 *   （`ToolActivityMessageUi.id`，持久化在 `conversation_messages.id`）。
 * @param conversationLoaded 会话是否已载入；未载入时显示加载态而不是“没有产出”。
 * @param errorMessage 宿主读取会话失败时的说明；仅在没有任何已投影资源时占满面板。
 * @param onRefresh 重新读取会话（错误态的重试按钮）。
 * @param onPreviewImage 可选的全屏图片预览入口。默认使用聊天页已有的
 *   `LocalChatImagePreviewer`；若底栏外壳是独立窗口、预览层会被面板遮挡，宿主可改接自己的
 *   预览宿主（参数为可预览图片路径列表与起始下标）。
 */
@Composable
internal fun LibraryDockContent(
    conversationKey: String,
    messages: List<AgentChatMessageUi>,
    onReferenceResource: (LibraryReference) -> Unit,
    onJumpToMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
    conversationLoaded: Boolean = true,
    errorMessage: String? = null,
    onRefresh: (() -> Unit)? = null,
    onPreviewImage: ((images: List<String>, initialIndex: Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val appResources = LocalResources.current
    val scope = rememberCoroutineScope()
    val previewer = LocalChatImagePreviewer.current
    val activeConversationKey by rememberUpdatedState(conversationKey)

    val resources = remember(conversationKey, messages) {
        LibraryResourceProjection.collect(messages)
    }
    val resourceIds = remember(resources) { resources.map(LibraryResource::id) }

    // 搜索词与筛选都按会话隔离；切换会话后回到“全部 + 空搜索”，不继承上一会话的浏览状态。
    var query by rememberSaveable(conversationKey) { mutableStateOf("") }
    var categoryName by rememberSaveable(conversationKey) { mutableStateOf(LibraryCategory.All.name) }
    var fileStates by remember(conversationKey) {
        mutableStateOf<Map<String, LibraryFileState>>(emptyMap())
    }
    var inspectionTick by remember(conversationKey) { mutableIntStateOf(0) }
    var expandedId by remember(conversationKey) { mutableStateOf<String?>(null) }
    var busyId by remember(conversationKey) { mutableStateOf<String?>(null) }

    // 只对投影里出现过的具体路径做 stat，不遍历目录；路径集合不变时不重复检查。
    LaunchedEffect(conversationKey, resourceIds, inspectionTick) {
        if (resourceIds.isEmpty()) {
            fileStates = emptyMap()
            return@LaunchedEffect
        }
        fileStates = emptyMap()
        fileStates = LibraryArtifactFiles.inspect(context, resources)
    }

    val category = LibraryCategory.fromName(categoryName)
    val visible = remember(resources, categoryName, query) {
        resources.filterLibrary(category, query)
    }
    val stateOf: (LibraryResource) -> LibraryFileState = { resource ->
        fileStates[resource.id] ?: LibraryFileState.Checking
    }
    val previewable = remember(visible, fileStates) {
        visible.filter { resource ->
            resource.kind == LibraryResourceKind.Image &&
                (fileStates[resource.id] ?: LibraryFileState.Checking).isUsable()
        }
    }
    val previewIndexById = remember(previewable) {
        previewable.withIndex().associate { (index, resource) -> resource.id to index }
    }
    val imageBounds = remember(conversationKey) { mutableStateMapOf<String, Rect>() }
    val previewGroupKey = remember(conversationKey) { "library:$conversationKey" }
    val unreadable = fileStates.values.any { it is LibraryFileState.Unreadable }
    val listState = rememberSaveable(conversationKey, saver = LazyListState.Saver) {
        LazyListState()
    }

    LaunchedEffect(categoryName, query) {
        if (listState.firstVisibleItemIndex > 0) {
            listState.scrollToItem(0)
        }
    }

    val toast: (Int) -> Unit = { messageRes ->
        Toast.makeText(context, appResources.getString(messageRes), Toast.LENGTH_SHORT).show()
    }

    fun launchFileAction(
        resource: LibraryResource,
        failureRes: Int,
        successRes: Int? = null,
        action: suspend () -> Result<Unit>,
    ) {
        if (busyId != null) return
        busyId = resource.id
        val ownerKey = conversationKey
        scope.launch {
            val result = runCatching { action() }.getOrElse { Result.failure(it) }
            // 会话已切换：丢弃旧会话的收尾提示，避免反馈落到新会话面板上。
            if (activeConversationKey != ownerKey) return@launch
            busyId = null
            if (result.isSuccess) {
                successRes?.let(toast)
            } else {
                toast(failureRes)
            }
        }
    }

    val openPreview: (LibraryResource) -> Unit = { resource ->
        val index = previewable.indexOfFirst { it.id == resource.id }
        if (index >= 0) {
            val images = previewable.map { it.absolutePath }
            if (onPreviewImage != null) {
                onPreviewImage.invoke(images, index)
            } else if (previewer != null) {
                previewer.open(
                    images = images,
                    initialIndex = index,
                    groupKey = previewGroupKey,
                    sourceBoundsProvider = { page ->
                        previewable.getOrNull(page)?.let { imageBounds[it.id] }
                    },
                    sourceCornerRadius = 14.dp,
                )
            }
        }
    }
    val previewAvailable = onPreviewImage != null || previewer != null

    Column(modifier = modifier.fillMaxWidth()) {
        when {
            errorMessage != null && resources.isEmpty() -> {
                val refresh = onRefresh
                val retryAction: (@Composable () -> Unit)? = if (refresh == null) {
                    null
                } else {
                    {
                        ChoiceChip(
                            text = stringResource(R.string.dock_library_retry),
                            selected = false,
                            onClick = refresh,
                        )
                    }
                }
                LibraryEmptySlot(
                    title = stringResource(R.string.dock_library_error_title),
                    summary = errorMessage,
                    icon = MiuixIcons.Symbol.Error2,
                    modifier = Modifier.weight(1f),
                    action = retryAction,
                )
            }

            !conversationLoaded -> LibraryEmptySlot(
                title = stringResource(R.string.dock_library_loading_title),
                summary = stringResource(R.string.dock_library_loading_summary),
                icon = MiuixIcons.Symbol.Waiting,
                modifier = Modifier.weight(1f),
            )

            resources.isEmpty() -> LibraryEmptySlot(
                title = stringResource(R.string.dock_library_empty_title),
                summary = stringResource(R.string.dock_library_empty_summary),
                icon = MiuixIcons.Symbol.FolderFill,
                modifier = Modifier.weight(1f),
            )

            else -> {
                LibraryHeader(
                    query = query,
                    onQueryChange = { query = it },
                    category = category,
                    resources = resources,
                    visibleCount = visible.size,
                    unreadable = unreadable,
                    onCategorySelected = { categoryName = it.name },
                    onRefresh = { inspectionTick += 1 },
                )
                if (visible.isEmpty()) {
                    val searching = query.isNotBlank()
                    val showAllAction: (@Composable () -> Unit)? =
                        if (!searching && category != LibraryCategory.All) {
                            {
                                ChoiceChip(
                                    text = stringResource(R.string.dock_library_show_all),
                                    selected = false,
                                    onClick = { categoryName = LibraryCategory.All.name },
                                )
                            }
                        } else {
                            null
                        }
                    LibraryEmptySlot(
                        title = stringResource(
                            if (searching) {
                                R.string.dock_library_empty_search_title
                            } else {
                                R.string.dock_library_empty_category_title
                            },
                        ),
                        summary = if (searching) {
                            stringResource(R.string.dock_library_empty_search_summary)
                        } else {
                            null
                        },
                        icon = MiuixIcons.Symbol.FolderFill,
                        modifier = Modifier.weight(1f),
                        action = showAllAction,
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = 4.dp,
                            bottom = 16.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = visible,
                            key = { it.id },
                            contentType = { it.kind.name },
                        ) { resource ->
                            val state = stateOf(resource)
                            val previewIndex = previewIndexById[resource.id] ?: -1
                            val usable = state.isUsable()
                            val canPreview = resource.kind == LibraryResourceKind.Image &&
                                usable && previewIndex >= 0 && previewAvailable
                            val canOpen = usable && state.isExportable() && !canPreview
                            LibraryResourceRow(
                                resource = resource,
                                state = state,
                                expanded = expandedId == resource.id,
                                busy = busyId == resource.id,
                                previewIndex = previewIndex,
                                previewGroupKey = previewGroupKey,
                                previewAvailable = previewAvailable,
                                onBoundsChanged = { rect -> imageBounds[resource.id] = rect },
                                onToggleExpanded = {
                                    expandedId = if (expandedId == resource.id) null else resource.id
                                },
                                onPrimary = {
                                    when {
                                        canPreview -> openPreview(resource)
                                        canOpen -> launchFileAction(
                                            resource = resource,
                                            failureRes = R.string.dock_library_open_failed,
                                        ) {
                                            LibraryArtifactFiles.open(context, resource)
                                        }

                                        else -> onJumpToMessage(resource.messageId)
                                    }
                                },
                                onPreview = { openPreview(resource) },
                                onOpen = {
                                    launchFileAction(
                                        resource = resource,
                                        failureRes = R.string.dock_library_open_failed,
                                    ) {
                                        LibraryArtifactFiles.open(context, resource)
                                    }
                                },
                                onShare = {
                                    launchFileAction(
                                        resource = resource,
                                        failureRes = R.string.dock_library_share_failed,
                                    ) {
                                        LibraryArtifactFiles.share(context, resource)
                                    }
                                },
                                onSave = {
                                    launchFileAction(
                                        resource = resource,
                                        failureRes = R.string.dock_library_save_failed,
                                        successRes = if (resource.kind == LibraryResourceKind.Image) {
                                            R.string.dock_library_saved_gallery
                                        } else {
                                            R.string.dock_library_saved_downloads
                                        },
                                    ) {
                                        LibraryArtifactFiles.saveToDevice(context, resource).map { }
                                    }
                                },
                                onReference = { onReferenceResource(resource.toReference()) },
                                onJump = { onJumpToMessage(resource.messageId) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryHeader(
    query: String,
    onQueryChange: (String) -> Unit,
    category: LibraryCategory,
    resources: List<LibraryResource>,
    visibleCount: Int,
    unreadable: Boolean,
    onCategorySelected: (LibraryCategory) -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    Column(modifier = Modifier.fillMaxWidth()) {
        InputField(
            query = query,
            onQueryChange = onQueryChange,
            onSearch = {
                keyboard?.hide()
                focusManager.clearFocus()
            },
            expanded = false,
            onExpandedChange = {},
            label = stringResource(R.string.dock_library_search_label),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            trailingIcon = {
                if (query.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { onQueryChange("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.SearchBoxClear),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = colors.onSurfaceVariantActions,
                        )
                    }
                }
            },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(items = LibraryCategory.entries, key = { it.name }) { entry ->
                val count = resources.countFor(entry)
                ChoiceChip(
                    text = "${stringResource(entry.labelRes())} $count",
                    selected = entry == category,
                    enabled = entry == LibraryCategory.All || count > 0,
                    onClick = { onCategorySelected(entry) },
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.dock_library_summary, visibleCount),
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceVariantSummary,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onRefresh,
                minWidth = 32.dp,
                minHeight = 32.dp,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Refresh),
                    contentDescription = stringResource(R.string.dock_library_refresh_desc),
                    modifier = Modifier.size(16.dp),
                    tint = colors.onSurfaceVariantSummary,
                )
            }
        }
        if (unreadable) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Error2),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = StatusError,
                )
                Text(
                    text = stringResource(R.string.dock_library_unreadable_summary),
                    style = MiuixTheme.textStyles.footnote1,
                    color = StatusError,
                )
            }
        }
    }
}

@Composable
private fun LibraryEmptySlot(
    title: String,
    summary: String?,
    icon: VariableSymbol,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        ListEmptyState(
            title = title,
            summary = summary,
            icon = icon,
            action = action,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LibraryResourceRow(
    resource: LibraryResource,
    state: LibraryFileState,
    expanded: Boolean,
    busy: Boolean,
    previewIndex: Int,
    previewGroupKey: String,
    previewAvailable: Boolean,
    onBoundsChanged: (Rect) -> Unit,
    onToggleExpanded: () -> Unit,
    onPrimary: () -> Unit,
    onPreview: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onReference: () -> Unit,
    onJump: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val usable = state.isUsable()
    val canPreview = resource.kind == LibraryResourceKind.Image &&
        usable && previewIndex >= 0 && previewAvailable
    val canOpen = usable && state.isExportable() && !canPreview
    val primaryLabel = stringResource(
        when {
            canPreview -> R.string.dock_library_action_preview
            canOpen -> R.string.dock_library_action_open
            else -> R.string.dock_library_action_jump
        },
    )
    val moreDescription = stringResource(R.string.dock_library_more_actions)
    val titleColor = colors.onSurface
    val summaryColor = colors.onSurfaceVariantSummary
    val stateColor = when (state) {
        LibraryFileState.Missing, LibraryFileState.Unreadable -> StatusError
        else -> summaryColor
    }
    val kindLabel = stringResource(resource.kind.labelRes())
    val sizeLabel = ((state as? LibraryFileState.Available)?.sizeBytes ?: resource.sizeBytes)
        ?.takeIf { it > 0L }
        ?.let { FileActivityPayload.formatByteSize(it) }
    val parentPath = resource.absolutePath.substringBeforeLast('/', "")
    val locationLabel = if (parentPath.isNotBlank()) shortPathTail(parentPath, maxSegments = 2) else ""
    val stateLabel = when {
        state is LibraryFileState.Missing -> stringResource(R.string.dock_library_state_missing)
        state is LibraryFileState.Remote -> stringResource(R.string.dock_library_state_remote)
        state is LibraryFileState.Unreadable -> stringResource(R.string.dock_library_state_unreadable)
        state is LibraryFileState.Available && !state.exportable ->
            stringResource(R.string.dock_library_state_private)

        else -> null
    }
    val detail = when {
        state is LibraryFileState.Missing -> stringResource(R.string.dock_library_missing_summary)
        state is LibraryFileState.Remote -> stringResource(R.string.dock_library_remote_summary)
        state is LibraryFileState.Available && !state.exportable ->
            stringResource(R.string.dock_library_private_summary)

        else -> resource.prompt.takeIf {
            resource.kind == LibraryResourceKind.Image && it.isNotBlank()
        }
    }
    val meta = buildList {
        add(kindLabel)
        sizeLabel?.let(::add)
        if (locationLabel.isNotBlank()) add(locationLabel)
        if (resource.occurrences > 1) {
            add(stringResource(R.string.dock_library_occurrences, resource.occurrences))
        }
        stateLabel?.let(::add)
    }.joinToString(" · ")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleSurface(color = colors.surfaceContainerHigh, cornerRadius = 18.dp)
            .squircleBorder(
                width = 0.5.dp,
                color = colors.outline.copy(alpha = 0.35f),
                cornerRadius = 18.dp,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    role = Role.Button,
                    onClickLabel = primaryLabel,
                    onClick = onPrimary,
                )
                .padding(start = 10.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LibraryThumbnail(
                resource = resource,
                state = state,
                previewIndex = previewIndex,
                previewGroupKey = previewGroupKey,
                onBoundsChanged = onBoundsChanged,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = resource.displayName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta,
                    fontSize = 11.sp,
                    color = stateColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (detail != null) {
                    Text(
                        text = detail,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = summaryColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onToggleExpanded,
                minWidth = 36.dp,
                minHeight = 36.dp,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.More),
                    contentDescription = moreDescription,
                    modifier = Modifier.size(18.dp),
                    tint = colors.onSurfaceVariantActions,
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (canPreview) {
                    LibraryActionChip(
                        icon = MiuixIcons.Symbol.Image,
                        label = stringResource(R.string.dock_library_action_preview),
                        enabled = !busy,
                        onClick = onPreview,
                    )
                }
                if (canOpen) {
                    LibraryActionChip(
                        icon = if (resource.kind == LibraryResourceKind.AudioVideo) {
                            MiuixIcons.Symbol.Play
                        } else {
                            MiuixIcons.Symbol.Forward
                        },
                        label = stringResource(R.string.dock_library_action_open),
                        enabled = !busy,
                        onClick = onOpen,
                    )
                }
                LibraryActionChip(
                    icon = MiuixIcons.Symbol.Add,
                    label = stringResource(R.string.dock_library_action_reference),
                    enabled = usable && !busy,
                    onClick = onReference,
                )
                LibraryActionChip(
                    icon = MiuixIcons.Symbol.Share,
                    label = stringResource(R.string.dock_library_action_share),
                    enabled = state.isExportable() && !busy,
                    onClick = onShare,
                )
                LibraryActionChip(
                    icon = MiuixIcons.Symbol.Download,
                    label = stringResource(R.string.dock_library_action_save),
                    enabled = state.isExportable() && !busy,
                    onClick = onSave,
                )
                LibraryActionChip(
                    icon = MiuixIcons.Symbol.Messages,
                    label = stringResource(R.string.dock_library_action_jump),
                    enabled = true,
                    onClick = onJump,
                )
            }
        }
    }
}

@Composable
private fun LibraryThumbnail(
    resource: LibraryResource,
    state: LibraryFileState,
    previewIndex: Int,
    previewGroupKey: String,
    onBoundsChanged: (Rect) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val previewer = LocalChatImagePreviewer.current
    val bitmap = if (
        resource.kind == LibraryResourceKind.Image &&
        state !is LibraryFileState.Missing &&
        state !is LibraryFileState.Remote
    ) {
        rememberChatImageBitmap(source = resource.absolutePath, maxDimensionPx = 320)
    } else {
        null
    }
    Box(
        modifier = Modifier
            .size(54.dp)
            .then(
                if (resource.kind == LibraryResourceKind.Image) {
                    Modifier.onGloballyPositioned { coords ->
                        if (coords.isAttached) onBoundsChanged(coords.boundsInWindow())
                    }
                } else {
                    Modifier
                },
            )
            .graphicsLayer {
                alpha = if (previewer?.isPresenting(previewGroupKey, previewIndex) == true) 0f else 1f
            }
            .squircleSurface(color = colors.surface, cornerRadius = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            bitmap != null -> Image(
                bitmap = bitmap,
                contentDescription = stringResource(
                    R.string.dock_library_thumbnail_desc,
                    resource.displayName,
                ),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            resource.kind == LibraryResourceKind.Image &&
                (state is LibraryFileState.Missing || state is LibraryFileState.Unreadable) -> Icon(
                painter = rememberSymbolPainter(MiuixIcons.Symbol.Error2),
                contentDescription = stringResource(R.string.dock_library_state_missing),
                modifier = Modifier.size(20.dp),
                tint = StatusError,
            )

            else -> Icon(
                painter = rememberSymbolPainter(resource.kind.icon()),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = colors.primary.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
private fun LibraryActionChip(
    icon: VariableSymbol,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.onSurface.copy(alpha = if (enabled) 0.07f else 0.04f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = rememberSymbolPainter(icon),
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = if (enabled) colors.primary.copy(alpha = 0.9f) else colors.onSurfaceVariantSummary.copy(alpha = 0.4f),
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled) colors.onSurface.copy(alpha = 0.88f) else colors.onSurfaceVariantSummary.copy(alpha = 0.4f),
        )
    }
}

private fun LibraryResourceKind.icon(): VariableSymbol = when (this) {
    LibraryResourceKind.Document -> MiuixIcons.Symbol.Document
    LibraryResourceKind.Image -> MiuixIcons.Symbol.Image
    LibraryResourceKind.AudioVideo -> MiuixIcons.Symbol.Music1
    LibraryResourceKind.Other -> MiuixIcons.Symbol.File
}
