package io.github.qilaiwing.eta.ui.components

import io.github.qilaiwing.eta.ui.coui.EtaHorizontalDivider
import io.github.qilaiwing.eta.ui.coui.EtaIcons

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.itos.coui.textfield.TextField
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.ReasoningEffort
import io.github.qilaiwing.eta.ui.model.AgentModelOptionUi
import io.github.qilaiwing.eta.ui.model.AgentModelPickerUiState
import io.github.qilaiwing.eta.ui.model.filterGroups
import io.github.qilaiwing.eta.ui.model.modelCount
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import io.github.qilaiwing.eta.ui.coui.EtaBottomSheet
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaSlider
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.etaBorder
import io.github.qilaiwing.eta.ui.coui.etaSurface
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 聊天首页顶栏的复合标题与模型切换入口：
 * - 新对话：居中呈现轻盈的模型胶囊 `[ ✦ 模型名 ▾ ]`
 * - 对话进行中：上行会话标题，下行紧凑模型副标题，整块可点切换模型
 * - 角色对话：左侧头像直达角色详情，右侧双行展示会话标题（无标题时回落角色名）与当前模型
 */
@Composable
internal fun AgentTopBarChatHeader(
    conversationTitle: String?,
    character: RoleplayChatUi?,
    state: AgentModelPickerUiState,
    isStreaming: Boolean,
    onModelSelected: (String) -> Unit,
    onOpenCharacter: () -> Unit,
    modifier: Modifier = Modifier,
    reasoningEffort: ReasoningEffort = ReasoningEffort.DEFAULT,
    availableReasoningEfforts: List<ReasoningEffort> = emptyList(),
    onReasoningEffortChange: (ReasoningEffort) -> Unit = {},
) {
    var showPopup by remember { mutableStateOf(false) }
    var showSheet by remember { mutableStateOf(false) }
    var sheetSession by remember { mutableIntStateOf(0) }
    val selected = state.selectedModel
    val enabled = !isStreaming && state.providerGroups.isNotEmpty()
    val canTriggerPicker = enabled && !state.isChanging
    LaunchedEffect(enabled) {
        if (!enabled) {
            showPopup = false
            showSheet = false
        }
    }

    val currentModel = selected?.displayName ?: stringResource(R.string.model_not_selected)
    val switchModelDescription = stringResource(R.string.model_switch_current, currentModel)
    val isDark = EtaTheme.colors.surface.luminance() < 0.5f
    val ink = EtaTheme.colors.onSurface.copy(alpha = 1f)
    val subtitleColor = ink.copy(alpha = if (isDark) 0.56f else 0.52f)
    val chevronColor = ink.copy(alpha = if (isDark) 0.46f else 0.42f)
    val interactionSource = remember { MutableInteractionSource() }

    val triggerModelPicker: () -> Unit = {
        if (canTriggerPicker) {
            if (state.modelCount <= ModelPopupLimit) {
                showPopup = true
            } else {
                sheetSession += 1
                showSheet = true
            }
        }
    }

    Box(modifier = modifier) {
        when {
            character != null -> {
                val avatarInteractionSource = remember { MutableInteractionSource() }
                val avatarBorderColor = if (isDark) {
                    Color.White.copy(alpha = 0.14f)
                } else {
                    Color.Black.copy(alpha = 0.08f)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = avatarInteractionSource,
                                indication = null,
                                role = Role.Button,
                                onClick = onOpenCharacter,
                            )
                            .semantics { contentDescription = character.characterName }
                            .padding(2.dp),
                    ) {
                        CharacterAvatar(
                            name = character.characterName,
                            avatarPath = character.avatarPath,
                            size = 28.dp,
                            shape = CircleShape,
                            borderWidth = 0.5.dp,
                            borderColor = avatarBorderColor,
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                enabled = enabled,
                                role = Role.Button,
                                onClick = triggerModelPicker,
                            )
                            .semantics { contentDescription = switchModelDescription }
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                    ) {
                        val headerTitle = conversationTitle?.takeIf(String::isNotBlank) ?: character.characterName
                        EtaText(
                            text = headerTitle,
                            style = EtaTheme.textStyles.body1.copy(
                                fontSize = 15.5.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = EtaTheme.colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        ModelSubtitleRow(
                            selected = selected,
                            modelName = currentModel,
                            textColor = subtitleColor,
                            chevronColor = chevronColor,
                            showChevron = enabled,
                        )
                    }
                }
            }

            !conversationTitle.isNullOrBlank() -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            enabled = enabled,
                            role = Role.Button,
                            onClick = triggerModelPicker,
                        )
                        .semantics { contentDescription = switchModelDescription }
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    EtaText(
                        text = conversationTitle,
                        style = EtaTheme.textStyles.body1.copy(
                            fontSize = 15.5.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = EtaTheme.colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ModelSubtitleRow(
                        selected = selected,
                        modelName = currentModel,
                        textColor = subtitleColor,
                        chevronColor = chevronColor,
                        showChevron = enabled,
                    )
                }
            }

            else -> {
                Box(
                    modifier = Modifier
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            enabled = enabled,
                            role = Role.Button,
                            onClick = triggerModelPicker,
                        )
                        .semantics { contentDescription = switchModelDescription },
                ) {
                    NewConversationModelPill(
                        selected = selected,
                        modelName = currentModel,
                        chevronColor = chevronColor,
                        showChevron = enabled,
                    )
                }
            }
        }

        val select = rememberConfirmedSelection { modelId ->
            showPopup = false
            if (modelId != null) onModelSelected(modelId)
        }
        val selectedId = select.pending?.let { it.modelId } ?: state.selectedModel?.id

        if (showPopup) {
            ModelPickerPopup(
                state = state,
                selectedId = selectedId,
                reasoningEffort = reasoningEffort,
                availableReasoningEfforts = availableReasoningEfforts,
                reasoningEnabled = !isStreaming,
                onReasoningEffortChange = onReasoningEffortChange,
                onSelect = { modelId -> select(modelId) },
                onDismissRequest = { showPopup = false },
            )
        }

        EtaBottomSheet(
            visible = showSheet,
            onDismissRequest = { showSheet = false },
            title = stringResource(R.string.model_picker_title),
            scrollableContent = false,
        ) {
            key(sheetSession) {
                ModelSheetContent(
                    state = state,
                    reasoningEffort = reasoningEffort,
                    availableReasoningEfforts = availableReasoningEfforts,
                    reasoningEnabled = !isStreaming,
                    onReasoningEffortChange = onReasoningEffortChange,
                    onModelSelected = { modelId ->
                        showSheet = false
                        onModelSelected(modelId)
                    },
                )
            }
        }
    }
}

/** COUI 原生圆角表面的模型选择浮层：锚定触发入口，超出窗口时自动翻转到上方。 */
@Composable
private fun ModelPickerPopup(
    state: AgentModelPickerUiState,
    selectedId: String?,
    reasoningEffort: ReasoningEffort,
    availableReasoningEfforts: List<ReasoningEffort>,
    reasoningEnabled: Boolean,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onSelect: (String) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val density = LocalDensity.current
    val marginPx = with(density) { 8.dp.roundToPx() }
    val gapPx = with(density) { 6.dp.roundToPx() }
    val provider = remember(marginPx, gapPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: androidx.compose.ui.unit.IntRect,
                windowSize: androidx.compose.ui.unit.IntSize,
                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                popupContentSize: androidx.compose.ui.unit.IntSize,
            ): IntOffset {
                val minX = marginPx
                val maxX = (windowSize.width - popupContentSize.width - marginPx).coerceAtLeast(minX)
                val centeredX = anchorBounds.left + (anchorBounds.width - popupContentSize.width) / 2
                val x = centeredX.coerceIn(minX, maxX)
                val maxY = (windowSize.height - popupContentSize.height - marginPx).coerceAtLeast(marginPx)
                val below = anchorBounds.bottom + gapPx
                val above = anchorBounds.top - gapPx - popupContentSize.height
                val y = if (below <= maxY) below.coerceAtLeast(marginPx) else above.coerceIn(marginPx, maxY)
                return IntOffset(x, y)
            }
        }
    }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = ModelPopupWidth, max = 300.dp)
                .heightIn(max = ModelPopupMaxHeight)
                .etaSurface(color = EtaTheme.colors.surfaceContainer, cornerRadius = 18.dp)
                .etaBorder(
                    width = 0.5.dp,
                    color = EtaTheme.colors.outline.copy(alpha = 0.5f),
                    cornerRadius = 18.dp,
                )
                .padding(vertical = 6.dp),
        ) {
            if (availableReasoningEfforts.isNotEmpty()) {
                ReasoningEffortSliderSection(
                    effort = reasoningEffort,
                    availableEfforts = availableReasoningEfforts,
                    onEffortChange = onReasoningEffortChange,
                    enabled = reasoningEnabled,
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .padding(top = 2.dp, bottom = 6.dp),
                )
                EtaHorizontalDivider(
                    modifier = Modifier.padding(
                        horizontal = ModelPopupDividerPaddingHorizontal,
                        vertical = ModelPopupDividerPaddingVertical,
                    ),
                    thickness = ModelPopupDividerThickness,
                )
            }
            // 思考强度固定在上方，模型列表占用剩余高度并独立滚动，避免浮层被裁切。
            ModelPickerPopupContent(
                state = state,
                selectedId = selectedId,
                onSelect = onSelect,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

@Composable
private fun ModelPopupItem(
    model: AgentModelOptionUi,
    summary: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedColor = EtaTheme.colors.onSurface.copy(alpha = 0.06f)
    val pressFill by animateColorAsState(
        targetValue = if (pressed) pressedColor else Color.Transparent,
        animationSpec = if (pressed) snap() else tween(durationMillis = 150),
        label = "glassModelPopupItemPress",
    )
    val selectedColor = EtaTheme.colors.primary
    val textColor = if (selected) selectedColor else EtaTheme.colors.onSurfaceContainer
    val summaryColor = EtaTheme.colors.onSurfaceContainerVariant

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ModelPopupItemMinHeight)
            .padding(horizontal = ModelPopupItemPressInset)
            .drawBehind {
                drawRoundRect(
                    color = pressFill,
                    cornerRadius = CornerRadius(ModelPopupItemPressRadius.toPx()),
                )
            }
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(
                horizontal = ModelPopupItemPaddingHorizontal - ModelPopupItemPressInset,
                vertical = ModelPopupItemPaddingVertical,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModelBrandMark(
            modelId = model.modelId,
            sourceType = model.providerSourceType,
            size = 20.dp,
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            EtaText(
                text = model.displayName,
                fontSize = EtaTheme.textStyles.body1.fontSize,
                fontWeight = FontWeight.Medium,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (summary != null) {
                EtaText(
                    text = summary,
                    style = EtaTheme.textStyles.body2,
                    color = summaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        EtaIcon(
            imageVector = EtaIcons.Ok,
            contentDescription = null,
            modifier = Modifier
                .padding(start = ModelPopupItemIconGap)
                .size(ModelPopupItemTickSize),
            tint = if (selected) selectedColor else Color.Transparent,
        )
    }
}

@Composable
private fun NewConversationModelPill(
    selected: AgentModelOptionUi?,
    modelName: String,
    chevronColor: Color,
    showChevron: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .heightIn(min = 40.dp)
            .etaSurface(
                color = EtaTheme.colors.surfaceContainerHigh,
                cornerRadius = 20.dp,
            )
            .etaBorder(
                width = 0.5.dp,
                color = EtaTheme.colors.outline.copy(alpha = 0.5f),
                cornerRadius = 20.dp,
            )
            .padding(start = 13.dp, end = if (showChevron) 10.dp else 14.dp, top = 8.dp, bottom = 8.dp),
    ) {
        ModelBrandMark(
            modelId = selected?.modelId,
            sourceType = selected?.providerSourceType,
            size = 15.dp,
        )
        Spacer(modifier = Modifier.width(6.dp))
        EtaText(
            text = modelName,
            style = EtaTheme.textStyles.body2.copy(
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = EtaTheme.colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 180.dp),
        )
        if (showChevron) {
            Spacer(modifier = Modifier.width(2.dp))
            EtaIcon(
                imageVector = EtaIcons.ExpandList,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = chevronColor,
            )
        }
    }
}

@Composable
private fun ModelSubtitleRow(
    selected: AgentModelOptionUi?,
    modelName: String,
    textColor: Color,
    chevronColor: Color,
    showChevron: Boolean,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(top = 1.dp),
    ) {
        ModelBrandMark(
            modelId = selected?.modelId,
            sourceType = selected?.providerSourceType,
            size = 11.dp,
        )
        Spacer(modifier = Modifier.width(4.dp))
        EtaText(
            text = modelName,
            style = EtaTheme.textStyles.footnote2.copy(
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
            ),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 168.dp),
        )
        if (showChevron) {
            EtaIcon(
                imageVector = EtaIcons.ExpandList,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = chevronColor,
            )
        }
    }
}

internal data class ModelPickerFollowOption(
    val title: String,
    val subtitle: String?,
    val modelId: String?,
    val sourceType: String?,
)

private sealed interface ModelSheetEntry {
    val key: String

    data class Follow(val option: ModelPickerFollowOption) : ModelSheetEntry {
        override val key: String get() = "follow_primary"
    }

    data class Header(val providerId: String, val name: String) : ModelSheetEntry {
        override val key: String get() = "header:$providerId"
    }

    data class Option(val model: AgentModelOptionUi) : ModelSheetEntry {
        override val key: String get() = "model:${model.providerId}:${model.id}"
    }
}

@Composable
private fun ModelSheetContent(
    state: AgentModelPickerUiState,
    reasoningEffort: ReasoningEffort,
    availableReasoningEfforts: List<ReasoningEffort>,
    reasoningEnabled: Boolean,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onModelSelected: (String) -> Unit,
) {
    ModelPickerSheetContent(
        pickerState = state,
        selectedModelId = state.selectedModel?.id,
        followOption = null,
        onSelectModel = { modelId ->
            if (modelId != null) onModelSelected(modelId)
        },
        reasoningEffort = reasoningEffort,
        availableReasoningEfforts = availableReasoningEfforts,
        reasoningEnabled = reasoningEnabled,
        onReasoningEffortChange = onReasoningEffortChange,
    )
}

/**
 * 模型选择 BottomSheet 正文。
 *
 * 思考强度参数默认可空/为空：只有主聊天模型选择入口会传入，其他可选模型入口
 * （定时任务、子代理、标题生成等通过 [OptionalModelPickerContent] 复用）不传时自动隐藏滑块。
 */
@Composable
internal fun ModelPickerSheetContent(
    pickerState: AgentModelPickerUiState,
    selectedModelId: String?,
    followOption: ModelPickerFollowOption?,
    onSelectModel: (String?) -> Unit,
    reasoningEffort: ReasoningEffort? = null,
    availableReasoningEfforts: List<ReasoningEffort> = emptyList(),
    reasoningEnabled: Boolean = true,
    onReasoningEffortChange: ((ReasoningEffort) -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    var providerFilter by remember { mutableStateOf<String?>(null) }
    val entries = remember(pickerState.providerGroups, query, providerFilter, followOption) {
        val followEntries = if (followOption != null && query.isBlank() && providerFilter == null) {
            listOf(ModelSheetEntry.Follow(followOption))
        } else {
            emptyList()
        }
        val groupEntries = pickerState.filterGroups(query)
            .filter { providerFilter == null || it.providerId == providerFilter }
            .flatMap { group ->
                // 只看一个服务商时，筛选标签已经说明了归属，分组标题只会重复。
                val header = if (providerFilter == null) {
                    listOf(ModelSheetEntry.Header(group.providerId, group.providerName))
                } else {
                    emptyList()
                }
                header + group.models.map(ModelSheetEntry::Option)
            }
        followEntries + groupEntries
    }
    val selectedIndex = entries.indexOfFirst { entry ->
        when (entry) {
            is ModelSheetEntry.Follow -> selectedModelId == null
            is ModelSheetEntry.Option -> entry.model.id == selectedModelId
            is ModelSheetEntry.Header -> false
        }
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (selectedIndex - 2).coerceAtLeast(0))
    LaunchedEffect(listState) {
        snapshotFlow { query to providerFilter }.drop(1).collect { listState.scrollToItem(0) }
    }
    val select = rememberConfirmedSelection(onSelectModel)
    val effectiveSelectedId = select.pending?.let { it.modelId } ?: selectedModelId
    val isFollowSelected = if (select.pending != null) {
        select.pending?.modelId == null
    } else {
        selectedModelId == null
    }
    val density = LocalDensity.current
    val sheetHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() } * 0.68f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(sheetHeight)
            .navigationBarsPadding(),
    ) {
        val searchState = rememberDraftTextFieldState(query) { query = it }
        TextField(
            state = searchState,
            minLines = 1,
            maxLines = 1,
            title = stringResource(R.string.ui_search_model_df5586),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 8.dp),
        )
        if (pickerState.providerGroups.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                item(key = "all") {
                    ChoiceChip(
                        text = stringResource(R.string.model_picker_filter_all),
                        selected = providerFilter == null,
                        onClick = { providerFilter = null },
                    )
                }
                items(pickerState.providerGroups, key = { it.providerId }) { group ->
                    ChoiceChip(
                        text = group.providerName,
                        selected = providerFilter == group.providerId,
                        onClick = {
                            providerFilter = if (providerFilter == group.providerId) null else group.providerId
                        },
                    )
                }
            }
        }
        if (reasoningEffort != null && availableReasoningEfforts.isNotEmpty()) {
            ReasoningEffortSliderSection(
                effort = reasoningEffort,
                availableEfforts = availableReasoningEfforts,
                onEffortChange = { effort -> onReasoningEffortChange?.invoke(effort) },
                enabled = reasoningEnabled && onReasoningEffortChange != null,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 2.dp, bottom = 8.dp),
            )
            EtaHorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                thickness = ModelPopupDividerThickness,
            )
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 2.dp, bottom = 16.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (entries.isEmpty()) {
                item(key = "empty") {
                    EtaText(
                        text = stringResource(R.string.page_no_matching_model_found_ae7e96),
                        style = EtaTheme.textStyles.body2,
                        color = EtaTheme.colors.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 48.dp),
                    )
                }
            }
            items(entries, key = ModelSheetEntry::key, contentType = { it::class }) { entry ->
                when (entry) {
                    is ModelSheetEntry.Follow -> ModelPickerOptionRow(
                        title = entry.option.title,
                        subtitle = entry.option.subtitle,
                        modelId = entry.option.modelId,
                        sourceType = entry.option.sourceType,
                        selected = isFollowSelected,
                        onClick = { select(null) },
                    )
                    is ModelSheetEntry.Header -> ModelProviderLabel(entry.name)
                    is ModelSheetEntry.Option -> ModelPickerOptionRow(
                        title = entry.model.displayName,
                        subtitle = entry.model.modelId.takeIf {
                            !it.equals(entry.model.displayName, ignoreCase = true)
                        },
                        modelId = entry.model.modelId,
                        sourceType = entry.model.providerSourceType,
                        selected = entry.model.id == effectiveSelectedId,
                        onClick = { select(entry.model.id) },
                    )
                }
            }
        }
    }
}

private class PendingModelSelection(val modelId: String?)

/**
 * 点选后先把对勾移到新模型上，停留片刻再收起弹层，让人看清选中了谁。
 * 弹层收起会让作用域随组合一起离开，未完成的确认随之取消，不会回写已关闭的界面。
 */
private class ConfirmedSelection(
    private val onConfirm: (String?) -> Unit,
    private val launch: (suspend () -> Unit) -> Unit,
) {
    var pending by mutableStateOf<PendingModelSelection?>(null)
        private set

    operator fun invoke(modelId: String?) {
        if (pending != null) return
        pending = PendingModelSelection(modelId)
        launch {
            try {
                delay(SelectionConfirmMs)
                onConfirm(modelId)
                // 等待关闭动画完成后再清状态，避免淡出期间对勾回跳，也防止未销毁宿主再次打开时锁定点击。
                delay(400L)
            } finally {
                pending = null
            }
        }
    }
}

@Composable
private fun rememberConfirmedSelection(onConfirm: (String?) -> Unit): ConfirmedSelection {
    val scope = rememberCoroutineScope()
    val currentOnConfirm by rememberUpdatedState(onConfirm)
    return remember { ConfirmedSelection({ currentOnConfirm(it) }) { block -> scope.launch { block() } } }
}

@Composable
private fun ModelProviderLabel(name: String, horizontalPadding: Dp = 24.dp) {
    EtaText(
        text = name,
        style = EtaTheme.textStyles.footnote1,
        color = EtaTheme.colors.onSurfaceVariantSummary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .padding(top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun ModelPickerOptionRow(
    title: String,
    subtitle: String?,
    modelId: String?,
    sourceType: String?,
    selected: Boolean,
    onClick: () -> Unit,
    horizontalPadding: Dp = 12.dp,
) {
    val isDark = EtaTheme.colors.background.luminance() < 0.5f
    val containerColor = if (selected) {
        EtaTheme.colors.primary.copy(alpha = if (isDark) 0.16f else 0.08f)
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) EtaTheme.colors.primary else EtaTheme.colors.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 2.dp)
            .then(
                if (selected) {
                    Modifier.etaSurface(color = containerColor, cornerRadius = 14.dp)
                } else {
                    Modifier.clip(RoundedCornerShape(14.dp))
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModelBrandMark(
            modelId = modelId,
            sourceType = sourceType,
            size = 20.dp,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            EtaText(
                text = title,
                style = EtaTheme.textStyles.body1,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                EtaText(
                    text = subtitle,
                    style = EtaTheme.textStyles.footnote2,
                    color = EtaTheme.colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            EtaIcon(
                imageVector = EtaIcons.Ok,
                contentDescription = stringResource(R.string.ui_current_model_a0af8f),
                modifier = Modifier.size(18.dp),
                tint = contentColor,
            )
        }
    }
}

@Composable
internal fun ModelBrandMark(
    modelId: String?,
    sourceType: String?,
    size: Dp,
) {
    val logo = modelOrProviderBrandLogoRes(modelId, sourceType)
    if (logo != null) {
        Image(
            painter = painterResource(logo),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(size)
                .clip(CircleShape),
        )
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .background(EtaTheme.colors.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            EtaIcon(
                imageVector = EtaIcons.Router,
                contentDescription = null,
                modifier = Modifier.size(size * 0.56f),
                tint = EtaTheme.colors.onSurfaceVariantSummary,
            )
        }
    }
}

/**
 * Grouped model list shared by the model picker transform popups.
 *
 * Wrapped in a single scrollable [Column] so the popup measures the whole list as one
 * direct child instead of probing each item, and so provider headers + up to
 * [ModelPopupLimit] models never clip when they exceed [ModelPopupMaxHeight]. Every provider
 * group gets a visible title, including when only one provider is configured.
 */
@Composable
private fun ModelPickerPopupContent(
    state: AgentModelPickerUiState,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
    ) {
        state.providerGroups.forEachIndexed { groupIndex, group ->
            if (groupIndex > 0) {
                EtaHorizontalDivider(
                    modifier = Modifier.padding(
                        horizontal = ModelPopupDividerPaddingHorizontal,
                        vertical = ModelPopupDividerPaddingVertical,
                    ),
                    thickness = ModelPopupDividerThickness,
                )
            }
            ModelProviderLabel(
                name = group.providerName,
                horizontalPadding = 20.dp,
            )
            group.models.forEach { model ->
                ModelPopupItem(
                    model = model,
                    summary = null,
                    selected = model.id == selectedId,
                    onClick = { onSelect(model.id) },
                )
            }
        }
    }
}

/**
 * 思考强度滑块映射：options 按 `availableReasoningEfforts` 原始顺序排列，滑块值采用索引区间
 * `0f..(size - 1)`，与 `EtaSlider(steps = size - 2, showTickMarks = true)` 的档位一一对应。
 */
internal fun reasoningEffortSliderSteps(optionCount: Int): Int = (optionCount - 2).coerceAtLeast(0)

internal fun reasoningEffortSliderRange(optionCount: Int): ClosedFloatingPointRange<Float> =
    if (optionCount > 1) 0f..(optionCount - 1).toFloat() else 0f..1f

/** 当前档位在可选项中的索引；档位暂时不在可选项内时按强度最接近的档位定位。 */
internal fun reasoningEffortSliderIndex(
    options: List<ReasoningEffort>,
    effort: ReasoningEffort,
): Int {
    if (options.isEmpty()) return 0
    val exact = options.indexOf(effort)
    if (exact >= 0) return exact
    return options.indices.minByOrNull { index -> abs(options[index].rank - effort.rank) } ?: 0
}

/** 把滑块回调的浮点值落到最近档位索引，非有限值回落到首档，越界值夹到两端。 */
internal fun reasoningEffortIndexAtSliderValue(value: Float, optionCount: Int): Int {
    if (optionCount <= 1) return 0
    if (!value.isFinite()) return 0
    return value.roundToInt().coerceIn(0, optionCount - 1)
}

/** 滑块位置 -> 实际档位；空列表返回 null。 */
internal fun reasoningEffortAtSliderValue(
    options: List<ReasoningEffort>,
    value: Float,
): ReasoningEffort? {
    if (options.isEmpty()) return null
    return options[reasoningEffortIndexAtSliderValue(value, options.size)]
}

@Composable
private fun reasoningEffortOptionLabel(effort: ReasoningEffort): String = when (effort) {
    ReasoningEffort.OFF -> stringResource(R.string.reasoning_chip_off)
    ReasoningEffort.DEFAULT -> stringResource(R.string.reasoning_chip_default)
    else -> effort.displayName
}

/**
 * 模型弹层内的思考强度滑动选择条：标签 + 当前档位 + COUI 滑块。
 * 外部档位/可选项变化时同步；拖动时按最近档位回调，档位不变不重复派发。
 */
@Composable
private fun ReasoningEffortSliderSection(
    effort: ReasoningEffort,
    availableEfforts: List<ReasoningEffort>,
    onEffortChange: (ReasoningEffort) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val options = remember(availableEfforts) { availableEfforts.distinct() }
    if (options.isEmpty()) return
    val selectedIndex = reasoningEffortSliderIndex(options, effort)
    var dragIndex by remember { mutableIntStateOf(-1) }
    LaunchedEffect(options, effort) {
        // 打开期间外部状态变化（切换模型后的档位归一化等）时丢弃旧拖动位置，跟随最新档位。
        dragIndex = -1
    }
    val displayedIndex = if (dragIndex in options.indices) dragIndex else selectedIndex
    val interactive = enabled && options.size > 1
    val currentLabel = reasoningEffortOptionLabel(options[displayedIndex])
    val sliderDescription = stringResource(
        R.string.chat_reasoning_effort,
        reasoningEffortOptionLabel(effort),
    )
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EtaText(
                text = stringResource(R.string.conversation_title_settings_reasoning_effort),
                style = EtaTheme.textStyles.footnote1,
                color = EtaTheme.colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            EtaText(
                text = currentLabel,
                style = EtaTheme.textStyles.footnote1,
                fontWeight = FontWeight.Medium,
                color = if (interactive) EtaTheme.colors.primary else EtaTheme.colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        EtaSlider(
            value = displayedIndex.toFloat(),
            onValueChange = { raw ->
                if (interactive) {
                    val nextIndex = reasoningEffortIndexAtSliderValue(raw, options.size)
                    val nextEffort = options[nextIndex]
                    val indexChanged = nextIndex != dragIndex
                    dragIndex = nextIndex
                    if (indexChanged && nextEffort != effort) onEffortChange(nextEffort)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = interactive,
            valueRange = reasoningEffortSliderRange(options.size),
            steps = reasoningEffortSliderSteps(options.size),
            showTickMarks = options.size > 1,
            contentDescription = sliderDescription,
            onValueChangeFinished = { dragIndex = -1 },
        )
    }
}

private val ModelPopupWidth = 248.dp
private val ModelPopupMaxHeight = 420.dp
private val ModelPopupItemMinHeight = 40.dp
private val ModelPopupItemPressInset = 4.dp
private val ModelPopupItemPressRadius = 12.dp
private val ModelPopupItemPaddingHorizontal = 12.dp
private val ModelPopupItemPaddingVertical = 8.dp
private val ModelPopupItemIconGap = 8.dp
private val ModelPopupItemTickSize = 16.dp
private val ModelPopupDividerPaddingHorizontal = 12.dp
private val ModelPopupDividerPaddingVertical = 4.dp
private val ModelPopupDividerThickness = 0.5.dp

/** 不超过这个数量时弹窗一眼就能看完，不需要搜索。 */
private const val ModelPopupLimit = 8

private const val SelectionConfirmMs = 140L
