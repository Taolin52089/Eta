package io.github.qilaiwing.eta.ui.coui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Item
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.CouiMenuAnchor
import com.itos.coui.menu.CouiMenuDefaults
import com.itos.coui.menu.CouiMenuStyle
import com.itos.coui.menu.Menu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.text.CouiTextKind
import com.itos.coui.theme.CouiTheme
import kotlin.math.roundToInt

/**
 * Eta 菜单项：兼容 COUI `CouiMenuItem` 的字段，并补充 Eta 设置页需要的双行摘要 [summary] 与文字色 [contentColor]。
 * 双行摘要菜单无法用 COUI `CouiMenuItem` 表达，由 [EtaSummaryMenuPopup] 以同一套 COUI 颜色/圆角/排版绘制。
 */
data class EtaMenuItem<T>(
    val value: T,
    val text: String,
    val summary: String? = null,
    val icon: ImageVector? = null,
    val enabled: Boolean = true,
    val selected: Boolean = false,
    val dividerBefore: Boolean = false,
    val contentColor: Color = Color.Unspecified,
    val children: List<EtaMenuItem<T>> = emptyList(),
)

/** 设置页下拉项：`text` 为主文本，[summary] 为可选第二行说明。 */
data class EtaDropdownItem(
    val text: String,
    val summary: String? = null,
    val enabled: Boolean = true,
)

/** 菜单是否必须走 Eta 自绘弹出层：任何一项有摘要时 COUI `CouiMenuItem` 无法表达；Robolectric 下 COUI 菜单阴影无法创建。 */
internal fun etaMenuNeedsCustomPopup(items: List<EtaMenuItem<*>>, robolectric: Boolean = isRobolectricRuntime()): Boolean =
    robolectric || items.any { item -> !item.summary.isNullOrBlank() }

/**
 * Eta 统一菜单：
 * - 普通/多级/带图标菜单（无摘要、非 Robolectric）直接使用 COUI `Menu`，自动获得 COUI 的入退场、锚点定位、
 *   选中勾与背景模糊材质；
 * - 带双行摘要的菜单以及 Robolectric 环境使用 [EtaSummaryMenuPopup]，保持同样的 COUI 配色、圆角与交互语义。
 */
@Composable
fun <T> EtaMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<EtaMenuItem<T>>,
    onItemClick: (EtaMenuItem<T>) -> Unit,
    modifier: Modifier = Modifier,
    anchorBounds: IntRect? = null,
    anchor: CouiMenuAnchor? = null,
    offset: DpOffset = DpOffset.Zero,
    headerText: String? = null,
    style: CouiMenuStyle = CouiMenuDefaults.style(),
) {
    val useCustom = etaMenuNeedsCustomPopup(items)
    if (useCustom) {
        EtaSummaryMenuPopup(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            items = items,
            onItemClick = onItemClick,
            modifier = modifier,
            anchorBounds = anchorBounds ?: IntRect.Zero,
            offset = offset,
            headerText = headerText,
            style = style,
        )
        return
    }
    val couiItems = remember(items) {
        items.map { item ->
            CouiMenuItem(
                value = item,
                text = item.text,
                icon = item.icon,
                selected = item.selected,
                enabled = item.enabled,
                dividerBefore = item.dividerBefore,
                iconTint = item.contentColor.takeIf { it.isSpecified },
                children = item.children.map { child -> child.toCouiMenuItem() },
            )
        }
    }
    Menu(
        modifier = modifier,
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        items = couiItems,
        onItemClick = { couiItem -> onItemClick(couiItem.value) },
        showSelectionCheckmark = true,
        offset = offset,
        anchor = anchor,
        headerText = headerText,
        style = style,
    )
}

private fun <T> EtaMenuItem<T>.toCouiMenuItem(): CouiMenuItem<EtaMenuItem<T>> = CouiMenuItem(
    value = this,
    text = text,
    icon = icon,
    selected = selected,
    enabled = enabled,
    dividerBefore = dividerBefore,
    iconTint = contentColor.takeIf { it.isSpecified },
    children = emptyList(),
)

/**
 * 计算锚定弹出菜单的位置（像素，窗口坐标系）。
 *
 * 规则：
 * 1. 优先显示在锚点下方（`anchor.bottom + gap`），空间不足时翻到上方（`anchor.top - gap - popupHeight`）；
 * 2. 上下都放不下时选择空间更大的一侧并贴边；
 * 3. 水平方向与锚点起始边对齐，并夹在窗口可用区域内；
 * 4. 垂直方向始终夹在 [window] 内（调用方传入已扣除 IME 的可见窗口）。
 */
internal fun computeEtaMenuPosition(
    anchor: IntRect,
    window: IntRect,
    popupSize: IntSize,
    marginPx: Int,
    gapPx: Int,
): IntOffset {
    val minX = window.left + marginPx
    val maxX = (window.right - marginPx - popupSize.width).coerceAtLeast(minX)
    val x = anchor.left.coerceIn(minX, maxX)

    val minY = window.top + marginPx
    val maxY = (window.bottom - marginPx - popupSize.height).coerceAtLeast(minY)
    val below = anchor.bottom + gapPx
    val above = anchor.top - gapPx - popupSize.height
    val spaceBelow = (window.bottom - marginPx) - anchor.bottom
    val spaceAbove = anchor.top - (window.top + marginPx)
    val preferredY = when {
        spaceBelow >= popupSize.height + gapPx -> below
        spaceAbove >= popupSize.height + gapPx -> above
        spaceBelow >= spaceAbove -> below
        else -> above
    }
    return IntOffset(x, preferredY.coerceIn(minY, maxY))
}

/** 悬浮提示条位置：水平居中于锚点并夹在窗口内，优先显示在下方，空间不足时翻到上方。 */
internal fun computeEtaTooltipPosition(
    anchor: IntRect,
    window: IntRect,
    popupSize: IntSize,
    marginPx: Int,
    gapPx: Int,
    preferAbove: Boolean = false,
): IntOffset {
    val minX = window.left + marginPx
    val maxX = (window.right - marginPx - popupSize.width).coerceAtLeast(minX)
    val centeredX = anchor.left + (anchor.width - popupSize.width) / 2
    val x = centeredX.coerceIn(minX, maxX)

    val minY = window.top + marginPx
    val maxY = (window.bottom - marginPx - popupSize.height).coerceAtLeast(minY)
    val below = anchor.bottom + gapPx
    val above = anchor.top - gapPx - popupSize.height
    val spaceBelow = (window.bottom - marginPx) - anchor.bottom
    val spaceAbove = anchor.top - (window.top + marginPx)
    val fitsBelow = spaceBelow >= popupSize.height + gapPx
    val fitsAbove = spaceAbove >= popupSize.height + gapPx
    val preferredY = when {
        preferAbove && fitsAbove -> above
        fitsBelow -> below
        fitsAbove -> above
        spaceBelow >= spaceAbove -> below
        else -> above
    }
    return IntOffset(x, preferredY.coerceIn(minY, maxY))
}

/** Popup 定位器：把窗口底部收到的 IME 高度从可用区域中扣除，实现菜单/提示的键盘避让。 */
internal class EtaAnchoredPopupPositionProvider(
    private val imeBottomPx: Int = 0,
    private val marginPx: Int = 0,
    private val gapPx: Int = 0,
    private val offsetXPx: Int = 0,
    private val offsetYPx: Int = 0,
    private val tooltip: Boolean = false,
    private val preferAbove: Boolean = false,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val visibleWindow = IntRect(
            left = 0,
            top = 0,
            right = windowSize.width,
            bottom = (windowSize.height - imeBottomPx).coerceAtLeast(0),
        )
        val adjustedAnchor = anchorBounds.translate(offsetXPx, offsetYPx)
        return if (tooltip) {
            computeEtaTooltipPosition(
                anchor = adjustedAnchor,
                window = visibleWindow,
                popupSize = popupContentSize,
                marginPx = marginPx,
                gapPx = gapPx,
                preferAbove = preferAbove,
            )
        } else {
            computeEtaMenuPosition(
                anchor = adjustedAnchor,
                window = visibleWindow,
                popupSize = popupContentSize,
                marginPx = marginPx,
                gapPx = gapPx,
            )
        }
    }
}

/**
 * 自绘 COUI 风格菜单弹出层：用于双行摘要项与 Robolectric 环境。
 * 使用 Compose `Popup`（独立窗口、可返回键/外点关闭）并按 COUI Token 绘制表面、分隔线、选中勾与禁用态。
 */
@Composable
internal fun <T> EtaSummaryMenuPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<EtaMenuItem<T>>,
    onItemClick: (EtaMenuItem<T>) -> Unit,
    modifier: Modifier = Modifier,
    anchorBounds: IntRect,
    offset: DpOffset = DpOffset.Zero,
    headerText: String? = null,
    style: CouiMenuStyle = CouiMenuDefaults.style(),
) {
    if (!expanded) return
    val density = LocalDensity.current
    val imeInsets = rememberCouiImeInsets()
    val imeBottomPx = imeInsets.getBottom(density)
    val marginPx = with(density) { 8.dp.roundToPx() }
    val gapPx = with(density) { 6.dp.roundToPx() }
    val offsetXPx = with(density) { offset.x.roundToPx() }
    val offsetYPx = with(density) { offset.y.roundToPx() }
    val provider = remember(imeBottomPx, marginPx, gapPx, offsetXPx, offsetYPx) {
        EtaAnchoredPopupPositionProvider(
            imeBottomPx = imeBottomPx,
            marginPx = marginPx,
            gapPx = gapPx,
            offsetXPx = offsetXPx,
            offsetYPx = offsetYPx,
        )
    }
    val hasSummary = items.any { !it.summary.isNullOrBlank() }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
    ) {
        val shape = CouiMenuDefaults.shape
        Column(
            modifier = modifier
                .widthIn(min = if (hasSummary) 200.dp else 160.dp, max = if (hasSummary) 320.dp else 256.dp)
                .clip(shape)
                .background(style.colors.container)
                .border(0.5.dp, style.colors.outlineVariant, shape)
                .padding(vertical = 6.dp),
        ) {
            if (!headerText.isNullOrBlank()) {
                BasicText(
                    text = headerText,
                    style = style.headerTextStyle.copy(color = style.colors.onSurfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(top = 8.dp, bottom = 6.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                items.forEach { item ->
                    if (item.dividerBefore) {
                        EtaMenuDivider(style)
                    }
                    EtaSummaryMenuItem(
                        item = item,
                        style = style,
                        onClick = { onItemClick(item) },
                    )
                }
            }
        }
    }
}

@Composable
private fun EtaMenuDivider(style: CouiMenuStyle) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .height(1.dp)
            .background(style.colors.outlineVariant),
    )
}

@Composable
private fun <T> EtaSummaryMenuItem(
    item: EtaMenuItem<T>,
    style: CouiMenuStyle,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val dark = CouiTheme.isDark
    val contentColor = when {
        !item.enabled -> style.colors.onSurface.copy(alpha = 0.38f)
        item.contentColor.isSpecified -> item.contentColor
        item.selected -> style.colors.primary
        else -> style.colors.onSurface
    }
    val titleStyle = style.itemTextStyle.copy(color = contentColor)
    val summaryStyle = style.headerTextStyle.copy(
        color = if (!item.enabled) style.colors.onSurface.copy(alpha = 0.38f) else style.colors.onSurfaceVariant,
    )
    val interactionModifier = if (item.enabled) {
        Modifier
            .couiButtonFeedback(
                dark = dark,
                interactionSource = source,
                enabled = true,
                list = true,
            )
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { selected = item.selected }
    } else {
        Modifier.semantics(mergeDescendants = true) {
            selected = item.selected
            disabled()
            onClick { false }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(CouiMenuDefaults.itemShape)
            .then(interactionModifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (item.icon != null) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = contentColor,
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                text = item.text,
                style = titleStyle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!item.summary.isNullOrBlank()) {
                BasicText(
                    text = item.summary,
                    style = summaryStyle,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (item.selected && item.enabled) {
            Icon(
                imageVector = EtaIcons.Ok,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = style.colors.primary,
            )
        }
    }
}

/**
 * Eta 设置页下拉行（替代旧 `GlassDropdownPreference` / `GlassSpinnerPreference`）：
 * 视觉使用 COUI `Item`（标题、可选摘要、尾部当前值与上下双箭头），点击弹出 [EtaMenu]；
 * 所有项均无摘要时走 COUI 原生 `Menu`，任一项带摘要时使用双行摘要弹出层。
 */
@Composable
fun EtaDropdownPreference(
    title: String,
    items: List<EtaDropdownItem>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showValue: Boolean = true,
    titleColor: Color = Color.Unspecified,
    summary: String? = null,
    summaryColor: Color = Color.Unspecified,
    startAction: (@Composable () -> Unit)? = null,
    bottomAction: (@Composable () -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    var rowBounds by remember { mutableStateOf(IntRect.Zero) }
    val couiAnchor = rememberCouiMenuAnchor()
    val actualEnabled = enabled && items.isNotEmpty()
    val colors = EtaTheme.colors
    val dark = CouiTheme.isDark
    val resolvedTitleColor = titleColor.takeOrElse { colors.onSurface }
    val resolvedSummaryColor = summaryColor.takeOrElse { colors.onSurfaceVariantSummary }
    val actionColor = if (actualEnabled) colors.onSurfaceVariantActions else colors.disabledOnSurface

    LaunchedEffect(actualEnabled) {
        if (!actualEnabled) expanded = false
    }

    val menuItems = remember(items, selectedIndex) {
        items.mapIndexed { index, item ->
            EtaMenuItem(
                value = index,
                text = item.text,
                summary = item.summary,
                enabled = item.enabled,
                selected = index == selectedIndex,
            )
        }
    }

    Column(modifier = modifier) {
        Item(
            modifier = Modifier
                .couiMenuAnchor(couiAnchor)
                .onGloballyPositioned { coordinates ->
                    val bounds: Rect = coordinates.boundsInWindow()
                    rowBounds = IntRect(
                        left = bounds.left.roundToInt(),
                        top = bounds.top.roundToInt(),
                        right = bounds.right.roundToInt(),
                        bottom = bounds.bottom.roundToInt(),
                    )
                },
            icon = startAction,
            enabled = actualEnabled,
            dark = dark,
            onClick = if (actualEnabled) {
                {
                    expanded = true
                    couiAnchor.open { expanded = true }
                }
            } else {
                null
            },
            summary = summary?.takeIf { it.isNotEmpty() }?.let { text ->
                {
                    EtaCouiText(
                        text = text,
                        kind = CouiTextKind.ItemSummary,
                        color = if (actualEnabled) resolvedSummaryColor else colors.disabledOnSurface,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            trailing = {
                val value = items.getOrNull(selectedIndex)?.text
                // 尾部值限制在行宽约一半以内并单行省略，避免长选中值挤压标题。
                BoxWithConstraints {
                    val valueMaxWidth = (maxWidth * 0.55f - 20.dp).coerceAtLeast(0.dp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (showValue && !value.isNullOrEmpty()) {
                            EtaCouiText(
                                text = value,
                                kind = CouiTextKind.ItemValue,
                                color = actionColor,
                                modifier = Modifier.widthIn(max = valueMaxWidth),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = CouiIcons.Outlined.Popup,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = actionColor,
                        )
                    }
                }
            },
            title = {
                EtaCouiText(
                    text = title,
                    kind = CouiTextKind.ItemTitle,
                    color = if (actualEnabled) resolvedTitleColor else colors.disabledOnSurface,
                    maxLines = 2,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis,
                )
            },
        )
        if (bottomAction != null) {
            Box(modifier = Modifier.padding(horizontal = CouiPageDefaults.rowPadding)) {
                bottomAction()
            }
        }
    }

    EtaMenu(
        expanded = expanded && actualEnabled,
        onDismissRequest = { expanded = false },
        items = menuItems,
        onItemClick = { item ->
            expanded = false
            if (item.enabled) onSelectedIndexChange(item.value)
        },
        anchorBounds = rowBounds,
        anchor = couiAnchor,
    )
}

/** 旧 `GlassSpinnerPreference` 的语义化别名：支持双行摘要与单行禁用项的下拉设置行。 */
@Composable
fun EtaSpinnerPreference(
    title: String,
    items: List<EtaDropdownItem>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showValue: Boolean = true,
    titleColor: Color = Color.Unspecified,
    summary: String? = null,
    summaryColor: Color = Color.Unspecified,
    startAction: (@Composable () -> Unit)? = null,
    bottomAction: (@Composable () -> Unit)? = null,
) {
    EtaDropdownPreference(
        title = title,
        items = items,
        selectedIndex = selectedIndex,
        onSelectedIndexChange = onSelectedIndexChange,
        modifier = modifier,
        enabled = enabled,
        showValue = showValue,
        titleColor = titleColor,
        summary = summary,
        summaryColor = summaryColor,
        startAction = startAction,
        bottomAction = bottomAction,
    )
}

/**
 * Eta 通用动作菜单宿主：按钮/行在 [modifier] 上记录锚点，调用方通过 [onOpen] 打开菜单。
 * 与旧 `GlassPopup` 不同，菜单由 COUI `Menu` / Eta 摘要菜单独立窗口绘制，不再依赖 TopLayer。
 */
@Composable
fun <T> EtaAnchoredMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    items: List<EtaMenuItem<T>>,
    onItemClick: (EtaMenuItem<T>) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (open: () -> Unit) -> Unit,
) {
    var anchorBounds by remember { mutableStateOf(IntRect.Zero) }
    val couiAnchor = rememberCouiMenuAnchor()
    Box(
        modifier = modifier
            .onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInWindow()
                anchorBounds = IntRect(
                    bounds.left.roundToInt(),
                    bounds.top.roundToInt(),
                    bounds.right.roundToInt(),
                    bounds.bottom.roundToInt(),
                )
            }
            .couiMenuAnchor(couiAnchor),
    ) {
        content { couiAnchor.open { onExpandedChange(true) } }
        EtaMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            items = items,
            onItemClick = onItemClick,
            anchorBounds = anchorBounds,
            anchor = couiAnchor,
        )
    }
}
