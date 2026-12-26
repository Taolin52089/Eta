package io.github.qilaiwing.eta.ui.components
import io.github.qilaiwing.eta.ui.coui.EtaIcons

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.voice.ui.EtaSpeechPhase
import io.github.qilaiwing.eta.agent.voice.ReadAloudPlaybackService
import io.github.qilaiwing.eta.agent.voice.asr.SpeechInputController
import io.github.qilaiwing.eta.agent.voice.tts.SpeechPlaybackController
import io.github.qilaiwing.eta.data.model.TtsProvider
import io.github.qilaiwing.eta.data.repository.SpeechSettingsRepository
import io.github.qilaiwing.eta.ui.MainActivity
import io.github.qilaiwing.eta.ui.model.AgentChatMessageUi
import io.github.qilaiwing.eta.ui.model.AgentMessageUi
import io.github.qilaiwing.eta.ui.model.SystemNoticeCode
import io.github.qilaiwing.eta.ui.model.SystemNoticeMessageUi
import io.github.qilaiwing.eta.ui.components.chat.AnswerActionButton
import io.github.qilaiwing.eta.ui.components.chat.ChatActionIcons
import io.github.qilaiwing.eta.ui.components.chat.ChatInputActionPressFeedbackAlpha
import io.github.qilaiwing.eta.ui.components.chat.chatInputDisabledTint
import io.github.qilaiwing.eta.ui.components.chat.chatInputPressFeedbackDiameterDp
import io.github.qilaiwing.eta.ui.components.StatusError
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random
import kotlinx.coroutines.launch
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconButton
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.etaBorder
import io.github.qilaiwing.eta.ui.coui.etaSurface
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

internal const val ACTION_SPEECH_SETTINGS = "io.github.qilaiwing.eta.OPEN_SPEECH_SETTINGS"

internal fun openSpeechSettings(context: Context) {
    context.startActivity(
        Intent(context, MainActivity::class.java).setAction(ACTION_SPEECH_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    )
}

/** 页面不可见或销毁时终止音频任务。 */
@Composable
internal fun SpeechLifecycle(onStop: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val stop by rememberUpdatedState(onStop)
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) stop() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); stop() }
    }
}

@Composable
internal fun rememberSpeechInput(
    onHoldResult: ((String) -> Unit)? = null,
    onResult: (String) -> Unit,
): SpeechInputController {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val result by rememberUpdatedState(onResult)
    val holdResult by rememberUpdatedState(onHoldResult)
    val controller = remember(context, scope) {
        SpeechInputController(
            context = context,
            scope = scope,
            onResult = { result(it) },
            onHoldResult = { recognized ->
                val handler = holdResult
                if (handler != null) handler(recognized) else result(recognized)
            },
        )
    }
    SpeechLifecycle { controller.cancel() }
    return controller
}

@Composable
internal fun rememberSpeechPermission(onGranted: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val deniedMessage = stringResource(R.string.speech_mic_permission)
    val action by rememberUpdatedState(onGranted)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) action() else Toast.makeText(context, deniedMessage, Toast.LENGTH_SHORT).show()
    }
    return {
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            action()
        } else {
            launcher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

private const val HOLD_TO_TALK_THRESHOLD_MS = 150L
private val HoldCancelMargin = 36.dp
// 磁吸位移上限 3dp：外环最大直径 42dp（半径 21dp）叠加 3dp 位移后恰好落在 48dp 槽位内，
// 同时保证斜向拖出时圆环不越过胶囊圆角。
private val HoldMaxMagneticOffset = 3.dp
private val PressDownSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 860f)
private val ReleaseSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 520f)
private val MagneticReturnSpring = spring<Float>(dampingRatio = 0.68f, stiffness = 480f)

// —— 语音听写按钮视觉规格（48dp 槽位内的 24dp 图标体系） ——
/** 根容器占满 48dp 主操作槽，提供完整命中区与唯一无障碍节点。 */
internal val SpeechDictationSlotSize: Dp = 48.dp
/** 语音 glyph 固定 24dp：按住说话/取消/识别中均不改变尺寸。 */
internal val SpeechDictationGlyphSize: Dp = 24.dp
/** 轻点激活（两步听写）的着色圆底上限 40dp。 */
internal val SpeechDictationTapContainerSize: Dp = 40.dp
/** 按住说话实心 primary 圆底 40dp。 */
internal val SpeechDictationHoldFillSize: Dp = 40.dp
/** 按住说话柔和脉冲环外径上限 42dp（小于 48dp 槽位，叠加 3dp 磁吸位移仍在槽内）。 */
internal val SpeechDictationHoldHaloMaxSize: Dp = 42.dp
/** 识别中进度环外径 36dp，配 40dp 淡色圆底。 */
internal val SpeechDictationRecognizingContainerSize: Dp = 40.dp
internal val SpeechDictationRecognizingRingSize: Dp = 36.dp
/** 普通按压缩放 0.94（0.92–0.96 区间）；按住说话时回到 1.0，绝不放大控件。 */
internal const val SpeechDictationPressScale: Float = 0.94f
/** 取消态实心圆收缩比例：40dp → 36dp。 */
internal const val SpeechDictationCancelFillShrink: Float = 0.10f
internal const val SpeechDictationHaloStrokeDp: Float = 1.75f
/** 轻点/识别中圆底过渡 200ms；glyph 交叉淡入缩放 160–200ms，退出 140–160ms。 */
internal const val SpeechDictationContainerMillis: Int = 200
internal const val SpeechDictationGlyphFadeInMillis: Int = 160
internal const val SpeechDictationGlyphEnterMillis: Int = 200
internal const val SpeechDictationGlyphFadeOutMillis: Int = 140
internal const val SpeechDictationGlyphExitMillis: Int = 160
internal const val SpeechDictationTintMillis: Int = 180
internal const val SpeechDictationRecognizingMillis: Int = 200

internal enum class MicGlyphState {
    IDLE,
    TAP_FINISH,
    HOLD_TALKING,
    HOLD_CANCEL,
    RECOGNIZING,
}

/** 语音按钮视觉状态映射：按住取消 > 按住说话 > 识别中 > 轻点激活 > 空闲。 */
internal fun speechDictationGlyphState(
    holdVisualActive: Boolean,
    holdCancelling: Boolean,
    recognizing: Boolean,
    tapActive: Boolean,
): MicGlyphState = when {
    holdVisualActive && holdCancelling -> MicGlyphState.HOLD_CANCEL
    holdVisualActive -> MicGlyphState.HOLD_TALKING
    recognizing -> MicGlyphState.RECOGNIZING
    tapActive -> MicGlyphState.TAP_FINISH
    else -> MicGlyphState.IDLE
}

/** 语音 glyph 目标色调：按住用 onPrimary，轻点激活 primary，识别中变淡，空闲与相邻操作图标同色。 */
internal fun speechDictationGlyphTint(
    glyphState: MicGlyphState,
    contentColor: Color,
    primaryColor: Color,
    onPrimaryColor: Color,
    enabled: Boolean,
): Color = when (glyphState) {
    MicGlyphState.HOLD_TALKING, MicGlyphState.HOLD_CANCEL -> onPrimaryColor
    MicGlyphState.TAP_FINISH -> primaryColor
    MicGlyphState.RECOGNIZING -> primaryColor.copy(alpha = primaryColor.alpha * 0.56f)
    MicGlyphState.IDLE -> if (enabled) contentColor else chatInputDisabledTint(contentColor)
}

/** 普通按压/听写激活时整控件缩放：仅从 1 收拢到 0.94（长按阶段回到 1.0，不放大）。 */
internal fun speechDictationPressedScale(pressAmount: Float): Float =
    1f - (1f - SpeechDictationPressScale) * pressAmount.coerceIn(0f, 1f)

/** 按住说话实心圆直径（dp）：40dp 随按住进度展开，取消时收缩到 36dp。 */
internal fun speechDictationHoldFillDiameterDp(holdProgress: Float, cancelProgress: Float): Float {
    val hold = holdProgress.coerceIn(0f, 1f)
    val cancel = cancelProgress.coerceIn(0f, 1f)
    return SpeechDictationHoldFillSize.value * hold * (1f - SpeechDictationCancelFillShrink * cancel)
}

/** 按住说话脉冲环外径（dp）：40dp → 42dp 随电平/相位轻微呼吸，取消时收缩淡出，上限 42dp ≤ 48dp 槽位。 */
internal fun speechDictationHoldHaloOuterDiameterDp(
    holdProgress: Float,
    pulseLevel: Float,
    wave: Float,
    cancelProgress: Float,
): Float {
    val growth = 0.5f * pulseLevel.coerceIn(0f, 1f) + 0.5f * wave.coerceIn(0f, 1f)
    val base = SpeechDictationHoldFillSize.value +
        (SpeechDictationHoldHaloMaxSize.value - SpeechDictationHoldFillSize.value) * growth
    return base * holdProgress.coerceIn(0f, 1f) * (1f - 0.65f * cancelProgress.coerceIn(0f, 1f))
}

/** 轻点激活圆底直径（dp）：36dp → 40dp 随激活进度展开，始终留在槽位内。 */
internal fun speechDictationTapContainerDiameterDp(tapProgress: Float): Float {
    val progress = tapProgress.coerceIn(0f, 1f)
    return SpeechDictationTapContainerSize.value * (0.90f + 0.10f * progress)
}

internal fun isInHoldCancelZone(
    position: Offset,
    width: Float,
    height: Float,
    cancelMarginPx: Float,
): Boolean =
    position.y < -cancelMarginPx ||
        position.y > height + cancelMarginPx ||
        position.x < -cancelMarginPx ||
        position.x > width + cancelMarginPx

/** 输入栏语音入口：轻点进入两步听写（点开始、点完成），按住说话并在安全区松手直接自动发送，移出取消。 */
@Composable
internal fun SpeechDictationButton(
    controller: SpeechInputController,
    enabled: Boolean,
    holdCancelling: Boolean = false,
    onHoldCancellingChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    includeSemantics: Boolean = true,
    contentColor: Color = EtaTheme.colors.onSurface,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val animScope = rememberCoroutineScope()
    val requestTapPermission = rememberSpeechPermission { if (enabled) controller.start(holdToTalk = false) }
    val requestPermissionOnly = rememberSpeechPermission {}

    val currentEnabled by rememberUpdatedState(enabled)
    val currentRequestTap by rememberUpdatedState(requestTapPermission)
    val currentRequestPermissionOnly by rememberUpdatedState(requestPermissionOnly)
    val currentOnHoldCancellingChange by rememberUpdatedState(onHoldCancellingChange)

    val pressScale = remember { Animatable(1f) }
    val dragOffsetX = remember { Animatable(0f) }
    val dragOffsetY = remember { Animatable(0f) }

    val holdVisualActive = state.active && state.holdToTalk && state.phase != EtaSpeechPhase.RECOGNIZING
    val tapActive = state.active && !state.holdToTalk && state.phase != EtaSpeechPhase.RECOGNIZING
    val recognizing = state.phase == EtaSpeechPhase.RECOGNIZING

    val holdProgress by animateFloatAsState(
        targetValue = if (holdVisualActive) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "mic_hold_progress",
    )
    val tapActiveProgress by animateFloatAsState(
        targetValue = if (tapActive) 1f else 0f,
        animationSpec = tween(durationMillis = SpeechDictationContainerMillis, easing = FastOutSlowInEasing),
        label = "mic_tap_active_progress",
    )
    val cancelProgress by animateFloatAsState(
        targetValue = if (holdVisualActive && holdCancelling) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 480f),
        label = "mic_cancel_progress",
    )
    val recognizingProgress by animateFloatAsState(
        targetValue = if (recognizing) 1f else 0f,
        animationSpec = tween(durationMillis = SpeechDictationRecognizingMillis, easing = FastOutSlowInEasing),
        label = "mic_recognizing_progress",
    )

    var pulseLevel by remember { mutableFloatStateOf(0f) }
    var pulsePhase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(holdVisualActive, holdProgress > 0.01f, recognizing) {
        if (!holdVisualActive && holdProgress <= 0.01f && !recognizing) {
            pulseLevel = 0f
            pulsePhase = 0f
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                val dt = if (lastNanos == 0L) 0.016f else ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = nanos
                val target = if (holdVisualActive) sqrt(controller.state.value.level.coerceIn(0f, 1f)) else 0f
                val rate = if (target > pulseLevel) 0.36f else 0.14f
                pulseLevel += (target - pulseLevel) * rate
                pulsePhase = (pulsePhase + dt * 4.4f) % (PI.toFloat() * 2f)
            }
        }
    }

    val primaryColor = EtaTheme.colors.primary
    val onPrimaryColor = EtaTheme.colors.onPrimary
    val errorColor = StatusError
    val holdFillColor = lerp(primaryColor, errorColor, cancelProgress.coerceIn(0f, 1f))
    val glyphState = speechDictationGlyphState(
        holdVisualActive = holdVisualActive,
        holdCancelling = holdCancelling,
        recognizing = recognizing,
        tapActive = tapActive,
    )
    val iconTint by animateColorAsState(
        targetValue = speechDictationGlyphTint(
            glyphState = glyphState,
            contentColor = contentColor,
            primaryColor = primaryColor,
            onPrimaryColor = onPrimaryColor,
            enabled = enabled,
        ),
        animationSpec = tween(durationMillis = SpeechDictationTintMillis, easing = FastOutSlowInEasing),
        label = "mic_icon_tint",
    )
    val contentDesc = stringResource(
        when {
            holdVisualActive && holdCancelling -> R.string.speech_hold_release_to_cancel
            holdVisualActive -> R.string.voice_release_to_send
            state.active -> R.string.speech_dictation_finish
            else -> R.string.speech_dictation
        },
    )
    val cancelMarginPx = with(density) { HoldCancelMargin.toPx() }
    val maxMagneticPx = with(density) { HoldMaxMagneticOffset.toPx() }

    Box(
        modifier = modifier
            .size(SpeechDictationSlotSize)
            .graphicsLayer {
                // 只允许轻微按压缩放（1 → 0.94），长按/取消阶段回到 1.0；绝不放大图标或控件。
                val scale = pressScale.value.coerceIn(0.90f, 1.02f)
                scaleX = scale
                scaleY = scale
                translationX = dragOffsetX.value
                translationY = dragOffsetY.value
            }
            .drawBehind {
                val center = Offset(size.width / 2f, size.height / 2f)
                val pressAmount = if (SpeechDictationPressScale < 1f) {
                    ((1f - pressScale.value) / (1f - SpeechDictationPressScale)).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val hold = holdProgress.coerceIn(0f, 1f)
                // 1) 普通按压：中性 40dp 圆底 + 轻微缩放，位于图标之下，不改变布局。
                val pressAlpha = ChatInputActionPressFeedbackAlpha * pressAmount * (1f - hold)
                if (pressAlpha > 0.002f) {
                    val pressDiameter = chatInputPressFeedbackDiameterDp(pressAmount)
                    drawCircle(
                        color = contentColor.copy(alpha = pressAlpha),
                        radius = (pressDiameter / 2f).dp.toPx(),
                        center = center,
                    )
                }
                // 2) 轻点激活（两步听写）：primary 着色 40dp 圆底，tint primary。
                val tap = tapActiveProgress.coerceIn(0f, 1f)
                if (tap > 0.005f) {
                    val tapDiameter = speechDictationTapContainerDiameterDp(tap)
                    drawCircle(
                        color = primaryColor.copy(alpha = 0.14f * tap),
                        radius = (tapDiameter / 2f).dp.toPx(),
                        center = center,
                    )
                }
                // 3) 识别中：40dp 淡色圆底 + 36dp 旋转进度弧，保持 glyph 24dp 不变。
                val recognizingAmount = recognizingProgress.coerceIn(0f, 1f)
                if (recognizingAmount > 0.005f) {
                    val containerDiameter = SpeechDictationRecognizingContainerSize.value *
                        (0.94f + 0.06f * recognizingAmount)
                    drawCircle(
                        color = primaryColor.copy(alpha = 0.08f * recognizingAmount),
                        radius = (containerDiameter / 2f).dp.toPx(),
                        center = center,
                    )
                    val ringStrokePx = 2.dp.toPx()
                    val ringOuterRadiusPx = (SpeechDictationRecognizingRingSize.value / 2f).dp.toPx()
                    val ringRadius = (ringOuterRadiusPx - ringStrokePx / 2f).coerceAtLeast(0f)
                    drawCircle(
                        color = primaryColor.copy(alpha = 0.18f * recognizingAmount),
                        radius = ringRadius,
                        center = center,
                        style = Stroke(width = ringStrokePx),
                    )
                    rotate(
                        degrees = pulsePhase * 57.29578f * 1.8f,
                        pivot = center,
                    ) {
                        drawArc(
                            color = primaryColor.copy(alpha = 0.72f * recognizingAmount),
                            startAngle = -90f,
                            sweepAngle = 110f,
                            useCenter = false,
                            topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                            size = Size(ringRadius * 2f, ringRadius * 2f),
                            style = Stroke(width = ringStrokePx, cap = StrokeCap.Round),
                        )
                    }
                }
                // 4) 按住说话：40dp 实心 primary 圆底（取消时红移并收缩到 36dp）+
                //    外径 40→42dp 的柔和脉冲环；所有半径被钳制在 48dp 槽位内，glyph 不缩放。
                if (hold > 0.005f) {
                    val cancel = cancelProgress.coerceIn(0f, 1f)
                    val wave = 0.5f + 0.5f * sin(pulsePhase)
                    val haloOuterDp = speechDictationHoldHaloOuterDiameterDp(
                        holdProgress = hold,
                        pulseLevel = pulseLevel,
                        wave = wave,
                        cancelProgress = cancel,
                    )
                    if (haloOuterDp > 0.05f) {
                        val strokePx = SpeechDictationHaloStrokeDp.dp.toPx()
                        val outerRadiusPx = (haloOuterDp / 2f).dp.toPx()
                        val haloRadius = (outerRadiusPx - strokePx / 2f).coerceAtLeast(0f)
                        val haloAlpha = (0.22f + 0.20f * pulseLevel.coerceIn(0f, 1f)) * hold *
                            (1f - 0.65f * cancel)
                        drawCircle(
                            color = holdFillColor.copy(alpha = haloAlpha),
                            radius = haloRadius,
                            center = center,
                            style = Stroke(width = strokePx),
                        )
                    }
                    val fillDp = speechDictationHoldFillDiameterDp(hold, cancel)
                    drawCircle(
                        color = holdFillColor.copy(alpha = hold),
                        radius = (fillDp / 2f).dp.toPx(),
                        center = center,
                    )
                }
            }
            .then(
                if (includeSemantics) {
                    Modifier.semantics(mergeDescendants = true) {
                        contentDescription = contentDesc
                        role = Role.Button
                        if (!enabled || recognizing) disabled()
                        onClick {
                            if (!currentEnabled || controller.state.value.phase == EtaSpeechPhase.RECOGNIZING) {
                                false
                            } else {
                                if (controller.state.value.active) controller.finish() else currentRequestTap()
                                true
                            }
                        }
                    }
                } else {
                    Modifier
                },
            )
            .pointerInput(cancelMarginPx, maxMagneticPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val initialSnapshot = controller.state.value
                    if (!currentEnabled || initialSnapshot.phase == EtaSpeechPhase.RECOGNIZING) {
                        return@awaitEachGesture
                    }
                    // 轻点听写进行中：按下微缩反馈，抬起仍在控件周边即完成识别。
                    if (initialSnapshot.active && !initialSnapshot.holdToTalk) {
                        animScope.launch { pressScale.animateTo(SpeechDictationPressScale, PressDownSpring) }
                        var finishedByTap = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || change.isConsumed) break
                                if (!change.pressed) {
                                    val inside = change.position.x in -cancelMarginPx..(size.width + cancelMarginPx) &&
                                        change.position.y in -cancelMarginPx..(size.height + cancelMarginPx)
                                    if (inside) {
                                        change.consume()
                                        finishedByTap = true
                                    }
                                    break
                                }
                            }
                        } finally {
                            animScope.launch { pressScale.animateTo(1f, ReleaseSpring) }
                        }
                        if (finishedByTap && controller.state.value.active) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            controller.finish()
                        }
                        return@awaitEachGesture
                    }

                    if (initialSnapshot.active) return@awaitEachGesture

                    animScope.launch { pressScale.animateTo(SpeechDictationPressScale, PressDownSpring) }
                    val holdTriggered = withTimeoutOrNull(HOLD_TO_TALK_THRESHOLD_MS) {
                        var aborted = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || change.isConsumed) {
                                aborted = true
                                break
                            }
                            if (!change.pressed) {
                                change.consume()
                                animScope.launch { pressScale.animateTo(1f, ReleaseSpring) }
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentRequestTap()
                                aborted = true
                                break
                            }
                            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                                aborted = true
                                break
                            }
                        }
                        !aborted
                    } ?: true

                    if (!holdTriggered) {
                        animScope.launch { pressScale.animateTo(1f, ReleaseSpring) }
                        return@awaitEachGesture
                    }

                    val hasMicPermission =
                        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    if (!hasMicPermission) {
                        animScope.launch { pressScale.animateTo(1f, ReleaseSpring) }
                        currentRequestPermissionOnly()
                        return@awaitEachGesture
                    }

                    down.consume()
                    animScope.launch { pressScale.animateTo(1f, ReleaseSpring) }
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    currentOnHoldCancellingChange(false)
                    controller.start(holdToTalk = true)

                    var cancelledZone = false
                    var releasedNormally = false
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || change.isConsumed || !currentEnabled || !controller.state.value.active) {
                                break
                            }
                            if (!change.pressed) {
                                change.consume()
                                releasedNormally = true
                                break
                            }
                            change.consume()
                            val pos = change.position
                            val dx = pos.x - size.width / 2f
                            val dy = pos.y - size.height / 2f
                            val offsetX = maxMagneticPx * tanh(dx / (maxMagneticPx * 4f))
                            val offsetY = maxMagneticPx * tanh(dy / (maxMagneticPx * 4f))
                            animScope.launch {
                                dragOffsetX.snapTo(offsetX)
                                dragOffsetY.snapTo(offsetY)
                            }
                            val inCancelZone = isInHoldCancelZone(
                                position = pos,
                                width = size.width.toFloat(),
                                height = size.height.toFloat(),
                                cancelMarginPx = cancelMarginPx,
                            )
                            if (inCancelZone != cancelledZone) {
                                cancelledZone = inCancelZone
                                currentOnHoldCancellingChange(inCancelZone)
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        }
                    } finally {
                        currentOnHoldCancellingChange(false)
                        animScope.launch {
                            pressScale.animateTo(1f, ReleaseSpring)
                        }
                        animScope.launch {
                            dragOffsetX.animateTo(0f, MagneticReturnSpring)
                        }
                        animScope.launch {
                            dragOffsetY.animateTo(0f, MagneticReturnSpring)
                        }
                    }

                    if (releasedNormally && !cancelledZone) {
                        controller.finish()
                    } else if (controller.state.value.active) {
                        controller.cancel()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = glyphState,
            transitionSpec = {
                (fadeIn(tween(SpeechDictationGlyphFadeInMillis)) +
                    scaleIn(
                        tween(SpeechDictationGlyphEnterMillis, easing = FastOutSlowInEasing),
                        initialScale = 0.72f,
                    )).togetherWith(
                    fadeOut(tween(SpeechDictationGlyphFadeOutMillis)) +
                        scaleOut(tween(SpeechDictationGlyphExitMillis), targetScale = 0.72f),
                )
            },
            label = "mic_glyph_transition",
        ) { targetGlyph ->
            EtaIcon(
                imageVector = when (targetGlyph) {
                    MicGlyphState.HOLD_CANCEL -> EtaIcons.Close1
                    MicGlyphState.TAP_FINISH -> EtaIcons.Ok
                    MicGlyphState.IDLE, MicGlyphState.HOLD_TALKING, MicGlyphState.RECOGNIZING -> EtaIcons.Mic
                },
                contentDescription = null,
                modifier = Modifier.size(SpeechDictationGlyphSize),
                tint = iconTint,
            )
        }
    }
}

/** 输入栏上方的听写状态条：录音中显示电平与完成/取消，按住说话实时反馈送出/取消态，错误给出设置或关闭出口。 */
@Composable
internal fun SpeechInputFeedback(
    controller: SpeechInputController,
    holdCancelling: Boolean = false,
) {
    val state by controller.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isHold = state.active && state.holdToTalk
    val isHoldCancel = isHold && holdCancelling
    val baseContainer = EtaTheme.colors.surfaceContainer
    val primaryColor = EtaTheme.colors.primary
    val errorColor = StatusError
    val containerColor by animateColorAsState(
        targetValue = when {
            isHoldCancel -> lerp(baseContainer, errorColor, 0.10f)
            isHold -> lerp(baseContainer, primaryColor, 0.07f)
            else -> baseContainer
        },
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "speech_feedback_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isHoldCancel -> errorColor.copy(alpha = 0.48f)
            isHold -> primaryColor.copy(alpha = 0.36f)
            else -> EtaTheme.colors.outline.copy(alpha = 0.55f)
        },
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "speech_feedback_border",
    )

    AnimatedVisibility(
        visible = state.active || state.error != null,
        enter = fadeIn(tween(170)) + expandVertically(
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 460f),
            expandFrom = Alignment.Bottom,
        ),
        exit = fadeOut(tween(110)) + shrinkVertically(
            animationSpec = spring(dampingRatio = 0.90f, stiffness = 520f),
            shrinkTowards = Alignment.Bottom,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = io.github.qilaiwing.eta.ui.components.chat.ChatInputAboveCapsuleGap)
                .heightIn(min = 38.dp)
                .etaSurface(
                    color = containerColor,
                    cornerRadius = 19.dp,
                )
                .etaBorder(
                    width = 0.5.dp,
                    color = borderColor,
                    cornerRadius = 19.dp,
                )
                .padding(
                    start = 14.dp,
                    end = if (isHold && state.phase != EtaSpeechPhase.RECOGNIZING) 14.dp else 6.dp,
                    top = 5.dp,
                    bottom = 5.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isHoldCancel || state.error != null) {
                Box(
                    modifier = Modifier
                        .size(6.5.dp)
                        .clip(CircleShape)
                        .background(errorColor),
                )
            } else if (state.active) {
                SpeechLevelBars(
                    level = { controller.state.value.level },
                    color = primaryColor,
                )
            }

            val displayMode = when {
                state.error != null -> 0
                isHoldCancel -> 1
                isHold && state.preview.isNotBlank() -> 2
                isHold && state.phase == EtaSpeechPhase.RECOGNIZING -> 3
                isHold && state.phase == EtaSpeechPhase.LISTENING -> 4
                else -> 5
            }
            AnimatedContent(
                targetState = displayMode,
                transitionSpec = {
                    (fadeIn(tween(130)) + slideInVertically(tween(150)) { it / 4 })
                        .togetherWith(
                            fadeOut(tween(90)) + slideOutVertically(tween(100)) { -it / 4 },
                        )
                },
                modifier = Modifier.weight(1f),
                label = "speech_feedback_text",
            ) { mode ->
                val text = when (mode) {
                    0 -> state.error.orEmpty()
                    1 -> stringResource(R.string.speech_hold_release_to_cancel)
                    2 -> state.preview
                    3 -> stringResource(R.string.speech_hold_recognizing_send)
                    4 -> stringResource(R.string.voice_release_to_send)
                    else -> state.preview.ifBlank { state.progress }
                }
                val emphasizeHoldText = mode == 1 || mode == 4
                val textColor by animateColorAsState(
                    targetValue = when (mode) {
                        1 -> errorColor
                        4 -> primaryColor
                        0 -> EtaTheme.colors.onSurface
                        else -> EtaTheme.colors.onSurfaceVariantSummary
                    },
                    animationSpec = tween(durationMillis = 150),
                    label = "speech_feedback_text_color",
                )
                EtaText(
                    text = text,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = if (emphasizeHoldText) FontWeight.Medium else FontWeight.Normal,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (state.active && !state.holdToTalk) {
                SpeechFeedbackAction(text = stringResource(R.string.action_cancel), onClick = controller::cancel)
                SpeechFeedbackAction(
                    text = stringResource(R.string.action_done),
                    primary = true,
                    onClick = controller::finish,
                )
            } else if (isHold && state.phase == EtaSpeechPhase.RECOGNIZING) {
                EtaIconButton(onClick = controller::cancel, minWidth = 28.dp, minHeight = 28.dp) {
                    EtaIcon(
                        imageVector = EtaIcons.Close1,
                        contentDescription = stringResource(R.string.action_cancel),
                        modifier = Modifier.size(15.dp),
                        tint = EtaTheme.colors.onSurfaceVariantSummary,
                    )
                }
            } else if (!state.active) {
                if (state.configureAvailable) {
                    SpeechFeedbackAction(
                        text = stringResource(R.string.speech_open_settings),
                        primary = true,
                        onClick = { openSpeechSettings(context) },
                    )
                }
                EtaIconButton(onClick = controller::cancel, minWidth = 28.dp, minHeight = 28.dp) {
                    EtaIcon(
                        imageVector = EtaIcons.Close1,
                        contentDescription = stringResource(R.string.action_cancel),
                        modifier = Modifier.size(15.dp),
                        tint = EtaTheme.colors.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

/**
 * 录音电平波形。录音端约 5 次/秒上报 RMS，这里逐帧做包络插值：上升快、回落慢，
 * 说话时跳动跟手，停顿时平滑收回。电平与包络只在绘制阶段读取，帧循环不触发重组。
 */
@Composable
private fun SpeechLevelBars(
    level: () -> Float,
    color: Color = EtaTheme.colors.primary,
) {
    val envelope = remember { FloatArray(LEVEL_BAR_WEIGHTS.size) }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { frame = it }
    }
    Canvas(modifier = Modifier.size(width = 22.dp, height = 16.dp)) {
        frame
        // RMS 与听感近似对数关系，开方后小声说话也能看到明显起伏。
        val input = sqrt(level().coerceIn(0f, 1f))
        val barWidth = 2.5.dp.toPx()
        val gap = (size.width - barWidth * envelope.size) / (envelope.size - 1)
        val minHeight = barWidth
        envelope.indices.forEach { index ->
            val jitter = 1f + (Random.nextFloat() * 2f - 1f) * LEVEL_BAR_JITTER
            val target = (input * LEVEL_BAR_WEIGHTS[index] * jitter).coerceIn(0f, 1f)
            val current = envelope[index]
            envelope[index] = current + (target - current) * if (target > current) LEVEL_ATTACK else LEVEL_RELEASE
            val height = minHeight + (size.height - minHeight) * envelope[index]
            drawRoundRect(
                color = color,
                topLeft = Offset(index * (barWidth + gap), (size.height - height) / 2f),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
        }
    }
}

private val LEVEL_BAR_WEIGHTS = floatArrayOf(0.5f, 0.8f, 1f, 0.75f, 0.55f)
private const val LEVEL_ATTACK = 0.4f
private const val LEVEL_RELEASE = 0.15f
private const val LEVEL_BAR_JITTER = 0.04f

@Composable
private fun SpeechFeedbackAction(text: String, primary: Boolean = false, onClick: () -> Unit) {
    val tint = if (primary) EtaTheme.colors.primary else EtaTheme.colors.onSurfaceVariantSummary
    val background = if (primary) {
        EtaTheme.colors.primary.copy(alpha = 0.12f)
    } else {
        EtaTheme.colors.surfaceContainerHigh
    }
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        EtaText(
            text = text,
            color = tint,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

internal val LocalSpeechPlayback = staticCompositionLocalOf<SpeechPlaybackController?> { null }
internal val LocalSpeechPlaybackEnabled = compositionLocalOf { false }

/**
 * 聊天页自动朗读：一轮回答在本页流式生成并正常结束后，朗读这一轮的最终回答。
 * 只认在本页看到过流式生成的回答，切换会话、打开历史或停止、失败的回合都不会补读。
 */
@Composable
internal fun SpeechAutoReadAloud(messages: List<AgentChatMessageUi>, isStreaming: Boolean) {
    val controller = LocalSpeechPlayback.current ?: return
    val settings by remember { SpeechSettingsRepository.settingsFlow() }.collectAsStateWithLifecycle(initialValue = null)
    val enabled = settings?.let { it.chatAutoSpeak && it.tts != TtsProvider.NONE } == true
    var watchedId by remember { mutableStateOf<String?>(null) }
    val currentMessages by rememberUpdatedState(messages)
    LaunchedEffect(messages) {
        messages.lastOrNull { it is AgentMessageUi && it.isStreaming }?.let { watchedId = it.id }
        // 被观察的回答不在当前列表里，说明已经切到别的会话。
        if (watchedId != null && messages.none { it.id == watchedId }) watchedId = null
    }
    LaunchedEffect(isStreaming) {
        if (isStreaming) return@LaunchedEffect
        val watched = watchedId ?: return@LaunchedEffect
        watchedId = null
        if (!enabled) return@LaunchedEffect
        val list = currentMessages
        if (list.none { it.id == watched }) return@LaunchedEffect
        val answerIndex = list.indexOfLast { it is AgentMessageUi }
        val answer = list.getOrNull(answerIndex) as? AgentMessageUi ?: return@LaunchedEffect
        val interrupted = list.drop(answerIndex + 1).any {
            it is SystemNoticeMessageUi && it.code in setOf(SystemNoticeCode.Stopped, SystemNoticeCode.RuntimeFailed)
        }
        if (!interrupted && answer.content.isNotBlank()) controller.speak(answer.id, answer.content)
    }
    // 关闭自动朗读视同“别再读了”，正在进行的朗读一并停止。
    var wasEnabled by remember { mutableStateOf(enabled) }
    LaunchedEffect(enabled) {
        if (wasEnabled && !enabled) controller.stop()
        wasEnabled = enabled
    }
}

/**
 * 朗读控制器随聊天页存在；未配置播报服务时朗读入口整体隐藏。
 * 退到后台或锁屏时继续朗读（出声期间由前台播放服务保活），离开聊天页才停止。
 */
@Composable
internal fun SpeechPlaybackHost(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember {
        val appContext = context.applicationContext
        lateinit var created: SpeechPlaybackController
        created = SpeechPlaybackController(
            context = context,
            scope = scope,
            beforePlayback = { ReadAloudPlaybackService.start(appContext) { created.stop() } },
            afterPlayback = { ReadAloudPlaybackService.stop() },
            interruptOnScreenOff = false,
        )
        created
    }
    val settings by remember { SpeechSettingsRepository.settingsFlow() }.collectAsStateWithLifecycle(initialValue = null)
    DisposableEffect(controller) { onDispose { controller.stop() } }
    SpeechPlaybackErrors(controller)
    CompositionLocalProvider(
        LocalSpeechPlayback provides controller,
        LocalSpeechPlaybackEnabled provides (settings != null && settings?.tts != TtsProvider.NONE),
        content = content,
    )
}

@Composable
internal fun SpeechPlaybackErrors(controller: SpeechPlaybackController) {
    val context = LocalContext.current
    val state by controller.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.error) {
        state.error?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
}

/** 朗读入口与相邻的消息操作共享同一套尺寸与线性图标风格，播放中转为停止。 */
@Composable
internal fun SpeechReadAloudButton(messageId: String, text: String) {
    val controller = LocalSpeechPlayback.current ?: return
    if (!LocalSpeechPlaybackEnabled.current) return
    val state by controller.state.collectAsStateWithLifecycle()
    val active = state.messageId == messageId
    AnswerActionButton(
        icon = if (active) ChatActionIcons.Stop else ChatActionIcons.Volume,
        contentDescription = stringResource(
            if (active) R.string.speech_read_stop else R.string.speech_read_aloud,
        ),
        onClick = { if (active) controller.stop() else controller.speak(messageId, text) },
        tint = if (active) EtaTheme.colors.primary else null,
    )
}
