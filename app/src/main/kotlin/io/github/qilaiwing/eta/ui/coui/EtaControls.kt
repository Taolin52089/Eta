package io.github.qilaiwing.eta.ui.coui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.checkbox.Checkbox
import com.itos.coui.checkbox.CouiCheckboxDefaults
import com.itos.coui.progressbar.CouiProgressBarDefaults
import com.itos.coui.progressbar.ProgressBar
import com.itos.coui.radiobutton.CouiRadioButtonDefaults
import com.itos.coui.radiobutton.RadioButton
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.slider.Slider
import com.itos.coui.switch.Switch
import com.itos.coui.theme.CouiTheme

/**
 * Eta 通用控件适配层：包装 COUI `Switch` / `Checkbox` / `RadioButton` / `Slider` / `ProgressBar` /
 * `SegmentedControl`，补齐 Eta 需要的禁用态语义、无障碍描述与非法输入保护。
 *
 * 说明：应用 minSdk = 34，COUI 的 API 33 门槛（ProgressBar）与 API 34 门槛均天然满足；
 * Robolectric 测试中与 CouiFloatingRenderer 相关的入口（TopAppBarButton 等）仍受 MeshSpecification 限制。
 */

/**
 * Eta 开关：禁用或加载中时无条件阻止回调（包括无障碍语义 `OnClick` 直接触发），
 * 禁用态保留 Role.Switch / ToggleableState / Disabled 语义。
 */
@Composable
fun EtaSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    loadingDescription: String? = null,
    interactionSource: MutableInteractionSource? = null,
    hapticFeedbackEnabled: Boolean = true,
    contentDescription: String? = null,
    dark: Boolean = EtaTheme.isDark,
) {
    val interactive = enabled && !loading
    val guardedChange: ((Boolean) -> Unit)? = if (interactive) onCheckedChange else null
    val semanticsModifier = Modifier.semantics {
        if (contentDescription != null) this.contentDescription = contentDescription
        if (!enabled) {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
            disabled()
            onClick { false }
        }
    }
    Switch(
        modifier = modifier.then(semanticsModifier),
        checked = checked,
        onCheckedChange = guardedChange,
        dark = dark,
        enabled = enabled,
        interactionSource = interactionSource,
        onDragCheckedChange = guardedChange,
        loading = loading,
        loadingDescription = loadingDescription,
        hapticFeedbackEnabled = hapticFeedbackEnabled,
    )
}

/** COUI Checkbox 只负责绘制，Eta 包装补齐 48dp 点击热区、Role.Checkbox 与严格的禁用态语义。 */
@Composable
fun EtaCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
    dark: Boolean = EtaTheme.isDark,
) {
    val interaction = remember { MutableInteractionSource() }
    val interactionModifier = when {
        onCheckedChange == null -> Modifier
        enabled -> Modifier.toggleable(
            value = checked,
            interactionSource = interaction,
            indication = null,
            enabled = true,
            role = Role.Checkbox,
            onValueChange = onCheckedChange,
        )
        else -> Modifier.semantics(mergeDescendants = true) {
            role = Role.Checkbox
            toggleableState = ToggleableState(checked)
            disabled()
            onClick { false }
        }
    }
    Box(
        modifier = modifier
            .size(48.dp)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription }
            .then(interactionModifier),
        contentAlignment = Alignment.Center,
    ) {
        Checkbox(
            checked = checked,
            enabled = enabled,
            colors = CouiCheckboxDefaults.colors(
                checked = CouiTheme.colorSchemeFor(dark).checkboxAccent,
                dark = dark,
            ),
        )
    }
}

/** COUI RadioButton 同样只负责绘制，Eta 包装补齐点击热区与严格的禁用态语义。 */
@Composable
fun EtaRadioButton(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
    dark: Boolean = EtaTheme.isDark,
) {
    val interaction = remember { MutableInteractionSource() }
    val interactionModifier = when {
        onClick == null -> Modifier
        enabled -> Modifier.selectable(
            selected = selected,
            interactionSource = interaction,
            indication = null,
            enabled = true,
            role = Role.RadioButton,
            onClick = onClick,
        )
        else -> Modifier.semantics(mergeDescendants = true) {
            role = Role.RadioButton
            this.selected = selected
            disabled()
            setOnClick { false }
        }
    }
    Box(
        modifier = modifier
            .size(48.dp)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription }
            .then(interactionModifier),
        contentAlignment = Alignment.Center,
    ) {
        RadioButton(
            selected = selected,
            enabled = enabled,
            colors = CouiRadioButtonDefaults.colors(
                selected = CouiTheme.colorSchemeFor(dark).checkboxAccent,
                dark = dark,
            ),
        )
    }
}

/**
 * COUI Slider 包装：对非有限数值与反向区间做保护，禁用态不回调。
 * `steps` 仅计端点之间的点数（0f..4f 五档传 steps = 3）。
 */
@Composable
fun EtaSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    showTickMarks: Boolean = false,
    hapticEnabled: Boolean = true,
    contentDescription: String? = null,
    onValueChangeFinished: () -> Unit = {},
    dark: Boolean = EtaTheme.isDark,
) {
    val safeRange = if (
        valueRange.start.isFinite() &&
        valueRange.endInclusive.isFinite() &&
        valueRange.endInclusive > valueRange.start
    ) {
        valueRange
    } else {
        0f..1f
    }
    val safeValue = if (value.isFinite()) value.coerceIn(safeRange.start, safeRange.endInclusive) else safeRange.start
    val safeSteps = steps.coerceIn(0, 1000)
    Slider(
        modifier = modifier.semantics {
            if (contentDescription != null) this.contentDescription = contentDescription
        },
        value = safeValue,
        onValueChange = { next ->
            if (enabled && next.isFinite()) {
                onValueChange(next.coerceIn(safeRange.start, safeRange.endInclusive))
            }
        },
        dark = dark,
        valueRange = safeRange,
        steps = safeSteps,
        showTickMarks = showTickMarks,
        enabled = enabled,
        hapticEnabled = hapticEnabled,
        onValueChangeFinished = { if (enabled) onValueChangeFinished() },
    )
}

/** 进度条比例归一化：非有限值按 0 处理，越界值夹在 0..1。 */
internal fun etaProgressFraction(progress: Float): Float =
    if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0f

/**
 * Eta 进度条：直接使用 COUI `ProgressBar`（填写进度 / 缓冲 / 播放态 / 可选拖动提交），默认关闭锥光避免浅色背景追光。
 * `onSeek` 非空且 `enabled = false` 时由 COUI 提供 Disabled 语义并拒绝跳转；非有限进度/缓冲/线宽在入口归一化。
 */
@Composable
fun EtaProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    enabled: Boolean = true,
    bufferedProgress: Float? = null,
    onSeek: ((Float) -> Unit)? = null,
    thickness: Dp = CouiProgressBarDefaults.thickness,
    contentDescription: String? = null,
    showConicLight: Boolean = false,
    dark: Boolean = EtaTheme.isDark,
) {
    val safeProgress = etaProgressFraction(progress)
    val safeBuffered = bufferedProgress?.let { etaProgressFraction(it) }
    val safeThickness = if (thickness.value.isFinite() && thickness.value > 0f) thickness else 4.dp
    val descriptionModifier = modifier.semantics {
        if (contentDescription != null) this.contentDescription = contentDescription
    }
    ProgressBar(
        modifier = descriptionModifier,
        progress = safeProgress,
        playing = playing,
        bufferedProgress = safeBuffered,
        onSeek = onSeek?.let { callback ->
            { next -> if (enabled) callback(next.coerceIn(0f, 1f)) }
        },
        enabled = enabled,
        showConicLight = showConicLight,
        dark = dark,
        thickness = safeThickness,
    )
}

/** Eta 不定量加载指示器（替代 Miuix InfiniteProgressIndicator）：旋转圆弧，采用 COUI 强调色。 */
@Composable
fun EtaLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    color: Color = CouiTheme.colorScheme.controlAccent,
    trackColor: Color = color.copy(alpha = 0.2f),
) {
    val transition = rememberInfiniteTransition(label = "eta_loading_indicator")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
        label = "eta_loading_rotation",
    )
    Canvas(modifier = modifier.size(size)) {
        val stroke = Stroke(width = this.size.minDimension * 0.14f, cap = StrokeCap.Round)
        val inset = stroke.width / 2f
        val arcSize = Size(this.size.width - stroke.width, this.size.height - stroke.width)
        drawArc(
            color = trackColor,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = stroke,
        )
        drawArc(
            color = color,
            startAngle = rotation,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = stroke,
        )
    }
}

/**
 * Eta 分段控件：卡片内填色形态（不传 backdrop，API 31+ 安全）。
 * 空标签列表直接不渲染；越界的 [selectedIndex] 会被夹到合法范围，避免 COUI 入口 `require` 崩溃。
 */
@Composable
fun EtaSegmentedControl(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    small: Boolean = false,
    dark: Boolean = EtaTheme.isDark,
) {
    if (labels.isEmpty()) return
    val safeIndex = selectedIndex.coerceIn(labels.indices)
    SegmentedControl(
        modifier = modifier,
        labels = labels,
        selectedIndex = safeIndex,
        onSelected = { index -> if (enabled && index in labels.indices) onSelected(index) },
        dark = dark,
        enabled = enabled,
        small = small,
    )
}

/** 语义块内使用的 onClick 冲突规避：与导入的 onClick 扩展同名时避免被参数遮蔽。 */
private fun androidx.compose.ui.semantics.SemanticsPropertyReceiver.setOnClick(action: () -> Boolean) {
    onClick(action = action)
}
