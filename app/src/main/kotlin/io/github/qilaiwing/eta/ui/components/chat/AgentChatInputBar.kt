package io.github.qilaiwing.eta.ui.components.chat
import io.github.qilaiwing.eta.ui.coui.EtaIcons

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.messageinput.CouiMessageInputAction
import com.itos.coui.messageinput.CouiMessageInputBarDefaults
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.voice.asr.SpeechInputController
import io.github.qilaiwing.eta.agent.voice.ui.EtaSpeechPhase
import io.github.qilaiwing.eta.data.repository.SpeechSettingsRepository
import io.github.qilaiwing.eta.ui.markdown.EditorialLineHeightStyle
import io.github.qilaiwing.eta.ui.model.AgentContextUsageUi
import io.github.qilaiwing.eta.ui.model.PendingFileReferenceUi
import io.github.qilaiwing.eta.ui.model.PendingImageUi
import io.github.qilaiwing.eta.ui.model.QueuedMessageUi
import io.github.qilaiwing.eta.ui.components.SpeechDictationButton
import io.github.qilaiwing.eta.ui.components.SpeechInputFeedback
import io.github.qilaiwing.eta.ui.components.rememberSpeechInput
import io.github.qilaiwing.eta.ui.components.rememberSpeechPermission
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.components.LocalChatImagePreviewer
import io.github.qilaiwing.eta.ui.components.LocalRoleplayChat
import io.github.qilaiwing.eta.ui.components.StatusError
import kotlin.math.max
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Agent 输入器：底部主胶囊使用 COUI [MessageInputBar]（圆角、材质/纯色回退、渐变遮罩与操作位动画）。
 * 主操作位按草稿状态切换：空草稿（非流式）显示语音听写（若启用），可发送内容存在时显示发送/保存，
 * 流式保留停止/发送双按钮与长按中断；上下文用量圆环放在胶囊内部主按钮左侧；
 * 队列条、附件条、编辑提示与听写反馈保留在胶囊上方。思考强度入口已移至顶栏模型选择弹窗。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AgentChatInputBar(
    input: String,
    isCompacting: Boolean,
    contextUsage: AgentContextUsageUi,
    showContextUsage: Boolean,
    isStreaming: Boolean,
    pendingImages: List<PendingImageUi>,
    pendingFileReferences: List<PendingFileReferenceUi>,
    queuedMessages: List<QueuedMessageUi> = emptyList(),
    inputSyncVersion: Int = 0,
    focusInputOnSync: Boolean = true,
    isEditingMessage: Boolean,
    editHasLaterTurns: Boolean,
    preserveFollowingMessages: Boolean,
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
    header: @Composable () -> Unit = {},
    overlay: @Composable () -> Unit = {},
    topSafeInset: Dp = 0.dp,
    onInputChromeHeightChanged: (Int) -> Unit = {},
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
            dictationState.phase != EtaSpeechPhase.RECOGNIZING
    LaunchedEffect(isHoldingSpeech) {
        if (!isHoldingSpeech) holdCancelling = false
    }
    LaunchedEffect(isEditingMessage, recognitionEnabled) { dictation.cancel() }
    val requestSpeechTap = rememberSpeechPermission {
        if (!isCompacting) dictation.start(holdToTalk = false)
    }
    var wasEditingMessage by remember { mutableStateOf(isEditingMessage) }
    var syncedVersion by remember { mutableIntStateOf(inputSyncVersion) }
    var showAttachmentMenu by remember { mutableStateOf(false) }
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
    // 空草稿（非流式）主操作位显示语音听写；有文字或待发送附件时让位给发送。
    val showSpeechPrimary = !isStreaming && !canSend && recognitionEnabled
    val showContextChip = showContextUsage && contextUsage.contextTokens != null
    // COUI MessageInputBar 最多提供 trailing + primary 两个操作位：
    // - 仅剩上下文环且无主操作时，环占据主操作位（避免 trailing 单独存在时 COUI 文字让位不足）；
    // - 流式可发送同时需要停止 + 发送时，上下文环暂借前置操作位，保持停止/发送相邻且不遮挡文字。
    val contextAsPrimary = showContextChip && !showPrimaryStop && !canSend && !showSpeechPrimary
    val contextAsLeading = showContextChip && showStreamingSend && !isEditingMessage
    // 编辑态 + 流式可发送同时占用前置（取消编辑）、trailing（停止）、primary（保存）三个槽位，
    // 此时 COUI 胶囊已无上下文环位置，避免与取消编辑按钮重叠。
    val contextAsTrailing = showContextChip && !contextAsPrimary && !contextAsLeading &&
        !(isEditingMessage && showStreamingSend)
    val showContextRingInCapsule = contextAsPrimary || contextAsLeading || contextAsTrailing
    LaunchedEffect(isEditingMessage, contextAsLeading) {
        if (isEditingMessage || contextAsLeading) showAttachmentMenu = false
    }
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
    val attachDescription = stringResource(R.string.ui_add_attachment_dba9e8)
    val cancelEditDescription = stringResource(R.string.ui_cancel_edit_c698df)
    val stopDescription = stringResource(R.string.chat_stop)
    val sendDescription = stringResource(R.string.chat_send)
    val saveDescription = stringResource(R.string.chat_save_message)
    val steerNowLabel = stringResource(R.string.chat_queue_steer_now)
    val speechDictationDescription = stringResource(R.string.speech_dictation)
    val speechDictationFinishDescription = stringResource(R.string.speech_dictation_finish)
    val speechHoldReleaseDescription = stringResource(R.string.voice_release_to_send)
    val speechHoldCancelDescription = stringResource(R.string.speech_hold_release_to_cancel)
    val speechPrimaryDescription = when {
        isHoldingSpeech && holdCancelling -> speechHoldCancelDescription
        isHoldingSpeech -> speechHoldReleaseDescription
        dictationState.active -> speechDictationFinishDescription
        else -> speechDictationDescription
    }
    val contextText = rememberContextUsageText(contextUsage)
    var showContextPopover by remember { mutableStateOf(false) }
    LaunchedEffect(showContextChip) {
        if (!showContextChip) showContextPopover = false
    }
    // 透明 Painter 仅用于让 COUI/fallback 操作位预留槽位与提供单一语义节点，视觉由胶囊内 overlay 绘制。
    val transparentPainter = remember { ColorPainter(Color.Transparent) }
    val contextAction = CouiMessageInputAction(
        icon = transparentPainter,
        contentDescription = contextText.description,
        onClick = { showContextPopover = !showContextPopover },
    )
    // 所有操作位都传透明 Painter：COUI/fallback 仅承载槽位几何、点击与无障碍语义，
    // 图标/听写/圆环统一由下方 overlay 按同一 COUI 动效规格绘制，两条渲染路径视觉与动画一致。
    val leadingAction: CouiMessageInputAction? = when {
        isEditingMessage -> CouiMessageInputAction(
            icon = transparentPainter,
            contentDescription = cancelEditDescription,
            onClick = onCancelMessageEdit,
        )
        contextAsLeading -> contextAction
        else -> CouiMessageInputAction(
            icon = transparentPainter,
            contentDescription = attachDescription,
            onClick = { showAttachmentMenu = true },
        )
    }
    val trailingAction = when {
        showStreamingSend -> CouiMessageInputAction(
            icon = transparentPainter,
            contentDescription = stopDescription,
            onClick = onStop,
        )
        contextAsTrailing -> contextAction
        else -> null
    }
    val speechPrimaryClick: () -> Unit = {
        if (!isCompacting && dictationState.phase != EtaSpeechPhase.RECOGNIZING) {
            if (dictationState.active) dictation.finish() else requestSpeechTap()
        }
    }
    val primaryAction: CouiMessageInputAction? = when {
        showPrimaryStop -> CouiMessageInputAction(
            icon = transparentPainter,
            contentDescription = stopDescription,
            onClick = onStop,
            enabled = true,
        )
        canSend -> CouiMessageInputAction(
            icon = transparentPainter,
            contentDescription = if (isEditingMessage && preserveFollowingMessages) {
                saveDescription
            } else {
                sendDescription
            },
            onClick = { submitCurrentDraft(false) },
            enabled = true,
        )
        showSpeechPrimary -> CouiMessageInputAction(
            icon = transparentPainter,
            contentDescription = speechPrimaryDescription,
            onClick = speechPrimaryClick,
            enabled = !isCompacting && dictationState.phase != EtaSpeechPhase.RECOGNIZING,
        )
        contextAsPrimary -> contextAction
        else -> null
    }

    // 槽位显隐与让位曲线（与 COUI MessageInputBar 同 280ms FastOutSlowInEasing）：
    // presence 驱动尾部左移 / 文本起止让位，overlay 的 AnimatedContent 用同曲线淡入缩放切图标。
    val leadingPresence by animateFloatAsState(
        targetValue = if (leadingAction != null) 1f else 0f,
        animationSpec = tween(ChatInputActionAnimationMillis, easing = ChatInputActionEasing),
        label = "chat_input_leading_presence",
    )
    val trailingPresence by animateFloatAsState(
        targetValue = if (trailingAction != null) 1f else 0f,
        animationSpec = tween(ChatInputActionAnimationMillis, easing = ChatInputActionEasing),
        label = "chat_input_trailing_presence",
    )
    val primaryPresence by animateFloatAsState(
        targetValue = if (primaryAction != null) 1f else 0f,
        animationSpec = tween(ChatInputActionAnimationMillis, easing = ChatInputActionEasing),
        label = "chat_input_primary_presence",
    )
    val textStart = chatInputTextStart(leadingPresence)
    val textEnd by animateDpAsState(
        targetValue = chatInputTextEnd(trailingAction != null, primaryAction != null),
        animationSpec = tween(ChatInputActionAnimationMillis, easing = ChatInputActionEasing),
        label = "chat_input_text_end",
    )
    val leadingOverlayState = when {
        isEditingMessage -> ChatInputLeadingOverlay.CancelEdit
        contextAsLeading -> ChatInputLeadingOverlay.ContextRing
        else -> ChatInputLeadingOverlay.Attach
    }
    val trailingOverlayState = when {
        showStreamingSend -> ChatInputTrailingOverlay.Stop
        contextAsTrailing -> ChatInputTrailingOverlay.ContextRing
        else -> ChatInputTrailingOverlay.None
    }
    val primaryOverlayState = when {
        showPrimaryStop -> ChatInputPrimaryOverlay.Stop
        canSend -> ChatInputPrimaryOverlay.Send
        showSpeechPrimary -> ChatInputPrimaryOverlay.Speech
        contextAsPrimary -> ChatInputPrimaryOverlay.ContextRing
        else -> ChatInputPrimaryOverlay.None
    }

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
    val leadingBounds = remember(barSize, remainingNavBottomPx, density) {
        computeChatInputLeadingActionBounds(
            barWidthPx = barSize.width.toFloat(),
            barHeightPx = barSize.height.toFloat(),
            remainingNavBottomPx = remainingNavBottomPx.toFloat(),
            density = density.density,
        )
    }
    val trailingBounds = remember(barSize, remainingNavBottomPx, density, primaryPresence) {
        computeChatInputTrailingActionBounds(
            barWidthPx = barSize.width.toFloat(),
            barHeightPx = barSize.height.toFloat(),
            remainingNavBottomPx = remainingNavBottomPx.toFloat(),
            density = density.density,
            primaryPresence = primaryPresence,
        )
    }
    val latestShowStreamingSend by rememberUpdatedState(showStreamingSend)
    val latestPrimaryBounds by rememberUpdatedState(primaryBounds)
    val latestLeadingBounds by rememberUpdatedState(leadingBounds)
    val latestTrailingBounds by rememberUpdatedState(trailingBounds)
    var pressedSlot by remember { mutableStateOf(ChatInputSlot.None) }
    // 按压反馈只在输入栏父 Box 上观察（Initial pass，不消费事件），避免 overlay 上的 pointerInput
    // 以兄弟节点身份抢走 COUI/fallback 透明槽位的点击命中；坐标几何与 COUI/fallback 槽位完全一致。
    val slotPressModifier = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val slot = when {
                latestPrimaryBounds.contains(down.position) -> ChatInputSlot.Primary
                latestTrailingBounds.contains(down.position) -> ChatInputSlot.Trailing
                latestLeadingBounds.contains(down.position) -> ChatInputSlot.Leading
                else -> ChatInputSlot.None
            }
            if (slot == ChatInputSlot.None) return@awaitEachGesture
            pressedSlot = slot
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || change.isConsumed || !change.pressed) break
                    val bounds = when (slot) {
                        ChatInputSlot.Primary -> latestPrimaryBounds
                        ChatInputSlot.Trailing -> latestTrailingBounds
                        ChatInputSlot.Leading -> latestLeadingBounds
                        ChatInputSlot.None -> Rect.Zero
                    }
                    if (!bounds.contains(change.position)) break
                }
            } finally {
                pressedSlot = ChatInputSlot.None
            }
        }
    }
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

    var internalAboveHeightPx by remember { mutableIntStateOf(0) }
    val latestOnChromeHeightChanged by rememberUpdatedState(onInputChromeHeightChanged)
    val topInsetPx = with(density) { ChatInputSurfaceTopInset.roundToPx() }
    // 表单最大高度按“内部胶囊条 + 输入栏”的净高度计算（不含外部 header/任务条，任务条另行叠加），
    // 与旧布局中 bottomChromeHeightPx 的语义保持一致。
    val inputChromeHeightPx = barSize.height + max(0, internalAboveHeightPx - topInsetPx)
    LaunchedEffect(inputChromeHeightPx) {
        if (inputChromeHeightPx > 0) latestOnChromeHeightChanged(inputChromeHeightPx)
    }

    EtaChatInputDeck(
        modifier = modifier.fillMaxWidth(),
        header = header,
        overlay = overlay,
        topSafeInsetPx = with(density) { topSafeInset.roundToPx() },
        internalAbove = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { internalAboveHeightPx = it.height },
            ) {
                if (recognitionEnabled) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ChatInputAboveCapsuleHorizontalPadding),
                    ) {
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
                        modifier = Modifier.padding(
                            start = ChatInputAboveCapsuleHorizontalPadding,
                            end = ChatInputAboveCapsuleHorizontalPadding,
                            bottom = ChatInputAboveCapsuleGap,
                        ),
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
                        modifier = Modifier.padding(
                            start = ChatInputAboveCapsuleHorizontalPadding,
                            end = ChatInputAboveCapsuleHorizontalPadding,
                            bottom = ChatInputAboveCapsuleGap,
                        ),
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
                        modifier = Modifier.padding(
                            start = ChatInputAboveCapsuleHorizontalPadding,
                            end = ChatInputAboveCapsuleHorizontalPadding,
                            bottom = ChatInputAboveCapsuleGap,
                        ),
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
                        modifier = Modifier.padding(
                            start = ChatInputAboveCapsuleHorizontalPadding,
                            end = ChatInputAboveCapsuleHorizontalPadding,
                            bottom = ChatInputAboveCapsuleGap,
                        ),
                    )
                }

                // 胶囊上方仅保留流式可发送时的“中断并发送”提示；思考强度已移入顶栏模型弹窗，
                // 上下文用量与语音听写均已迁入胶囊内部操作位。
                if (showStreamingSend) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = ChatInputAboveCapsuleHorizontalPadding,
                                end = ChatInputAboveCapsuleHorizontalPadding,
                                bottom = ChatInputAboveCapsuleGap,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Spacer(modifier = Modifier.weight(1f))
                        StreamingInterruptChip(
                            label = steerNowLabel,
                            onClick = { submitCurrentDraft(true) },
                        )
                    }
                }
            }
        },
        inputBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onConsumedWindowInsetsChanged { consumedInsets = it }
                    .onSizeChanged { barSize = it }
                    .then(slotPressModifier)
                    .then(longPressModifier),
            ) {
                // 1dp 焦点哨兵位于胶囊之前；外部同步/进入编辑态时借此把焦点移入 COUI 输入框。
                Box(
                    modifier = Modifier
                        .size(1.dp)
                        .focusRequester(focusRequester)
                        .focusTarget(),
                )
                if (!isEditingMessage && !contextAsLeading) {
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
                    leadingPresence = leadingPresence,
                    trailingPresence = trailingPresence,
                    primaryPresence = primaryPresence,
                    textStart = textStart,
                    textEnd = textEnd,
                )
                // 操作位视觉层：仅绘制图标/听写/上下文环，不声明语义也不消费点击；
                // 命中与无障碍由下方 COUI/fallback 透明操作位统一承载，避免重复可点击节点。
                ChatInputActionOverlays(
                    leadingState = leadingOverlayState,
                    trailingState = trailingOverlayState,
                    primaryState = primaryOverlayState,
                    leadingPressed = pressedSlot == ChatInputSlot.Leading,
                    trailingPressed = pressedSlot == ChatInputSlot.Trailing,
                    primaryPressed = pressedSlot == ChatInputSlot.Primary,
                    primaryPresence = primaryPresence,
                    textStart = textStart,
                    textEnd = textEnd,
                    remainingNavBottomPx = remainingNavBottomPx,
                    contentColor = inputColors.content,
                    contextUsage = contextUsage,
                    dictation = dictation,
                    isCompacting = isCompacting,
                    holdCancelling = holdCancelling,
                    onHoldCancellingChange = { holdCancelling = it },
                    modifier = Modifier.matchParentSize(),
                )
            }
        },
    )
    if (showContextChip) {
        ContextUsageStatsPopoverPopup(
            usage = contextUsage,
            summaryText = contextText.summary,
            detailText = contextText.detail,
            canCompact = canCompactContext && !isStreaming,
            onCompact = onCompactContext,
            onDismissRequest = { showContextPopover = false },
            show = showContextPopover,
        )
    }
}

private enum class ChatInputSlot {
    None,
    Leading,
    Trailing,
    Primary,
}

private enum class ChatInputLeadingOverlay {
    Attach,
    CancelEdit,
    ContextRing,
}

private enum class ChatInputTrailingOverlay {
    None,
    Stop,
    ContextRing,
}

private enum class ChatInputPrimaryOverlay {
    None,
    Speech,
    Send,
    Stop,
    ContextRing,
}

/**
 * 操作槽按压反馈容器：只负责绘制（按压状态由输入栏父 Box 的单一指针观察器下发，overlay 自身不挂 pointerInput，
 * 不会抢走下方 COUI/fallback 透明操作位的点击命中）。按下时整槽轻微缩放到 0.94 并在图标后绘制 40dp 中性圆底
 * （不透明度 0.08），松手弹性回弹，不改变布局；COUI 真机路径与 Robolectric fallback 共用同一份按压/回弹视觉。
 */
@Composable
private fun ChatInputSlotPressVisual(
    pressed: Boolean,
    feedbackColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val pressProgress by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (pressed) {
            tween(durationMillis = ChatInputActionPressDownMillis, easing = ChatInputActionEasing)
        } else {
            ChatInputActionReleaseSpring
        },
        label = "chat_input_slot_press_progress",
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                val scale = chatInputPressedScale(pressProgress)
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                val amount = pressProgress.coerceIn(0f, 1f)
                if (amount > 0.005f) {
                    val diameterPx = chatInputPressFeedbackDiameterDp(amount).dp.toPx()
                    drawCircle(
                        color = feedbackColor.copy(
                            alpha = feedbackColor.alpha * ChatInputActionPressFeedbackAlpha * amount,
                        ),
                        radius = diameterPx / 2f,
                    )
                }
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
private fun ChatInputSlotIcon(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    pressed: Boolean = false,
    interactive: Boolean = true,
) {
    if (interactive) {
        ChatInputSlotPressVisual(pressed = pressed, modifier = modifier, feedbackColor = tint) {
            EtaIcon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(ChatInputActionIconSize),
                tint = tint,
            )
        }
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            EtaIcon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(ChatInputActionIconSize),
                tint = tint,
            )
        }
    }
}

@Composable
private fun ChatInputSlotRing(
    usage: AgentContextUsageUi,
    tint: Color,
    modifier: Modifier = Modifier,
    pressed: Boolean = false,
    interactive: Boolean = true,
) {
    if (interactive) {
        ChatInputSlotPressVisual(pressed = pressed, modifier = modifier, feedbackColor = tint) {
            ContextUsageRingIndicator(usage = usage, modifier = Modifier.size(ChatInputContextRingSize))
        }
    } else {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            ContextUsageRingIndicator(usage = usage, modifier = Modifier.size(ChatInputContextRingSize))
        }
    }
}

/**
 * 操作位 overlay：几何与 COUI MessageInputBar 一致（胶囊内 16dp 边距、28dp 顶部留白、底部 16dp+导航栏），
 * 并复用上层同一份 presence/textStart/textEnd 动画值；AnimatedContent 负责图标/听写/圆环淡入淡出 + 0.8↔1 缩放。
 */
@Composable
private fun ChatInputActionOverlays(
    leadingState: ChatInputLeadingOverlay,
    trailingState: ChatInputTrailingOverlay,
    primaryState: ChatInputPrimaryOverlay,
    leadingPressed: Boolean,
    trailingPressed: Boolean,
    primaryPressed: Boolean,
    primaryPresence: Float,
    textStart: Dp,
    textEnd: Dp,
    remainingNavBottomPx: Int,
    contentColor: Color,
    contextUsage: AgentContextUsageUi,
    dictation: SpeechInputController,
    isCompacting: Boolean,
    holdCancelling: Boolean,
    onHoldCancellingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    Box(
        modifier = modifier.padding(
            start = ChatInputCapsuleHorizontalMargin,
            top = ChatInputSurfaceTopInset,
            end = ChatInputCapsuleHorizontalMargin,
            bottom = ChatInputSurfaceBottomInset + with(density) { remainingNavBottomPx.toDp() },
        ),
    ) {
        // 前置槽位：裁剪宽度随 textStart 动画展开，与 COUI 的 leading 容器一致。
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .width(textStart)
                .height(ChatInputCapsuleMinHeight)
                .clipToBounds(),
        ) {
            AnimatedContent(
                targetState = leadingState,
                transitionSpec = { chatInputSlotTransitionSpec() },
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .wrapContentSize(Alignment.BottomStart, unbounded = true)
                    .padding(start = ChatInputLeadingActionStart, bottom = ChatInputLeadingActionBottom)
                    .size(ChatInputLeadingActionSize),
                label = "chat_input_leading_slot",
            ) { state ->
                when (state) {
                    ChatInputLeadingOverlay.Attach -> ChatInputSlotIcon(
                        icon = EtaIcons.Add,
                        tint = contentColor,
                        modifier = Modifier.size(ChatInputLeadingActionSize),
                        pressed = leadingPressed,
                    )
                    ChatInputLeadingOverlay.CancelEdit -> ChatInputSlotIcon(
                        icon = EtaIcons.Close1,
                        tint = contentColor,
                        modifier = Modifier.size(ChatInputLeadingActionSize),
                        pressed = leadingPressed,
                    )
                    ChatInputLeadingOverlay.ContextRing -> ChatInputSlotRing(
                        usage = contextUsage,
                        tint = contentColor,
                        modifier = Modifier.size(ChatInputLeadingActionSize),
                        pressed = leadingPressed,
                    )
                }
            }
        }
        // 尾部 + 主操作槽位：共享 textEnd 裁剪区；尾部随主操作 presence 向左让位 38dp。
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .width(textEnd)
                .height(ChatInputCapsuleMinHeight)
                .clipToBounds(),
        ) {
            AnimatedContent(
                targetState = trailingState,
                transitionSpec = { chatInputSlotTransitionSpec() },
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .wrapContentSize(Alignment.BottomEnd, unbounded = true)
                    .padding(end = ChatInputActionsEnd, bottom = ChatInputActionsBottom)
                    .offset(x = chatInputTrailingActionOffsetX(primaryPresence))
                    .size(ChatCapsuleActionSize),
                label = "chat_input_trailing_slot",
            ) { state ->
                when (state) {
                    ChatInputTrailingOverlay.Stop -> ChatInputSlotIcon(
                        icon = EtaIcons.Close1,
                        tint = contentColor,
                        modifier = Modifier.size(ChatCapsuleActionSize),
                        pressed = trailingPressed,
                    )
                    ChatInputTrailingOverlay.ContextRing -> ChatInputSlotRing(
                        usage = contextUsage,
                        tint = contentColor,
                        modifier = Modifier.size(ChatCapsuleActionSize),
                        pressed = trailingPressed,
                    )
                    ChatInputTrailingOverlay.None -> Unit
                }
            }
            AnimatedContent(
                targetState = primaryState,
                transitionSpec = { chatInputSlotTransitionSpec() },
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .wrapContentSize(Alignment.BottomEnd, unbounded = true)
                    .padding(end = ChatInputActionsEnd, bottom = ChatInputActionsBottom)
                    .size(ChatCapsuleActionSize),
                label = "chat_input_primary_slot",
            ) { state ->
                when (state) {
                    ChatInputPrimaryOverlay.Send -> ChatInputSlotIcon(
                        icon = EtaIcons.Send,
                        tint = contentColor,
                        modifier = Modifier.size(ChatCapsuleActionSize),
                        pressed = primaryPressed,
                    )
                    ChatInputPrimaryOverlay.Stop -> ChatInputSlotIcon(
                        icon = EtaIcons.Close1,
                        tint = contentColor,
                        modifier = Modifier.size(ChatCapsuleActionSize),
                        pressed = primaryPressed,
                    )
                    ChatInputPrimaryOverlay.ContextRing -> ChatInputSlotRing(
                        usage = contextUsage,
                        tint = contentColor,
                        modifier = Modifier.size(ChatCapsuleActionSize),
                        pressed = primaryPressed,
                    )
                    // 仅当前语音槽位挂载真实 SpeechDictationButton；退场阶段改为无手势的纯视觉图标，
                    // 避免顶层淡出的 pointerInput 节点在 280ms 过渡期间拦截下方新发送/停止按钮的点击命中。
                    // 退场图标沿用与语音按钮相同的 24dp glyph 与 content 色调，交叉过渡中尺寸不跳变。
                    ChatInputPrimaryOverlay.Speech -> if (state == primaryState) {
                        SpeechDictationButton(
                            controller = dictation,
                            enabled = !isCompacting,
                            holdCancelling = holdCancelling,
                            onHoldCancellingChange = onHoldCancellingChange,
                            includeSemantics = false,
                            contentColor = contentColor,
                        )
                    } else {
                        ChatInputSlotIcon(
                            icon = EtaIcons.Mic,
                            tint = contentColor,
                            modifier = Modifier.size(ChatCapsuleActionSize),
                            interactive = false,
                        )
                    }
                    ChatInputPrimaryOverlay.None -> Unit
                }
            }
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
