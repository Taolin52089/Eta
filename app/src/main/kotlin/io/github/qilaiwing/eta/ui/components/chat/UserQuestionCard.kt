package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.tasklist.TaskListItemSnapshot
import io.github.qilaiwing.eta.agent.tasklist.TaskListItemStatus
import io.github.qilaiwing.eta.agent.userform.AskUserQuestionToolCatalog
import io.github.qilaiwing.eta.agent.userform.PendingInputBroker
import io.github.qilaiwing.eta.agent.userform.UserFormActivityPayload
import io.github.qilaiwing.eta.agent.userform.UserFormAnswer
import io.github.qilaiwing.eta.agent.userform.UserFormLiveState
import io.github.qilaiwing.eta.agent.userform.UserFormLimits
import io.github.qilaiwing.eta.agent.userform.UserFormQuestion
import io.github.qilaiwing.eta.agent.userform.UserFormSpec
import io.github.qilaiwing.eta.agent.userform.UserFormState
import io.github.qilaiwing.eta.agent.userform.userFormOptionDisplayLabel
import io.github.qilaiwing.eta.agent.userform.userFormOptionLetter
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.components.chat.shell.rememberFlatChatPalette
import io.github.qilaiwing.eta.ui.components.iconForTool
import io.github.qilaiwing.eta.ui.model.AgentChatMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi
import kotlin.math.min
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Annotation
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val DefaultOverlayMaxHeight: Dp = 360.dp

@Serializable
internal data class QuestionDraft(
    val selected: List<String> = emptyList(),
    val otherActive: Boolean = false,
    val otherText: String = "",
    val noteExpanded: Boolean = false,
    val note: String = "",
)

private val questionDraftsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private val QuestionDraftsSaver: Saver<Map<String, QuestionDraft>, String> = Saver(
    save = { drafts -> runCatching { questionDraftsJson.encodeToString(drafts) }.getOrNull() },
    restore = { raw ->
        runCatching { questionDraftsJson.decodeFromString<Map<String, QuestionDraft>>(raw) }.getOrNull()
    },
)

/**
 * 当前会话中等待用户填写的 ask_user_question 表单消息。
 *
 * 非阻塞流程下工具已以 awaiting_user 正常返回（ToolFinished success -> message.status=Success，
 * payload.state=awaiting_user）。只在以下条件同时满足时返回最新表单：
 * - 当前会话没有正在运行的 run（调用方传入 isStreaming / UI 层在 streaming 时隐藏）；
 * - 最新一条 ask_user_question 消息仍是 awaiting_user 成功态，未被终态/取消覆盖；
 * - 本地 Broker 没有已落定的终态。
 * 表单没有自动超时。展示依据是持久化消息载荷，因此进程重启/切换会话很久后仍可恢复填写。
 */
internal fun findActiveUserFormMessage(
    messages: List<AgentChatMessageUi>,
    liveStates: Map<String, UserFormLiveState>,
    isStreaming: Boolean = false,
): ToolActivityMessageUi? {
    if (isStreaming) return null
    // 只关心当前会话里最新的候选表单；最新一条已终态时不能回退显示更早的陈旧 pending。
    val message = messages.lastOrNull { item ->
        item is ToolActivityMessageUi && item.toolName == AskUserQuestionToolCatalog.TOOL_NAME
    } as? ToolActivityMessageUi ?: return null
    if (message.status != ToolActivityStatusUi.Success) return null
    val payload = UserFormActivityPayload.decode(message.command) ?: return null
    if (payload.state != UserFormState.PENDING) return null
    val live = liveStates[payload.requestId]
    if (live != null && live.state.isTerminal) return null
    return message
}

@Composable
internal fun rememberActiveUserFormMessage(
    messages: List<AgentChatMessageUi>,
    broker: PendingInputBroker = PendingInputBroker.get(),
    isStreaming: Boolean = false,
): ToolActivityMessageUi? {
    val liveStates by broker.states.collectAsState()
    return remember(messages, liveStates, isStreaming) {
        findActiveUserFormMessage(messages, liveStates, isStreaming = isStreaming)
    }
}

/**
 * 计算底部候选表单浮层的最大可拖拽/可用高度：
 * - 不遮挡输入栏、Dock 与任务清单（bottomChromeHeightPx）；
 * - 预留 IME 高度与顶部安全边距，键盘弹出时收缩而不是把输入栏顶出屏幕；
 * - 同时不超过窗口高度的 88%（可用空间更大时也保留顶部安全区），内容超出时由表单内部滚动。
 */
internal fun computeUserFormOverlayMaxHeight(
    windowHeightPx: Int,
    imeBottomPx: Int,
    bottomChromeHeightPx: Int,
    density: Float,
    topReserveDp: Float = 16f,
    maxWindowFraction: Float = UserFormCardStyle.MAX_WINDOW_FRACTION,
): Dp {
    if (windowHeightPx <= 0 || density <= 0f) return DefaultOverlayMaxHeight
    val ime = imeBottomPx.coerceIn(0, windowHeightPx)
    val chrome = bottomChromeHeightPx.coerceIn(0, windowHeightPx)
    val topReservePx = topReserveDp * density
    val availablePx = (windowHeightPx - ime - chrome - topReservePx).coerceAtLeast(0f)
    val fractionCapPx = windowHeightPx * maxWindowFraction.coerceIn(0.1f, 0.95f)
    return (min(availablePx, fractionCapPx) / density).dp
}

/** 拖拽最小高度：默认 200dp，但可用空间不足时跟随最大高度钳制，保证不压坏标题/操作区。 */
internal fun computeUserFormMinHeight(maxHeight: Dp): Dp =
    minOf(UserFormCardStyle.MIN_DRAG_HEIGHT, maxHeight.coerceAtLeast(0.dp)).coerceAtLeast(0.dp)

internal fun clampUserFormHeight(height: Dp, minHeight: Dp, maxHeight: Dp): Dp {
    val upper = maxHeight.coerceAtLeast(0.dp)
    val lower = minOf(minHeight, upper).coerceAtLeast(0.dp)
    return height.coerceIn(lower, upper)
}

/**
 * 顶部拖拽把手换算：向上拖（dragDeltaPx<0）变高，向下拖变矮，并钳制在 [minHeight, maxHeight]。
 * density<=0 时仅返回当前高度钳制值，避免异常测量导致除零。
 */
internal fun resizeUserFormHeight(
    currentHeight: Dp,
    dragDeltaPx: Float,
    density: Float,
    minHeight: Dp,
    maxHeight: Dp,
): Dp {
    if (density <= 0f) return clampUserFormHeight(currentHeight, minHeight, maxHeight)
    val nextHeightPx = currentHeight.value * density - dragDeltaPx
    return clampUserFormHeight((nextHeightPx / density).dp, minHeight, maxHeight)
}

/**
 * 底部输入栏上方的悬浮候选表单（与实时任务清单同一放置层）。
 *
 * - 只在 run 结束后由 AgentChatBody/AgentChatBottomBar 展示；本组件只接受 awaiting 成功态载荷；
 * - 默认折叠为一行摘要条（图标 + 标题/问题数 + 状态 + 折叠箭头），点击展开完整表单；
 * - 折叠/展开状态按 requestId rememberSaveable，新请求默认折叠；
 * - 草稿状态提升到卡片层并 rememberSaveable，折叠再展开不丢选项/其他输入/备注；
 * - 展示依据为消息载荷 awaiting_user（无自动超时）；首次出现时通过 broker.adopt 恢复待填写状态；
 * - 使用输入栏同一玻璃容器材质与 glassBackdrop；展开可拖拽调整高度，内部问题区 verticalScroll，操作区固定；
 * - 提交/跳过/取消后立即消失，通过 [onResolved] 通知上层更新消息载荷/发送答案消息，不闪回。
 */
@Composable
internal fun UserQuestionFormOverlay(
    message: ToolActivityMessageUi,
    modifier: Modifier = Modifier,
    broker: PendingInputBroker = PendingInputBroker.get(),
    glassBackdrop: Backdrop? = null,
    maxHeight: Dp = DefaultOverlayMaxHeight,
    focusRequestId: String? = null,
    onFocusHandled: () -> Unit = {},
    onResolved: ((UserFormLiveState) -> Unit)? = null,
) {
    val payload = remember(message.command) { UserFormActivityPayload.decode(message.command) } ?: return
    val liveStates by broker.states.collectAsState()
    val liveState = liveStates[payload.requestId]
    var localTerminal by remember(payload.requestId) { mutableStateOf<UserFormState?>(null) }
    val awaiting = message.status == ToolActivityStatusUi.Success && payload.state == UserFormState.PENDING
    val liveTerminal = liveState?.state?.takeIf { it.isTerminal }
    val spec = payload.spec ?: liveState?.spec
    if (
        localTerminal != null ||
        !awaiting ||
        liveTerminal != null ||
        spec == null ||
        spec.questions.isEmpty()
    ) {
        return
    }
    LaunchedEffect(payload.requestId, payload.spec, message.status) {
        if (message.status == ToolActivityStatusUi.Success && payload.state == UserFormState.PENDING) {
            broker.adopt(payload)
        }
    }
    val interactive = liveState?.state == null || liveState?.state == UserFormState.PENDING
    UserFormOverlayCard(
        payload = payload,
        spec = spec,
        interactive = interactive,
        broker = broker,
        glassBackdrop = glassBackdrop,
        maxHeight = maxHeight,
        autoExpand = focusRequestId != null && focusRequestId == payload.requestId,
        onAutoExpandHandled = onFocusHandled,
        onResolved = { state -> onResolved?.invoke(state) },
        onStale = {
            localTerminal = localTerminal ?: UserFormState.UNAVAILABLE
            // 无法在 Broker 中再次确认活动条目时，把消息流收敛为不可用摘要并持久化。
            onResolved?.invoke(
                UserFormLiveState.fromPayload(payload).copy(state = UserFormState.UNAVAILABLE),
            )
        },
        modifier = modifier,
    )
}

private sealed interface UserFormMessageDisplay {
    data object Hidden : UserFormMessageDisplay
    data object Fallback : UserFormMessageDisplay
    data class Summary(
        val payload: UserFormActivityPayload,
        val spec: UserFormSpec?,
        val state: UserFormState,
        val answers: List<UserFormAnswer>,
    ) : UserFormMessageDisplay
}

private fun resolveUserFormMessage(
    message: ToolActivityMessageUi,
    liveStates: Map<String, UserFormLiveState>,
): UserFormMessageDisplay {
    val payload = UserFormActivityPayload.decode(message.command) ?: return UserFormMessageDisplay.Fallback
    val liveState = liveStates[payload.requestId]
    val liveStateValue = liveState?.state
    // awaiting_user 表单一律隐藏（运行中不打断；run 结束后由底部浮层独占交互）；无自动超时。
    val awaitingPending = payload.state == UserFormState.PENDING &&
        message.status == ToolActivityStatusUi.Success &&
        (liveState == null || liveStateValue == UserFormState.PENDING)
    val runningPending = payload.state == UserFormState.PENDING &&
        message.status == ToolActivityStatusUi.Running &&
        (liveState == null || liveStateValue == UserFormState.PENDING)
    if (awaitingPending || runningPending) return UserFormMessageDisplay.Hidden

    val resolvedState: UserFormState = when {
        liveStateValue?.isTerminal == true -> liveStateValue
        payload.state.isTerminal -> payload.state
        else -> UserFormState.UNAVAILABLE
    }
    val spec = payload.spec ?: liveState?.spec
    val answers = when {
        resolvedState == UserFormState.ANSWERED && liveState?.state == UserFormState.ANSWERED ->
            liveState.answers
        payload.state == UserFormState.ANSWERED -> payload.answers
        liveState != null && liveState.answers.isNotEmpty() -> liveState.answers
        else -> payload.answers
    }
    return UserFormMessageDisplay.Summary(payload, spec, resolvedState, answers)
}

/**
 * 消息流中的 ask_user_question 条目（直接渲染路径/历史独立条目）：
 * - awaiting_user / 运行中时隐藏（运行中不打断，结束后由底部浮层独占交互）；
 * - 提交/跳过/取消或历史恢复后收纳为任务清单同款折叠摘要卡（默认折叠，点击展开答案详情）；
 * - 正常时间线会把终态摘要纳入“工作过程”折叠组，由 [UserQuestionWorkStepNode] 渲染，不再在组外重复。
 */
@Composable
internal fun UserQuestionMessageItem(
    message: ToolActivityMessageUi,
    modifier: Modifier = Modifier,
    broker: PendingInputBroker = PendingInputBroker.get(),
) {
    val liveStates by broker.states.collectAsState()
    val display = remember(message, liveStates) { resolveUserFormMessage(message, liveStates) }
    when (val resolved = display) {
        UserFormMessageDisplay.Hidden -> Unit
        UserFormMessageDisplay.Fallback -> UserFormFallbackSummary(modifier = modifier)
        is UserFormMessageDisplay.Summary -> UserFormSummaryCard(
            payload = resolved.payload,
            spec = resolved.spec,
            state = resolved.state,
            answers = resolved.answers,
            embeddedInWorkProcess = false,
            modifier = modifier,
        )
    }
}

/**
 * “工作过程/思考”时间线中的候选表单节点：折叠组收起时随之隐藏，展开后以时间线工具节点 +
 * 任务清单同款折叠行呈现，可再次点开答案详情；pending 阶段不占用任何行。
 */
@Composable
internal fun UserQuestionWorkStepNode(
    message: ToolActivityMessageUi,
    isLast: Boolean,
    broker: PendingInputBroker = PendingInputBroker.get(),
) {
    val liveStates by broker.states.collectAsState()
    val display = remember(message, liveStates) { resolveUserFormMessage(message, liveStates) }
    when (val resolved = display) {
        UserFormMessageDisplay.Hidden -> Unit
        UserFormMessageDisplay.Fallback -> WorkTimelineNode(
            icon = iconForTool(message.toolName),
            tone = message.status.nodeTone(),
            isLast = isLast,
        ) {
            UserFormFallbackSummary(embeddedInWorkProcess = true)
        }
        is UserFormMessageDisplay.Summary -> WorkTimelineNode(
            icon = iconForTool(message.toolName),
            tone = message.status.nodeTone(),
            isLast = isLast,
        ) {
            UserFormSummaryCard(
                payload = resolved.payload,
                spec = resolved.spec,
                state = resolved.state,
                answers = resolved.answers,
                embeddedInWorkProcess = true,
            )
        }
    }
}

@Composable
private fun UserFormOverlayCard(
    payload: UserFormActivityPayload,
    spec: UserFormSpec,
    interactive: Boolean,
    broker: PendingInputBroker,
    glassBackdrop: Backdrop?,
    maxHeight: Dp,
    autoExpand: Boolean,
    onAutoExpandHandled: () -> Unit,
    onResolved: (UserFormLiveState) -> Unit,
    onStale: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val palette = rememberFlatChatPalette()
    val scrollState = rememberScrollState()
    val imeVisible = WindowInsets.isImeVisible
    val onExpandItem = LocalOnChatItemExpand.current
    var expanded by rememberSaveable(payload.requestId) { mutableStateOf(false) }
    // 草稿提升到折叠条/卡片层：折叠时问题区离开组合，已选/其他/备注状态仍保留。
    var drafts by rememberSaveable(payload.requestId, stateSaver = QuestionDraftsSaver) {
        mutableStateOf(spec.questions.associate { it.id to QuestionDraft() })
    }
    var submitting by remember(payload.requestId) { mutableStateOf(false) }
    var actionFailed by remember(payload.requestId) { mutableStateOf(false) }
    val invalidIds = remember(spec, drafts) {
        spec.questions.filterTo(mutableSetOf()) { question ->
            !isDraftValid(question, drafts[question.id] ?: QuestionDraft())
        }.mapTo(mutableSetOf()) { it.id }
    }
    val canSubmit = interactive && !submitting && invalidIds.isEmpty() && drafts.isNotEmpty()
    val submitLabel = spec.submitLabel?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.user_form_submit)
    val skipLabel = stringResource(R.string.user_form_skip)
    val cancelLabel = stringResource(R.string.user_form_cancel)
    val cancelDescription = stringResource(R.string.user_form_cancel_description)
    val submittingLabel = stringResource(R.string.user_form_submitting)
    val expandLabel = stringResource(R.string.user_form_expand)
    val collapseLabel = stringResource(R.string.user_form_collapse)
    val headerTitle = spec.title?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.user_form_title_default)
    val questionCountText = pluralStringResource(
        R.plurals.trace_arg_ask_user_question_questions,
        spec.questions.size,
        spec.questions.size,
    )
    val headerSummary = stringResource(R.string.user_form_header_summary, headerTitle, questionCountText)
    val pendingStateLabel = stringResource(R.string.user_form_state_pending)
    val chevronDescription = if (expanded) collapseLabel else expandLabel
    val density = LocalDensity.current
    // 用户手动拖拽高度按 requestId 记住；0 表示未手动拖拽，沿用自适应默认高度。
    var resizedHeightDp by rememberSaveable(payload.requestId) { mutableFloatStateOf(0f) }
    var measuredHeightPx by remember { mutableIntStateOf(0) }
    val minExpandedHeight = computeUserFormMinHeight(maxHeight)
    val maxExpandedHeight = maxHeight.coerceAtLeast(0.dp).coerceAtLeast(minExpandedHeight)
    val defaultExpandedMaxHeight = minOf(maxExpandedHeight, UserFormCardStyle.DEFAULT_EXPANDED_MAX_HEIGHT)
        .coerceAtLeast(minExpandedHeight)
    val clampedResizedHeight = if (resizedHeightDp > 0f) {
        clampUserFormHeight(resizedHeightDp.dp, minExpandedHeight, maxExpandedHeight)
    } else {
        null
    }
    val usingResizedHeight = expanded && clampedResizedHeight != null
    // 从等待填写通知点按回到会话时自动展开对应表单（用户之后仍可手动收起）。
    LaunchedEffect(autoExpand, payload.requestId) {
        if (autoExpand) {
            if (!expanded) {
                onExpandItem()
                expanded = true
            }
            onAutoExpandHandled()
        }
    }

    fun updateDraft(questionId: String, next: QuestionDraft) {
        drafts = drafts + (questionId to next)
    }

    fun answersFromDrafts(): List<UserFormAnswer> = spec.questions.map { question ->
        val draft = drafts[question.id] ?: QuestionDraft()
        val otherText = if (question.allowOther && draft.otherActive) draft.otherText.trim() else ""
        val note = if (question.allowNote) draft.note.trim() else ""
        UserFormAnswer(
            questionId = question.id,
            selected = draft.selected,
            otherText = otherText,
            note = note,
        )
    }

    fun ensureBrokerPending() {
        if (broker.stateOf(payload.requestId) == null) broker.adopt(payload)
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (expanded) {
                        if (clampedResizedHeight != null) {
                            Modifier.height(clampedResizedHeight)
                        } else {
                            Modifier.heightIn(max = defaultExpandedMaxHeight)
                        }
                    } else {
                        Modifier
                    },
                )
                .onSizeChanged { measuredHeightPx = it.height }
                .userFormGlassSurface(glassBackdrop = glassBackdrop, isDark = palette.isDark),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .clip(
                        RoundedCornerShape(
                            topStart = UserFormCardStyle.CornerRadius,
                            topEnd = UserFormCardStyle.CornerRadius,
                        ),
                    )
                    .clickable(role = Role.Button) {
                        val next = !expanded
                        if (next) onExpandItem()
                        expanded = next
                    }
                    .semantics {
                        contentDescription = headerSummary
                        stateDescription = if (expanded) collapseLabel else expandLabel
                    }
                    .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Annotation),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = colors.primary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                ShimmerText(
                    text = headerSummary,
                    active = false,
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                UserFormStateBadge(label = pendingStateLabel, highlighted = true)
                ExpandChevron(
                    expanded = expanded,
                    contentDescription = chevronDescription,
                    modifier = Modifier.padding(start = 6.dp, end = 4.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                modifier = if (usingResizedHeight) Modifier.weight(1f) else Modifier,
                enter = ExpandDownEnter,
                exit = CollapseUpExit,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (usingResizedHeight) Modifier.fillMaxHeight() else Modifier),
                ) {
                    UserFormResizeHandle(
                        currentHeight = clampedResizedHeight ?: run {
                            val measuredDp = if (measuredHeightPx > 0 && density.density > 0f) {
                                (measuredHeightPx / density.density).dp
                            } else {
                                minExpandedHeight
                            }
                            clampUserFormHeight(measuredDp, minExpandedHeight, defaultExpandedMaxHeight)
                        },
                        minHeight = minExpandedHeight,
                        maxHeight = maxExpandedHeight,
                        onHeightChange = { nextHeight ->
                            resizedHeightDp = clampUserFormHeight(
                                nextHeight,
                                minExpandedHeight,
                                maxExpandedHeight,
                            ).value
                        },
                    )
                    WorkProcessCardDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = usingResizedHeight)
                            .verticalScroll(scrollState)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        spec.questions.forEach { question ->
                            UserFormQuestionSection(
                                question = question,
                                draft = drafts[question.id] ?: QuestionDraft(),
                                interactive = interactive,
                                invalid = question.id in invalidIds,
                                imeVisible = imeVisible,
                                maxHeight = maxHeight,
                                onDraftChange = { next -> updateDraft(question.id, next) },
                            )
                        }
                        if (actionFailed) {
                            Text(
                                text = stringResource(R.string.user_form_submit_rejected),
                                style = MiuixTheme.textStyles.footnote2.copy(
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                ),
                                color = colors.error,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, top = 2.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UserFormActionButton(
                            label = cancelLabel,
                            tone = UserFormActionRoles.Cancel,
                            enabled = interactive && !submitting,
                            onClick = {
                                if (submitting) return@UserFormActionButton
                                actionFailed = false
                                ensureBrokerPending()
                                val cancelled = broker.cancel(payload.requestId)
                                if (cancelled) {
                                    broker.stateOf(payload.requestId)?.let(onResolved)
                                } else {
                                    val live = broker.states.value[payload.requestId]
                                    if (live?.state?.isTerminal == true) {
                                        onResolved(live)
                                    } else if (live == null || live.state == UserFormState.PENDING) {
                                        onStale()
                                    }
                                }
                            },
                            contentDescription = cancelDescription,
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        if (spec.allowSkip) {
                            UserFormActionButton(
                                label = skipLabel,
                                tone = UserFormActionRoles.Skip,
                                enabled = interactive && !submitting,
                                onClick = {
                                    if (submitting) return@UserFormActionButton
                                    actionFailed = false
                                    submitting = true
                                    ensureBrokerPending()
                                    when (val outcome = broker.skip(payload.requestId)) {
                                        is PendingInputBroker.SubmitOutcome.Accepted -> {
                                            onResolved(outcome.state)
                                        }
                                        is PendingInputBroker.SubmitOutcome.Rejected -> {
                                            submitting = false
                                            if (outcome.code == "NOT_PENDING" || outcome.code == "ALREADY_SETTLED") {
                                                val live = broker.stateOf(payload.requestId)
                                                if (live?.state?.isTerminal == true) {
                                                    onResolved(live)
                                                } else {
                                                    onStale()
                                                }
                                            } else {
                                                actionFailed = true
                                            }
                                        }
                                    }
                                },
                                contentDescription = skipLabel,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        UserFormActionButton(
                            label = submitLabel,
                            tone = UserFormActionRoles.Submit,
                            enabled = canSubmit,
                            loading = submitting,
                            loadingDescription = submittingLabel,
                            onClick = {
                                if (!canSubmit || submitting) return@UserFormActionButton
                                actionFailed = false
                                submitting = true
                                ensureBrokerPending()
                                when (val outcome = broker.submit(payload.requestId, answersFromDrafts())) {
                                    is PendingInputBroker.SubmitOutcome.Accepted -> {
                                        onResolved(outcome.state)
                                    }
                                    is PendingInputBroker.SubmitOutcome.Rejected -> {
                                        submitting = false
                                        if (outcome.code == "NOT_PENDING" || outcome.code == "ALREADY_SETTLED") {
                                            val live = broker.stateOf(payload.requestId)
                                            if (live?.state?.isTerminal == true) {
                                                onResolved(live)
                                            } else {
                                                onStale()
                                            }
                                        } else {
                                            actionFailed = true
                                        }
                                    }
                                }
                            },
                            contentDescription = submitLabel,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 展开态顶部拖拽把手：独立的竖向拖拽区域，与问题区 verticalScroll 分离，不抢滚动手势。
 * 向上拖变高、向下拖变矮；高度由上层按 [minHeight, maxHeight] 钳制并 rememberSaveable。
 */
@Composable
private fun UserFormResizeHandle(
    currentHeight: Dp,
    minHeight: Dp,
    maxHeight: Dp,
    onHeightChange: (Dp) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val density = LocalDensity.current.density
    val handleDescription = stringResource(R.string.user_form_resize_handle)
    val heightState = stringResource(R.string.user_form_resize_state, currentHeight.value.roundToInt())
    var dragHeightPx by remember { mutableFloatStateOf(0f) }
    val minPx = minHeight.value * density
    val maxPx = maxHeight.value * density
    val dragState = rememberDraggableState { deltaPx ->
        val startPx = if (dragHeightPx > 0f) dragHeightPx else currentHeight.value * density
        val nextPx = (startPx - deltaPx).coerceIn(minOf(minPx, maxPx), maxOf(minPx, maxPx))
        dragHeightPx = nextPx
        if (density > 0f) {
            onHeightChange((nextPx / density).dp)
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(UserFormCardStyle.ResizeHandleHeight)
            .draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStarted = { dragHeightPx = currentHeight.value * density },
                onDragStopped = { dragHeightPx = 0f },
            )
            .semantics {
                contentDescription = handleDescription
                stateDescription = heightState
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(UserFormCardStyle.ResizeHandleWidth)
                .height(4.dp)
                .clip(CircleShape)
                .background(colors.onSurfaceVariantSummary.copy(alpha = 0.45f)),
        )
    }
}

@Composable
private fun UserFormQuestionSection(
    question: UserFormQuestion,
    draft: QuestionDraft,
    interactive: Boolean,
    invalid: Boolean,
    imeVisible: Boolean,
    maxHeight: Dp,
    onDraftChange: (QuestionDraft) -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val palette = rememberFlatChatPalette()
    val recommendedOption = question.recommendedOptionId?.let { optionId ->
        question.options.firstOrNull { it.id == optionId }
    }
    val recommendedIndex = if (recommendedOption != null) {
        question.options.indexOf(recommendedOption)
    } else {
        -1
    }
    val recommendedLetter = userFormOptionLetter(recommendedIndex)
    val otherFocusRequester = remember(question.id) { FocusRequester() }
    val noteFocusRequester = remember(question.id) { FocusRequester() }
    val otherBringIntoView = remember(question.id) { BringIntoViewRequester() }
    val noteBringIntoView = remember(question.id) { BringIntoViewRequester() }
    var otherFocused by remember(question.id) { mutableStateOf(false) }
    var noteFocused by remember(question.id) { mutableStateOf(false) }
    val hintStyle = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp, lineHeight = 16.sp)

    LaunchedEffect(draft.otherActive) {
        if (draft.otherActive && interactive) {
            runCatching { otherFocusRequester.requestFocus() }
            runCatching { otherBringIntoView.bringIntoView() }
        }
    }
    LaunchedEffect(draft.noteExpanded) {
        if (draft.noteExpanded && interactive) {
            runCatching { noteFocusRequester.requestFocus() }
            runCatching { noteBringIntoView.bringIntoView() }
        }
    }
    // IME 弹出/收起或浮层因键盘收缩高度时，重新把当前焦点输入框滚到可见区域。
    LaunchedEffect(draft.otherActive, otherFocused, imeVisible, maxHeight) {
        if (draft.otherActive && otherFocused) {
            runCatching { otherBringIntoView.bringIntoView() }
        }
    }
    LaunchedEffect(draft.noteExpanded, noteFocused, imeVisible, maxHeight) {
        if (draft.noteExpanded && noteFocused) {
            runCatching { noteBringIntoView.bringIntoView() }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (question.header.isNotBlank()) {
            Text(
                text = question.header,
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                ),
                color = palette.textSecondary,
            )
        }
        Row(verticalAlignment = Alignment.Top) {
            Text(
                text = question.question,
                style = MiuixTheme.textStyles.body2.copy(
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                ),
                color = palette.textPrimary,
                modifier = Modifier.weight(1f),
            )
            if (question.multiSelect && question.options.isNotEmpty()) {
                Spacer(modifier = Modifier.width(8.dp))
                val countText = if (question.maxSelections < question.options.size) {
                    stringResource(
                        R.string.user_form_selected_count_limited,
                        draft.selected.size,
                        question.maxSelections,
                    )
                } else {
                    stringResource(R.string.user_form_selected_count, draft.selected.size)
                }
                Text(
                    text = countText,
                    style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp),
                    color = palette.textSecondary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (question.description.isNotBlank()) {
            Text(
                text = question.description,
                style = MiuixTheme.textStyles.footnote2.copy(fontSize = 12.sp, lineHeight = 17.sp),
                color = palette.textSecondary,
            )
        }
        if (recommendedOption != null) {
            UserFormRecommendationNote(
                letter = recommendedLetter,
                optionLabel = recommendedOption.label,
                reason = question.recommendationReason,
            )
        }
        if (invalid) {
            val otherText = if (question.allowOther && draft.otherActive) draft.otherText.trim() else ""
            val hint = when {
                draft.selected.size < question.minSelections ->
                    stringResource(R.string.user_form_min_selection_hint, question.minSelections)
                question.required && draft.selected.isEmpty() && otherText.isEmpty() ->
                    stringResource(R.string.user_form_required_hint)
                else -> null
            }
            if (hint != null) {
                Text(
                    text = hint,
                    style = hintStyle,
                    color = colors.error,
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            question.options.forEachIndexed { optionIndex, option ->
                val selected = option.id in draft.selected
                val limitReached = question.multiSelect &&
                    !selected &&
                    draft.selected.size >= question.maxSelections
                val recommended = option.id == question.recommendedOptionId
                UserFormOptionRow(
                    label = option.label,
                    description = option.description,
                    selected = selected,
                    multiSelect = question.multiSelect,
                    enabled = interactive && !limitReached,
                    limitReached = limitReached,
                    letter = userFormOptionLetter(optionIndex).orEmpty(),
                    recommended = recommended,
                    onClick = {
                        if (!interactive) return@UserFormOptionRow
                        val next = if (question.multiSelect) {
                            val updated = if (selected) {
                                draft.selected - option.id
                            } else if (draft.selected.size < question.maxSelections) {
                                draft.selected + option.id
                            } else {
                                draft.selected
                            }
                            draft.copy(selected = updated)
                        } else {
                            draft.copy(
                                selected = listOf(option.id),
                                otherActive = false,
                                otherText = "",
                            )
                        }
                        onDraftChange(next)
                    },
                )
            }
            if (question.allowOther) {
                UserFormOptionRow(
                    label = stringResource(R.string.user_form_other),
                    description = "",
                    selected = draft.otherActive,
                    multiSelect = question.multiSelect,
                    enabled = interactive,
                    onClick = {
                        if (!interactive) return@UserFormOptionRow
                        val next = if (question.multiSelect) {
                            val active = !draft.otherActive
                            draft.copy(
                                otherActive = active,
                                otherText = if (active) draft.otherText else "",
                            )
                        } else {
                            draft.copy(
                                selected = emptyList(),
                                otherActive = true,
                            )
                        }
                        onDraftChange(next)
                    },
                )
                if (draft.otherActive) {
                    val noteReserve = if (question.allowNote) draft.note.length else 0
                    UserFormInputField(
                        value = draft.otherText,
                        onValueChange = { next -> onDraftChange(draft.copy(otherText = next)) },
                        placeholder = stringResource(R.string.user_form_other_hint),
                        maxChars = (UserFormLimits.MAX_FREE_TEXT_PER_QUESTION - noteReserve).coerceAtLeast(0),
                        enabled = interactive,
                        maxLines = 4,
                        onFocusChanged = { otherFocused = it },
                        modifier = Modifier
                            .focusRequester(otherFocusRequester)
                            .bringIntoViewRequester(otherBringIntoView),
                    )
                }
            }
            if (question.allowNote) {
                val noteLabel = stringResource(
                    if (draft.noteExpanded) R.string.user_form_note_hide else R.string.user_form_note_add,
                )
                UserFormActionButton(
                    label = noteLabel,
                    tone = UserFormActionRoles.Secondary,
                    enabled = interactive,
                    onClick = {
                        if (!interactive) return@UserFormActionButton
                        onDraftChange(draft.copy(noteExpanded = !draft.noteExpanded))
                    },
                    contentDescription = noteLabel,
                )
                if (draft.noteExpanded) {
                    val otherReserve = if (question.allowOther && draft.otherActive) draft.otherText.length else 0
                    UserFormInputField(
                        value = draft.note,
                        onValueChange = { next -> onDraftChange(draft.copy(note = next)) },
                        placeholder = stringResource(R.string.user_form_note_hint),
                        maxChars = (UserFormLimits.MAX_FREE_TEXT_PER_QUESTION - otherReserve).coerceAtLeast(0),
                        enabled = interactive,
                        maxLines = 3,
                        onFocusChanged = { noteFocused = it },
                        modifier = Modifier
                            .focusRequester(noteFocusRequester)
                            .bringIntoViewRequester(noteBringIntoView),
                    )
                }
            }
        }
    }
}

/**
 * 消息流终态摘要卡：复用归档任务清单的 WorkProcessCardStyle（10dp 浅底描边、36dp 标题栏、
 * 内缩分隔线）与 TaskListItemRow；默认折叠单行摘要，点击展开每个问题与用户答案（≤220dp 滚动）。
 */
@Composable
private fun UserFormSummaryCard(
    payload: UserFormActivityPayload,
    spec: UserFormSpec?,
    state: UserFormState,
    answers: List<UserFormAnswer>,
    embeddedInWorkProcess: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val palette = rememberFlatChatPalette()
    val isDark = palette.isDark
    val faded = state == UserFormState.CANCELLED || state == UserFormState.UNAVAILABLE
    val onExpandItem = LocalOnChatItemExpand.current
    var expanded by rememberSaveable(payload.requestId) { mutableStateOf(false) }
    val stateLabel = stringResource(userFormStateLabelRes(state))
    val questionCount = spec?.questions?.size ?: answers.size
    val countText = pluralStringResource(
        R.plurals.trace_arg_ask_user_question_questions,
        questionCount,
        questionCount,
    )
    val summaryText = stringResource(R.string.user_form_archived_summary, stateLabel, countText)
    val expandLabel = stringResource(R.string.user_form_expand)
    val collapseLabel = stringResource(R.string.user_form_collapse)
    val chevronDescription = if (expanded) collapseLabel else expandLabel
    val rows = buildUserFormSummaryRows(spec, answers, state)
    val answeredCount = if (spec != null) {
        val answerByQuestion = answers.associateBy { it.questionId }
        spec.questions.count { question ->
            answerByQuestion[question.id]?.hasVisibleAnswer() == true
        }
    } else {
        answers.count { it.hasVisibleAnswer() }
    }
    val progressFraction = if (questionCount > 0) {
        (answeredCount.toFloat() / questionCount.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val statusColor = when (state) {
        UserFormState.ANSWERED -> StatusSuccess
        UserFormState.SKIPPED -> colors.primary
        else -> colors.onSurfaceVariantSummary
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (embeddedInWorkProcess) 0.dp else 20.dp,
                vertical = if (embeddedInWorkProcess) 1.dp else 3.dp,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .workProcessCardSurface(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = WorkProcessCardStyle.HeaderMinHeight)
                    .graphicsLayer(alpha = if (faded) UserFormSummaryStyle.FADED_ALPHA else 1f)
                    .clip(
                        RoundedCornerShape(
                            topStart = WorkProcessCardStyle.CornerRadius,
                            topEnd = WorkProcessCardStyle.CornerRadius,
                        ),
                    )
                    .clickable(role = Role.Button) {
                        val next = !expanded
                        if (next) onExpandItem()
                        expanded = next
                    }
                    .semantics {
                        contentDescription = summaryText
                        stateDescription = chevronDescription
                    }
                    .padding(
                        start = WorkProcessCardStyle.HeaderStartPadding,
                        end = 4.dp,
                        top = 2.dp,
                        bottom = 2.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Checklist,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = statusColor,
                )
                Spacer(modifier = Modifier.width(8.dp))
                ShimmerText(
                    text = summaryText,
                    active = false,
                    style = MiuixTheme.textStyles.footnote2,
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.weight(1f),
                )
                if (state == UserFormState.ANSWERED) {
                    Spacer(modifier = Modifier.width(8.dp))
                    MiniProgressBar(
                        fraction = progressFraction,
                        color = StatusSuccess,
                        isDark = isDark,
                    )
                }
                ExpandChevron(
                    expanded = expanded,
                    contentDescription = chevronDescription,
                    modifier = Modifier.padding(start = 6.dp, end = 4.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = ExpandDownEnter,
                exit = CollapseUpExit,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    WorkProcessCardDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = UserFormSummaryStyle.MaxDetailHeight)
                            .graphicsLayer(alpha = if (faded) UserFormSummaryStyle.FADED_ALPHA else 1f)
                            .verticalScroll(rememberScrollState())
                            .padding(
                                horizontal = WorkProcessCardStyle.ContentHorizontalPadding,
                                vertical = WorkProcessCardStyle.ContentVerticalPadding,
                            ),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        rows.forEach { item ->
                            key(item.id) {
                                TaskListItemRow(item = item, isDark = isDark)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun UserFormAnswer.hasVisibleAnswer(): Boolean =
    selected.isNotEmpty() || otherText.isNotBlank() || note.isNotBlank()

@Composable
private fun buildUserFormSummaryRows(
    spec: UserFormSpec?,
    answers: List<UserFormAnswer>,
    state: UserFormState,
): List<TaskListItemSnapshot> {
    val noAnswer = stringResource(R.string.user_form_no_answer)
    val stateSummary = stringResource(userFormStateSummaryRes(state))
    val separator = stringResource(R.string.trace_list_separator)
    val answerByQuestion = answers.associateBy { it.questionId }
    if (spec != null) {
        return spec.questions.map { question ->
            val answer = answerByQuestion[question.id]
            val hasAnswer = answer?.hasVisibleAnswer() == true
            TaskListItemSnapshot(
                id = question.id,
                title = question.question,
                status = if (state == UserFormState.ANSWERED && hasAnswer) {
                    TaskListItemStatus.COMPLETED
                } else {
                    TaskListItemStatus.PENDING
                },
                detail = summaryAnswerText(
                    spec = spec,
                    answer = answer,
                    questionId = question.id,
                    state = state,
                    noAnswer = noAnswer,
                    stateSummary = stateSummary,
                    separator = separator,
                ),
            )
        }
    }
    if (answers.isNotEmpty()) {
        return answers.map { answer ->
            TaskListItemSnapshot(
                id = answer.questionId,
                title = answer.questionId,
                status = if (state == UserFormState.ANSWERED && answer.hasVisibleAnswer()) {
                    TaskListItemStatus.COMPLETED
                } else {
                    TaskListItemStatus.PENDING
                },
                detail = summaryAnswerText(
                    spec = null,
                    answer = answer,
                    questionId = answer.questionId,
                    state = state,
                    noAnswer = noAnswer,
                    stateSummary = stateSummary,
                    separator = separator,
                ),
            )
        }
    }
    return listOf(
        TaskListItemSnapshot(
            id = "status",
            title = stringResource(userFormStateLabelRes(state)),
            status = TaskListItemStatus.PENDING,
            detail = stateSummary,
        ),
    )
}

@Composable
private fun summaryAnswerText(
    spec: UserFormSpec?,
    answer: UserFormAnswer?,
    questionId: String,
    state: UserFormState,
    noAnswer: String,
    stateSummary: String,
    separator: String,
): String {
    if (answer != null && answer.hasVisibleAnswer()) {
        val question = spec?.questions?.firstOrNull { it.id == questionId }
        val labels = mutableListOf<String>()
        answer.selected.forEach { optionId ->
            val optionIndex = question?.options?.indexOfFirst { it.id == optionId } ?: -1
            val optionLabel = question?.options?.getOrNull(optionIndex)?.label ?: optionId
            labels += if (optionIndex >= 0) {
                userFormOptionDisplayLabel(optionIndex, optionLabel)
            } else {
                optionLabel
            }
        }
        if (answer.otherText.isNotBlank()) {
            labels += stringResource(R.string.user_form_other_answer_prefix, answer.otherText)
        }
        if (answer.note.isNotBlank()) {
            labels += stringResource(R.string.user_form_note_answer_prefix, answer.note)
        }
        if (labels.isNotEmpty()) return labels.joinToString(separator)
    }
    return if (state == UserFormState.ANSWERED) noAnswer else stateSummary
}

private fun userFormStateLabelRes(state: UserFormState): Int = when (state) {
    UserFormState.ANSWERED -> R.string.user_form_state_answered
    UserFormState.SKIPPED -> R.string.user_form_state_skipped
    UserFormState.CANCELLED -> R.string.user_form_state_cancelled
    UserFormState.UNAVAILABLE -> R.string.user_form_state_unavailable
    UserFormState.PENDING -> R.string.user_form_state_pending
}

private fun userFormStateSummaryRes(state: UserFormState): Int = when (state) {
    UserFormState.SKIPPED -> R.string.user_form_summary_skipped
    UserFormState.CANCELLED -> R.string.user_form_summary_cancelled
    UserFormState.UNAVAILABLE -> R.string.user_form_summary_unavailable
    UserFormState.ANSWERED, UserFormState.PENDING -> R.string.user_form_no_answer
}

@Composable
private fun UserFormFallbackSummary(
    embeddedInWorkProcess: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (embeddedInWorkProcess) 0.dp else 20.dp,
                vertical = if (embeddedInWorkProcess) 1.dp else 3.dp,
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .workProcessCardSurface(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = WorkProcessCardStyle.HeaderMinHeight)
                    .padding(
                        start = WorkProcessCardStyle.HeaderStartPadding,
                        end = 12.dp,
                        top = 6.dp,
                        bottom = 6.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Checklist,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = colors.onSurfaceVariantSummary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.user_form_fallback_title),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                    Text(
                        text = stringResource(R.string.user_form_fallback_message),
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                        ),
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
        }
    }
}

private fun isDraftValid(question: UserFormQuestion, draft: QuestionDraft): Boolean {
    if (draft.selected.size > question.maxSelections) return false
    if (draft.selected.size < question.minSelections) return false
    val other = if (question.allowOther && draft.otherActive) draft.otherText.trim() else ""
    if (question.required && draft.selected.isEmpty() && other.isEmpty()) return false
    val otherLength = if (question.allowOther && draft.otherActive) draft.otherText.length else 0
    val noteLength = if (question.allowNote) draft.note.length else 0
    if (otherLength + noteLength > UserFormLimits.MAX_FREE_TEXT_PER_QUESTION) return false
    return true
}
