package io.github.qilaiwing.eta.ui.components.chat
import io.github.qilaiwing.eta.ui.coui.EtaIcons

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.messageinput.CouiMessageInputAction
import com.itos.coui.messageinput.CouiMessageInputBarDefaults
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.ReasoningEffort
import io.github.qilaiwing.eta.data.repository.SpeechSettingsRepository
import io.github.qilaiwing.eta.ui.markdown.EditorialLineHeightStyle
import io.github.qilaiwing.eta.ui.model.AgentContextUsageUi
import io.github.qilaiwing.eta.ui.model.PendingFileReferenceUi
import io.github.qilaiwing.eta.ui.model.PendingImageUi
import io.github.qilaiwing.eta.ui.model.QueuedMessageUi
import io.github.qilaiwing.eta.ui.components.SpeechDictationButton
import io.github.qilaiwing.eta.ui.components.SpeechInputFeedback
import io.github.qilaiwing.eta.ui.components.rememberSpeechInput
import io.github.qilaiwing.eta.ui.coui.EtaAnchoredMenu
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaMenuItem
import io.github.qilaiwing.eta.ui.coui.EtaIconButton
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.etaBorder
import io.github.qilaiwing.eta.ui.coui.etaSurface
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.components.LocalChatImagePreviewer
import io.github.qilaiwing.eta.ui.components.LocalRoleplayChat
import io.github.qilaiwing.eta.ui.components.StatusError
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Agent 输入器：底部主胶囊使用 COUI [MessageInputBar]（圆角、材质/纯色回退、渐变遮罩与操作位动画），
 * Eta 专属的推理强度、上下文用量、语音听写与队列/附件条放在胶囊上方的轻量 accessory row / strip 中。
 * 草稿状态与外部同步、编辑态、附件、语音按住说话、发送/停止与流式长按中断并提交均保持不变。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AgentChatInputBar(
    input: String,
    isCompacting: Boolean,
    contextUsage: AgentContextUsageUi,
    showContextUsage: Boolean,
    isStreaming: Boolean,
    reasoningEffort: ReasoningEffort,
    availableReasoningEfforts: List<ReasoningEffort>,
    pendingImages: List<PendingImageUi>,
    pendingFileReferences: List<PendingFileReferenceUi>,
    queuedMessages: List<QueuedMessageUi> = emptyList(),
    inputSyncVersion: Int = 0,
    focusInputOnSync: Boolean = true,
    isEditingMessage: Boolean,
    editHasLaterTurns: Boolean,
    preserveFollowingMessages: Boolean,
    onReasoningEffortChange: (ReasoningEffort) -> Unit,
    onCompactContext: () -> Unit,
    canCompactContext: Boolean,
    onSubmit: (String) -> Unit,
    onInterruptAndSubmit: (String) -> Unit = onSubmit,
    onSteerQueuedMessage: (String) -> Unit = {},
    onRecallQueuedMessage: (String, String) -> Unit = { _, _ -> },
    onRemoveQueuedMessage: (String) -> Unit = {},
    onStop: () -> Unit,
    onAttachImage: (String) -> Unit,
    onRemoveImage: (String) -> Unit,
    onAttachFiles: (List<String>) -> Unit,
    onAttachFolder: (String) -> Unit,
    onAttachFilePath: (String) -> Unit,
    onRemoveFileReference: (String) -> Unit,
    onCancelMessageEdit: () -> Unit,
    placeholderOverride: String? = null,
    backdrop: CouiBackdrop? = null,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val hapticFeedback = LocalHapticFeedback.current
    val density = LocalDensity.current
    val focusRequester = remember { FocusRequester() }
    val textFieldState = rememberTextFieldState(initialText = input)
    val interactionSource = remember { MutableInteractionSource() }
    val speechSettings by remember { SpeechSettingsRepository.settingsFlow() }.collectAsStateWithLifecycle(initialValue = null)
    val recognitionEnabled = speechSettings?.recognitionEnabled == true
    val dictation = rememberSpeechInput(
        onHoldResult = { recognized ->
            val spoken = recognized.trim()
            if (spoken.isEmpty()) return@rememberSpeechInput
            val draft = textFieldState.text.toString()
            val toSubmit = if (draft.isBlank()) {
                spoken
            } else {
                textFieldState.edit {
                    val range = selection
                    replace(range.min, range.max, spoken)
                    selection = TextRange(range.min + spoken.length)
                }
                textFieldState.text.toString().trim()
            }
            textFieldState.clearText()
            onSubmit(toSubmit)
        },
        onResult = { recognized ->
            textFieldState.edit {
                val range = selection
                replace(range.min, range.max, recognized)
                selection = TextRange(range.min + recognized.length)
            }
        },
    )
    val dictationState by dictation.state.collectAsStateWithLifecycle()
    var holdCancelling by remember { mutableStateOf(false) }
    val isHoldingSpeech =
        dictationState.active && dictationState.holdToTalk &&
            dictationState.phase != io.github.qilaiwing.eta.agent.voice.ui.EtaSpeechPhase.RECOGNIZING
    LaunchedEffect(isHoldingSpeech) {
        if (!isHoldingSpeech) holdCancelling = false
    }
    LaunchedEffect(isEditingMessage, recognitionEnabled) { dictation.cancel() }
    var wasEditingMessage by remember { mutableStateOf(isEditingMessage) }
    var syncedVersion by remember { mutableIntStateOf(inputSyncVersion) }
    var showAttachmentMenu by remember { mutableStateOf(false) }
    LaunchedEffect(isEditingMessage) {
        if (isEditingMessage) showAttachmentMenu = false
    }
    val canSend = textFieldState.text.isNotBlank() ||
        pendingImages.isNotEmpty() ||
        pendingFileReferences.isNotEmpty()

    LaunchedEffect(isEditingMessage, inputSyncVersion) {
        // 编辑态与排队消息撤回由外部业务状态驱动；普通输入只保留在本地，避免每个字符把聊天舞台
        // 的消息流、滚动和 Markdown 一起带入重组。
        val versionChanged = inputSyncVersion != syncedVersion
        if (isEditingMessage || wasEditingMessage || versionChanged) {
            textFieldState.setTextAndPlaceCursorAtEnd(input)
        }
        if (isEditingMessage || (versionChanged && input.isNotEmpty() && focusInputOnSync)) {
            // COUI MessageInputBar 未暴露 FocusRequester：用前置 1dp 焦点哨兵接管焦点后按遍历顺序进入输入框。
            focusRequester.requestFocus()
            focusManager.moveFocus(FocusDirection.Next)
            keyboard?.show()
        }
        wasEditingMessage = isEditingMessage
        syncedVersion = inputSyncVersion
    }

    val submitCurrentDraft: (Boolean) -> Unit = { interrupt ->
        if (canSend) {
            dictation.cancel()
            val submittedText = textFieldState.text.toString()
            textFieldState.clearText()
            if (interrupt) {
                onInterruptAndSubmit(submittedText)
            } else {
                onSubmit(submittedText)
            }
        }
    }
    val latestSubmit by rememberUpdatedState(submitCurrentDraft)

    val showStreamingSend = isStreaming && !isCompacting && canSend
    val showPrimaryStop = isStreaming && !showStreamingSend
    val character = LocalRoleplayChat.current
    val placeholderText = when {
        isHoldingSpeech && holdCancelling -> stringResource(R.string.speech_hold_release_to_cancel)
        isHoldingSpeech -> stringResource(R.string.voice_release_to_send)
        // 角色对话的占位文字跟随角色，避免“交给 Eta”打断沉浸感。
        character != null && isStreaming -> stringResource(R.string.chat_character_typing, character.characterName)
        character != null -> stringResource(R.string.chat_character_input_hint, character.characterName)
        isStreaming -> stringResource(R.string.chat_eta_working)
        !placeholderOverride.isNullOrBlank() -> placeholderOverride
        else -> stringResource(R.string.chat_input_hint)
    }
    val dark = CouiTheme.isDark
    val baseColors = CouiMessageInputBarDefaults.colors(dark)
    val hintColor by animateColorAsState(
        targetValue = when {
            isHoldingSpeech && holdCancelling -> StatusError
            isHoldingSpeech -> EtaTheme.colors.primary
            else -> baseColors.hint
        },
        animationSpec = tween(durationMillis = 150),
        label = "input_hint_color",
    )
    val inputColors = baseColors.copy(hint = hintColor)
    // 与旧输入胶囊一致的正文排版；颜色仍由 COUI MessageInputBar 的 colors 控制。
    val inputTextStyle = EtaTheme.textStyles.body1.copy(
        lineHeight = 22.sp,
        lineHeightStyle = EditorialLineHeightStyle,
    )
    val sendPainter = rememberVectorPainter(EtaIcons.Send)
    val closePainter = rememberVectorPainter(EtaIcons.Close1)
    val addPainter = rememberVectorPainter(EtaIcons.Add)
    val attachDescription = stringResource(R.string.ui_add_attachment_dba9e8)
    val cancelEditDescription = stringResource(R.string.ui_cancel_edit_c698df)
    val stopDescription = stringResource(R.string.chat_stop)
    val sendDescription = stringResource(R.string.chat_send)
    val saveDescription = stringResource(R.string.chat_save_message)
    val steerNowLabel = stringResource(R.string.chat_queue_steer_now)
    val primaryDescription = when {
        showPrimaryStop -> stopDescription
        isEditingMessage && preserveFollowingMessages -> saveDescription
        else -> sendDescription
    }
    val leadingAction = if (isEditingMessage) {
        CouiMessageInputAction(
            icon = closePainter,
            contentDescription = cancelEditDescription,
            onClick = onCancelMessageEdit,
        )
    } else {
        CouiMessageInputAction(
            icon = addPainter,
            contentDescription = attachDescription,
            onClick = { showAttachmentMenu = true },
        )
    }
    val trailingAction = if (showStreamingSend) {
        CouiMessageInputAction(
            icon = closePainter,
            contentDescription = stopDescription,
            onClick = onStop,
        )
    } else {
        null
    }
    val primaryAction = CouiMessageInputAction(
        icon = if (showPrimaryStop) closePainter else sendPainter,
        contentDescription = primaryDescription,
        onClick = {
            if (showPrimaryStop) onStop() else submitCurrentDraft(false)
        },
        enabled = isStreaming || canSend,
    )

    val navigation = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
    var consumedInsets by remember { mutableStateOf(WindowInsets(0, 0, 0, 0)) }
    val remainingNavBottomPx = navigation.exclude(consumedInsets).getBottom(density)
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    val primaryBounds = remember(barSize, remainingNavBottomPx, density) {
        computeChatInputPrimaryActionBounds(
            barWidthPx = barSize.width.toFloat(),
            barHeightPx = barSize.height.toFloat(),
            remainingNavBottomPx = remainingNavBottomPx.toFloat(),
            density = density.density,
        )
    }
    val latestShowStreamingSend by rememberUpdatedState(showStreamingSend)
    val latestPrimaryBounds by rememberUpdatedState(primaryBounds)
    val longPressModifier = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!latestShowStreamingSend || !latestPrimaryBounds.contains(down.position)) {
                return@awaitEachGesture
            }
            // 与旧自绘发送按钮一致：流式可发送时按住主发送位触发“中断并提交”，普通轻点仍走发送。
            val releasedEarly = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull false
                    if (!change.pressed) return@withTimeoutOrNull false
                    if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        return@withTimeoutOrNull false
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                false
            }
            if (releasedEarly == null) {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                latestSubmit(true)
                // 持续消费到抬手，避免主操作位在状态切换（发送→停止）后把长按误判成点击。
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                    if (event.changes.none { it.pressed }) break
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth(),
    ) {
        if (recognitionEnabled) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                SpeechInputFeedback(dictation, holdCancelling = holdCancelling)
            }
        }
        AnimatedVisibility(
            visible = queuedMessages.isNotEmpty(),
            enter = fadeIn(tween(160)) + expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                expandFrom = Alignment.Bottom,
            ),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(150)),
        ) {
            AgentChatQueueStrip(
                queuedMessages = queuedMessages,
                isStreaming = isStreaming,
                onSteer = onSteerQueuedMessage,
                onRecall = { id -> onRecallQueuedMessage(id, textFieldState.text.toString()) },
                onRemove = onRemoveQueuedMessage,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
        }
        AnimatedVisibility(
            visible = pendingFileReferences.isNotEmpty(),
            enter = fadeIn(tween(180)) + expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                expandFrom = Alignment.Bottom,
            ),
            exit = fadeOut(tween(120)) + shrinkVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                shrinkTowards = Alignment.Bottom,
            ),
        ) {
            PendingFileReferenceStrip(
                references = pendingFileReferences,
                onRemoveReference = onRemoveFileReference,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
        }
        AnimatedVisibility(
            visible = pendingImages.isNotEmpty(),
            enter = fadeIn(tween(180)) + expandVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                expandFrom = Alignment.Bottom,
            ),
            exit = fadeOut(tween(120)) + shrinkVertically(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                shrinkTowards = Alignment.Bottom,
            ),
        ) {
            PendingImageStrip(
                images = pendingImages,
                onRemoveImage = onRemoveImage,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
        }
        AnimatedVisibility(
            visible = isEditingMessage,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(140)),
        ) {
            EtaText(
                text = if (preserveFollowingMessages) {
                    stringResource(R.string.chat_edit_preserve_following)
                } else if (editHasLaterTurns) {
                    stringResource(R.string.chat_edit_replace_later)
                } else {
                    stringResource(R.string.chat_edit_replace_message)
                },
                style = EtaTheme.textStyles.footnote1,
                color = EtaTheme.colors.onSurfaceVariantSummary,
                modifier = Modifier.padding(start = 32.dp, end = 24.dp, bottom = 8.dp),
            )
        }

        val showThinkingChip = !isEditingMessage && availableReasoningEfforts.isNotEmpty()
        val showContextChip = showContextUsage && contextUsage.contextTokens != null
        if (showThinkingChip || showContextChip || recognitionEnabled || showStreamingSend) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showThinkingChip) {
                    ThinkingEffortChip(
                        effort = reasoningEffort,
                        options = availableReasoningEfforts,
                        enabled = !isStreaming,
                        inputContainerTopPx = 0f,
                        onEffortChange = onReasoningEffortChange,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (showContextChip) {
                    AgentContextUsageButton(
                        usage = contextUsage,
                        inputContainerTopPx = 0f,
                        onCompact = onCompactContext,
                        canCompact = canCompactContext && !isStreaming,
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                }
                if (showStreamingSend) {
                    StreamingInterruptChip(
                        label = steerNowLabel,
                        onClick = { submitCurrentDraft(true) },
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                }
                if (recognitionEnabled) {
                    SpeechDictationButton(
                        controller = dictation,
                        enabled = !isCompacting,
                        holdCancelling = holdCancelling,
                        onHoldCancellingChange = { holdCancelling = it },
                    )
                }
            }
        }

        // 1dp 焦点哨兵位于胶囊之前；外部同步/进入编辑态时借此把焦点移入 COUI 输入框。
        Box(
            modifier = Modifier
                .size(1.dp)
                .focusRequester(focusRequester)
                .focusTarget(),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onConsumedWindowInsetsChanged { consumedInsets = it }
                .onSizeChanged { barSize = it }
                .then(longPressModifier),
        ) {
            if (!isEditingMessage) {
                val anchorOffsetYDp = with(density) { remainingNavBottomPx.toDp() } + 21.dp
                // 透明锚点与 COUI 前置附件位几何重合，但声明在输入栏之前（z 序更低），
                // 其 couiMenuAnchor 只记录锚点坐标，不会拦截上方 COUI 操作位的点击命中。
                AgentAttachmentPickerMenu(
                    expanded = showAttachmentMenu,
                    onExpandedChange = { showAttachmentMenu = it },
                    onAttachImage = onAttachImage,
                    onAttachFiles = onAttachFiles,
                    onAttachFolder = onAttachFolder,
                    onAttachFilePath = onAttachFilePath,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = 22.dp, y = -anchorOffsetYDp)
                        .size(40.dp)
                        .clearAndSetSemantics {},
                )
            }
            EtaChatMessageInputBar(
                modifier = Modifier.fillMaxWidth(),
                state = textFieldState,
                onSubmit = { submitCurrentDraft(false) },
                enabled = true,
                dark = dark,
                backdrop = backdrop,
                colors = inputColors,
                placeholder = placeholderText,
                textStyle = inputTextStyle,
                placeholderStyle = inputTextStyle,
                leadingAction = leadingAction,
                trailingAction = trailingAction,
                primaryAction = primaryAction,
                interactionSource = interactionSource,
            )
        }
    }
}

/** 流式可发送时的可发现入口：轻点即中断当前生成并提交草稿，与长按主发送位等价。 */
@Composable
private fun StreamingInterruptChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = EtaTheme.colors
    val isDark = colors.surface.luminance() < 0.5f
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .heightIn(min = 30.dp)
            .clip(CircleShape)
            .background(
                colors.primary.copy(alpha = if (isDark) 0.18f else 0.10f),
                CircleShape,
            )
            .border(
                0.5.dp,
                colors.primary.copy(alpha = if (isDark) 0.30f else 0.22f),
                CircleShape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        EtaIcon(
            imageVector = EtaIcons.Send,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = colors.primary,
        )
        Spacer(modifier = Modifier.width(5.dp))
        EtaText(
            text = label,
            style = EtaTheme.textStyles.footnote1.copy(
                fontSize = 12.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = colors.primary,
            maxLines = 1,
        )
    }
}

/**
 * 思考强度胶囊：仅含开关两态时单击直接切换，支持多档强度时展开菜单并在胶囊上直接标明英文档位。
 */
@Composable
private fun ThinkingEffortChip(
    effort: ReasoningEffort,
    options: List<ReasoningEffort>,
    enabled: Boolean,
    inputContainerTopPx: Float,
    onEffortChange: (ReasoningEffort) -> Unit,
    modifier: Modifier = Modifier,
) {
    @Suppress("UNUSED_VARIABLE")
    val unusedInputTop = inputContainerTopPx
    var showPopup by remember { mutableStateOf(false) }
    val active = effort != ReasoningEffort.OFF
    val interactive = enabled && options.size > 1
    val binaryToggleTarget = remember(options, effort) {
        if (options.size == 2 && ReasoningEffort.OFF in options) {
            options.firstOrNull { it != effort }
        } else {
            null
        }
    }
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(interactive) {
        if (!interactive) showPopup = false
    }

    val colors = EtaTheme.colors
    val isDark = colors.surface.luminance() < 0.5f
    val ink = colors.onSurface.copy(alpha = 1f)
    val contentColor by animateColorAsState(
        targetValue = if (active) {
            colors.primary
        } else {
            ink.copy(alpha = if (isDark) 0.58f else 0.54f)
        },
        animationSpec = tween(durationMillis = 160),
        label = "thinking_content",
    )
    val bgColor by animateColorAsState(
        targetValue = if (active) {
            colors.primary.copy(alpha = if (isDark) 0.18f else 0.10f)
        } else {
            ink.copy(alpha = if (isDark) 0.06f else 0.038f)
        },
        animationSpec = tween(durationMillis = 160),
        label = "thinking_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) {
            colors.primary.copy(alpha = if (isDark) 0.30f else 0.22f)
        } else {
            ink.copy(alpha = if (isDark) 0.10f else 0.065f)
        },
        animationSpec = tween(durationMillis = 160),
        label = "thinking_border",
    )

    val chipLabel = when (effort) {
        ReasoningEffort.OFF -> stringResource(R.string.reasoning_chip_off)
        ReasoningEffort.DEFAULT -> stringResource(R.string.reasoning_chip_default)
        else -> effort.displayName
    }
    val accessibilityLabel = stringResource(R.string.chat_reasoning_effort, effort.displayName)
    val interactionSource = remember { MutableInteractionSource() }
    val menuItems = remember(options, effort) {
        options.map { option ->
            EtaMenuItem(
                value = option,
                text = option.displayName,
                selected = option == effort,
            )
        }
    }
    val chipContent: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            EtaIcon(
                imageVector = ImageVector.vectorResource(R.drawable.ic_atom),
                contentDescription = null,
                modifier = Modifier.size(14.5.dp),
                tint = contentColor,
            )
            Spacer(modifier = Modifier.width(5.dp))
            EtaText(
                text = chipLabel,
                style = EtaTheme.textStyles.footnote1.copy(
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = contentColor,
                maxLines = 1,
            )
        }
    }

    EtaAnchoredMenu(
        expanded = showPopup && interactive,
        onExpandedChange = { expanded ->
            if (expanded && interactive) showPopup = true else if (!expanded) showPopup = false
        },
        items = menuItems,
        onItemClick = { item ->
            showPopup = false
            onEffortChange(item.value)
        },
        modifier = modifier,
    ) { open ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .heightIn(min = 30.dp)
                .clip(CircleShape)
                .background(bgColor, CircleShape)
                .border(0.5.dp, borderColor, CircleShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = interactive,
                    role = Role.Button,
                    onClick = {
                        if (binaryToggleTarget != null) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onEffortChange(binaryToggleTarget)
                        } else {
                            open()
                        }
                    },
                )
                .semantics {
                    contentDescription = accessibilityLabel
                }
                .padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            chipContent()
        }
    }
}

@Composable
private fun PendingImageStrip(
    images: List<PendingImageUi>,
    onRemoveImage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val imagePreviewer = LocalChatImagePreviewer.current
    val itemBounds = remember { HashMap<String, Rect>() }
    var previousCount by remember { mutableIntStateOf(images.size) }
    LaunchedEffect(images.size) {
        if (images.size > previousCount && images.isNotEmpty()) {
            listState.animateScrollToItem(images.lastIndex)
        }
        previousCount = images.size
    }
    LazyRow(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(
            items = images,
            key = { _, item -> item.id },
        ) { index, image ->
            Box(
                modifier = Modifier
                    .animateItem(
                        fadeInSpec = null,
                        placementSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                        fadeOutSpec = tween(durationMillis = 120),
                    )
                    .attachmentItemEntrance()
                    .size(64.dp)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) itemBounds[image.id] = coords.boundsInWindow()
                    }
                    .graphicsLayer {
                        alpha = if (imagePreviewer?.isPresenting(PendingImagesGroupKey, index) == true) 0f else 1f
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .background(EtaTheme.colors.surfaceContainer)
                    .border(
                        width = 0.5.dp,
                        color = EtaTheme.colors.outline.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                    )
                    .then(
                        if (imagePreviewer != null) {
                            Modifier.clickable {
                                imagePreviewer.open(
                                    images = images.map { it.dataUrl },
                                    initialIndex = index,
                                    groupKey = PendingImagesGroupKey,
                                    sourceBoundsProvider = { page -> images.getOrNull(page)?.let { itemBounds[it.id] } },
                                    sourceCornerRadius = 12.dp,
                                )
                            }
                        } else {
                            Modifier
                        },
                    ),
            ) {
                rememberDataUrlBitmap(image.dataUrl)?.let { bitmap ->
                    Image(
                        bitmap = bitmap,
                        contentDescription = stringResource(R.string.chat_view_image),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
                // 可见圆点保持小巧，触控区放大到右上角 32dp，避免误触缩略图。
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(32.dp)
                        .clickable(interactionSource = null, indication = null) { onRemoveImage(image.id) },
                    contentAlignment = Alignment.TopEnd,
                ) {
                    Box(
                        modifier = Modifier
                            .padding(4.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.58f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        EtaIcon(
                            imageVector = EtaIcons.Close1,
                            contentDescription = stringResource(R.string.ui_remove_image_089db3),
                            modifier = Modifier.size(11.dp),
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}

private const val PendingImagesGroupKey = "pending_images_strip"
