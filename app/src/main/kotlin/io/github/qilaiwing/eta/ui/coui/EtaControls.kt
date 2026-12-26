package io.github.qilaiwing.eta.ui.coui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.checkbox.Checkbox
import com.itos.coui.checkbox.CouiCheckboxDefaults
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.progressbar.CouiProgressBarDefaults
import com.itos.coui.progressbar.ProgressBar
import com.itos.coui.radiobutton.CouiRadioButtonDefaults
import com.itos.coui.radiobutton.RadioButton
import com.itos.coui.search.CouiSearchBarDefaults
import com.itos.coui.search.SearchBar
import com.itos.coui.search.rememberCouiSearchBarState
import com.itos.coui.segmentbutton.CouiSegmentedControlDefaults
import com.itos.coui.segmentbutton.SegmentedControl
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.slider.Slider
import com.itos.coui.switch.Switch
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.R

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
    containerColor: Color = Color.Unspecified,
    indicatorColor: Color = Color.Unspecified,
    textStyle: TextStyle? = null,
) {
    if (labels.isEmpty()) return
    val safeIndex = selectedIndex.coerceIn(labels.indices)
    val baseTextStyle = textStyle ?: CouiSegmentedControlDefaults.textStyle()
    SegmentedControl(
        modifier = modifier,
        labels = labels,
        selectedIndex = safeIndex,
        onSelected = { index -> if (enabled && index in labels.indices) onSelected(index) },
        dark = dark,
        enabled = enabled,
        small = small,
        textStyle = baseTextStyle,
        containerColor = containerColor.takeIf { it.isSpecified }
            ?: CouiSegmentedControlDefaults.containerColor(dark),
        indicatorColor = indicatorColor.takeIf { it.isSpecified }
            ?: CouiSegmentedControlDefaults.indicatorColor(dark),
    )
}

/**
 * COUI 勾选/单选绘制件（不带点击语义）：供整行可点的自定义选项行复用 COUI 视觉，
 * 点击、Role 与选中语义仍由外层行提供。
 */
@Composable
fun EtaCheckboxVisual(
    checked: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dark: Boolean = EtaTheme.isDark,
) {
    Checkbox(
        modifier = modifier.clearAndSetSemantics {},
        checked = checked,
        enabled = enabled,
        colors = CouiCheckboxDefaults.colors(
            checked = CouiTheme.colorSchemeFor(dark).checkboxAccent,
            dark = dark,
        ),
    )
}

/** COUI 单选圆环绘制件（不带点击语义），供外层整行单选控件复用。 */
@Composable
fun EtaRadioButtonVisual(
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dark: Boolean = EtaTheme.isDark,
) {
    RadioButton(
        modifier = modifier.clearAndSetSemantics {},
        selected = selected,
        enabled = enabled,
        colors = CouiRadioButtonDefaults.colors(
            selected = CouiTheme.colorSchemeFor(dark).checkboxAccent,
            dark = dark,
        ),
    )
}

/** 渲染器可用性探测：Robolectric 与无 Mesh/RuntimeShader 的图形后端返回 false，真机仅探测一次。 */
internal fun etaFloatingRendererAvailable(): Boolean = etaFloatingRendererProbe

private val etaFloatingRendererProbe: Boolean by lazy {
    if (Build.VERSION.SDK_INT < 34 || isRobolectricRuntime()) {
        false
    } else {
        runCatching { CouiFloatingRenderer.standalone() }.isSuccess
    }
}

/** 搜索栏后端选择（纯函数便于单测）：Robolectric 或渲染器不可用时走静态降级路径。 */
internal enum class EtaSearchBarBackend { Coui, Fallback }

internal fun etaSearchBarBackend(
    robolectric: Boolean = isRobolectricRuntime(),
    rendererAvailable: Boolean = etaFloatingRendererAvailable(),
): EtaSearchBarBackend =
    if (!robolectric && rendererAvailable) EtaSearchBarBackend.Coui else EtaSearchBarBackend.Fallback

/**
 * 安全 backdrop：仅 API 34+ 真机且浮动渲染器可用时启用 COUI 按钮/标签的背景模糊材质；
 * Robolectric 或渲染器不可用时返回 null，回退到 COUI 纯色形态，避免 remember { CouiFloatingRenderer.standalone() } 崩溃。
 */
@Composable
internal fun rememberEtaSafeBackdrop(backdrop: CouiBackdrop?): CouiBackdrop? {
    if (backdrop == null || Build.VERSION.SDK_INT < 34 || isRobolectricRuntime()) return null
    return if (remember { etaFloatingRendererAvailable() }) backdrop else null
}

/**
 * Eta 常驻搜索栏：真机 API 34+ 使用 COUI `SearchBar`（双胶囊模糊材质 + 取消/清除/IME 搜索），
 * Robolectric 等无法创建浮动渲染器的环境降级为同规格 COUI 风格静态搜索栏（仍支持展开/输入/清除/取消）。
 *
 * 受控 [query] 由调用方持有；[expanded] 省略时内部 rememberSaveable。取消会收起并清空查询，
 * 同时回调 [onCancel]；返回键在展开时等价于取消。
 */
@Composable
fun EtaSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    expanded: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    cancelText: String? = null,
    clearDescription: String? = null,
    onSearch: () -> Unit = {},
    onCancel: (() -> Unit)? = null,
    dark: Boolean = EtaTheme.isDark,
) {
    val resolvedCancelText = cancelText ?: stringResource(R.string.action_cancel)
    val resolvedClearDescription = clearDescription ?: stringResource(R.string.page_clear_84fcd7)
    var internalExpanded by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    val isExpanded = expanded ?: internalExpanded
    val updateExpanded: (Boolean) -> Unit = { next ->
        if (expanded == null) internalExpanded = next
        onExpandedChange?.invoke(next)
    }
    val collapse: () -> Unit = {
        if (enabled) {
            updateExpanded(false)
            if (query.isNotEmpty()) onQueryChange("")
            onCancel?.invoke()
        }
    }
    BackHandler(enabled = isExpanded && enabled) { collapse() }

    // 唤起一次渲染器探测（真机），让条件在组合内保持稳定可观察。
    val rendererAvailable = remember { etaFloatingRendererAvailable() }
    val useCoui = Build.VERSION.SDK_INT >= 34 && !isRobolectricRuntime() && rendererAvailable
    when {
        useCoui -> {
            val inBottomSheet = LocalEtaInBottomSheet.current
            val searchState = rememberCouiSearchBarState(isExpanded)
            val onExpandedChange: (Boolean) -> Unit = { next ->
                if (!next) {
                    updateExpanded(false)
                    if (query.isNotEmpty()) onQueryChange("")
                    onCancel?.invoke()
                } else if (enabled) {
                    updateExpanded(true)
                }
            }
            val onQueryChangeGuarded: (String) -> Unit = { next -> if (enabled) onQueryChange(next) }
            if (inBottomSheet) {
                // BottomSheet 已提供 LocalCouiBackdrop：省略显式源，直接采样 Sheet 容器背景。
                SearchBar(
                    modifier = Modifier.fillMaxWidth(),
                    state = searchState,
                    query = query,
                    onQueryChange = onQueryChangeGuarded,
                    onExpandedChange = onExpandedChange,
                    placeholder = placeholder,
                    cancelText = resolvedCancelText,
                    clearDescription = resolvedClearDescription,
                    dark = dark,
                    onSearch = onSearch,
                    enabled = enabled,
                )
            } else {
                val backdrop = rememberCouiBackdrop()
                val pageBackground = LocalEtaOverlaySurfaceColor.current
                    ?: CouiTheme.colorSchemeFor(dark).background
                Box(modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .couiBackdrop(backdrop)
                            .background(pageBackground),
                    )
                    SearchBar(
                        modifier = Modifier.fillMaxWidth(),
                        state = searchState,
                        query = query,
                        onQueryChange = onQueryChangeGuarded,
                        onExpandedChange = onExpandedChange,
                        placeholder = placeholder,
                        cancelText = resolvedCancelText,
                        clearDescription = resolvedClearDescription,
                        dark = dark,
                        backdrop = backdrop,
                        onSearch = onSearch,
                        enabled = enabled,
                    )
                }
            }
        }
        else -> EtaSearchBarFallback(
            query = query,
            onQueryChange = { next -> if (enabled) onQueryChange(next) },
            placeholder = placeholder,
            modifier = modifier,
            enabled = enabled,
            expanded = isExpanded,
            onExpand = { if (enabled) updateExpanded(true) },
            cancelText = resolvedCancelText,
            clearDescription = resolvedClearDescription,
            onSearch = onSearch,
            onCancel = collapse,
            dark = dark,
        )
    }
}

@Composable
private fun EtaSearchBarFallback(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier,
    enabled: Boolean,
    expanded: Boolean,
    onExpand: () -> Unit,
    cancelText: String,
    clearDescription: String,
    onSearch: () -> Unit,
    onCancel: () -> Unit,
    dark: Boolean,
) {
    val scheme = CouiTheme.colorSchemeFor(dark)
    val foreground = scheme.onSurface
    val secondary = scheme.onSurfaceVariant
    val background = scheme.container
    val shape = CouiCapsuleShape
    val focusManager = LocalFocusManager.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(CouiSearchBarDefaults.height)
            .testTag("eta_search_bar")
            .padding(horizontal = CouiSearchBarDefaults.horizontalMargin),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (!expanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(CouiSearchBarDefaults.surfaceHeight)
                    .clip(shape)
                    .background(background)
                    .semantics { contentDescription = placeholder }
                    .clickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClick = onExpand,
                    )
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EtaIcon(
                    imageVector = EtaIcons.Search,
                    contentDescription = null,
                    modifier = Modifier.size(EtaIconSizes.ListAction),
                    tint = secondary,
                )
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = placeholder,
                    style = TextStyle(color = secondary, fontSize = 15.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(CouiSearchBarDefaults.surfaceHeight)
                        .clip(shape)
                        .background(background)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EtaIcon(
                        imageVector = EtaIcons.Search,
                        contentDescription = null,
                        modifier = Modifier.size(EtaIconSizes.ListAction),
                        tint = secondary,
                    )
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        enabled = enabled,
                        readOnly = !enabled,
                        singleLine = true,
                        textStyle = TextStyle(color = foreground, fontSize = 15.sp),
                        cursorBrush = SolidColor(foreground),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                focusManager.clearFocus()
                                onSearch()
                            },
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = placeholder },
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) {
                                    BasicText(
                                        text = placeholder,
                                        style = TextStyle(color = secondary, fontSize = 15.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                    if (query.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .semantics { contentDescription = clearDescription }
                                .clickable(enabled = enabled, role = Role.Button) { onQueryChange("") },
                            contentAlignment = Alignment.Center,
                        ) {
                            EtaIcon(
                                imageVector = EtaIcons.Close1,
                                contentDescription = null,
                                modifier = Modifier.size(EtaIconSizes.Meta),
                                tint = foreground,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                BasicText(
                    text = cancelText,
                    style = TextStyle(color = foreground, fontSize = 14.sp),
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = enabled, role = Role.Button, onClick = onCancel)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** 语义块内使用的 onClick 冲突规避：与导入的 onClick 扩展同名时避免被参数遮蔽。 */
private fun androidx.compose.ui.semantics.SemanticsPropertyReceiver.setOnClick(action: () -> Boolean) {
    onClick(action = action)
}
