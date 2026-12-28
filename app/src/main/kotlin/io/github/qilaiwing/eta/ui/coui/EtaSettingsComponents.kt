package io.github.qilaiwing.eta.ui.coui

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.CouiPageColors
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Footer
import com.itos.coui.layout.Group
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme

/**
 * Eta 设置页 COUI 组合件：全部基于 COUI `Group` / `Item` / `Divider` / `Footer` / `Switch` 与
 * `EtaTheme` / `EtaColors` / `EtaTypography` / `EtaIcons`，供设置类页面共享，避免逐页重复样板。
 * 页面只通过这里的语义行组合 COUI 组件，视觉随 COUI / ColorOS 17 主题（浅色/深色/纯黑/Monet）统一变化。
 */

/** 当前页面配色（COUI CouiPageColors，跟随深浅色与 Monet/纯黑主题）。 */
@Composable
fun rememberEtaPageColors(): CouiPageColors = CouiPageDefaults.themeColors(CouiTheme.isDark)

/**
 * 设置页分组：直接使用 COUI 原生 `Group`（标题/页脚/卡片/间距全部由 COUI 绘制）。
 * 长标题按 COUI 行为完整换行显示，不再自绘截断。
 */
@Composable
fun EtaSettingsGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    footer: String? = null,
    headerActions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Group(
        modifier = modifier,
        title = title,
        footer = footer,
        headerActions = headerActions,
        colors = rememberEtaPageColors(),
        content = content,
    )
}

/**
 * 独立输入框的 COUI 卡片表面：COUI `TextField` 本身不绘制背景，必须放入 `Group` 或同规格圆角卡片才可见。
 * 与 `Group` 内层卡片共用同一形状、卡片色与 16dp 行内留白，供无法直接嵌套 `Group` 的独立输入框使用。
 */
@Composable
fun EtaTextFieldSurface(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = rememberEtaPageColors()
    Box(
        modifier = modifier
            .clip(CouiPageDefaults.shape)
            .background(colors.card),
        content = content,
    )
}

/** 组内分隔线：包装 COUI `Divider`，透传缩进与颜色。 */
@Composable
fun EtaDivider(
    modifier: Modifier = Modifier,
    startIndent: androidx.compose.ui.unit.Dp = CouiPageDefaults.rowPadding,
    endIndent: androidx.compose.ui.unit.Dp = CouiPageDefaults.rowPadding,
    color: Color = CouiTheme.colorScheme.outlineVariant,
) {
    Divider(modifier = modifier, startIndent = startIndent, endIndent = endIndent, color = color)
}

/** 分组说明文字：直接使用 COUI 原生 `Footer`。 */
@Composable
fun EtaFooter(
    text: String,
    modifier: Modifier = Modifier,
) {
    Footer(
        modifier = modifier,
        text = text,
        color = EtaTheme.colors.onSurfaceVariantSummary,
    )
}

/**
 * 基于 COUI 文字排版 Token 的文本：默认直接使用 COUI 原生 `Text`（其内部 BasicText 默认换行）。
 * 仅当调用方要求 `softWrap = false`（COUI `Text` 无此参数，如行尾单行值）时才用同一
 * [rememberCouiTextStyle] 样式走 `BasicText`。
 */
@Composable
internal fun EtaCouiText(
    text: String,
    kind: CouiTextKind,
    color: Color,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    textAlign: TextAlign? = null,
) {
    if (softWrap) {
        Text(
            modifier = modifier,
            text = text,
            kind = kind,
            color = color,
            textAlign = textAlign,
            maxLines = maxLines,
            overflow = overflow,
        )
        return
    }
    val baseStyle = rememberCouiTextStyle(kind)
    BasicText(
        text = text,
        modifier = modifier,
        style = baseStyle.copy(
            color = color,
            textAlign = textAlign ?: baseStyle.textAlign,
        ),
        maxLines = maxLines,
        softWrap = false,
        overflow = overflow,
    )
}

/** COUI `Item` 主标题（ItemTitle）：在可用宽度内最多两行，超出省略，不与尾部内容重叠。 */
@Composable
fun EtaItemTitle(
    text: String,
    enabled: Boolean = true,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    maxLines: Int = 2,
) {
    val colors = EtaTheme.colors
    EtaCouiText(
        text = text,
        kind = CouiTextKind.ItemTitle,
        color = color.takeOrElse { if (enabled) colors.onSurface else colors.disabledOnSurface },
        modifier = modifier,
        maxLines = maxLines,
        softWrap = true,
        overflow = TextOverflow.Ellipsis,
    )
}

/** COUI `Item` 摘要（ItemSummary）：在可用宽度内最多两行，超出省略。 */
@Composable
fun EtaItemSummary(
    text: String,
    enabled: Boolean = true,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    maxLines: Int = 2,
) {
    val colors = EtaTheme.colors
    EtaCouiText(
        text = text,
        kind = CouiTextKind.ItemSummary,
        color = color.takeOrElse {
            if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSurface
        },
        modifier = modifier,
        maxLines = maxLines,
        softWrap = true,
        overflow = TextOverflow.Ellipsis,
    )
}

/** COUI `Item` 尾部值文本（ItemValue）：单行省略，调用方可配合 `widthIn(max = ...)` 限制最大宽度。 */
@Composable
fun EtaItemValue(
    text: String,
    color: Color = Color.Unspecified,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = EtaTheme.colors
    EtaCouiText(
        text = text,
        kind = CouiTextKind.ItemValue,
        color = color.takeOrElse {
            if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSurface
        },
        modifier = modifier,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun EtaItemLeadingIcon(
    icon: ImageVector?,
    enabled: Boolean,
) {
    if (icon == null) return
    val colors = EtaTheme.colors
    EtaIcon(
        imageVector = icon,
        contentDescription = null,
        modifier = Modifier.size(EtaIconSizes.ListAction),
        tint = if (enabled) colors.onSurfaceVariantActions else colors.disabledOnSurface,
    )
}

@Composable
private fun EtaItemChevron(enabled: Boolean) {
    EtaIcon(
        imageVector = EtaIcons.ChevronForward,
        contentDescription = null,
        modifier = Modifier.size(EtaIconSizes.Inline),
        tint = if (enabled) EtaTheme.colors.onSurfaceVariantActions else EtaTheme.colors.disabledOnSurface,
    )
}

/** 普通信息行（不可点击）：COUI `Item` + `EtaItemTitle` / `EtaItemSummary`。 */
@Composable
fun EtaInfoItem(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    titleColor: Color = Color.Unspecified,
) {
    val dark = CouiTheme.isDark
    Item(
        modifier = modifier,
        icon = icon?.let { leading -> { EtaItemLeadingIcon(leading, enabled) } },
        title = { EtaItemTitle(text = title, enabled = enabled, color = titleColor) },
        summary = summary?.takeIf { it.isNotBlank() }?.let { text ->
            { EtaItemSummary(text = text, enabled = enabled) }
        },
        trailing = { trailing?.invoke() },
        enabled = enabled,
        dark = dark,
    )
}

/** 可点击导航行：COUI `Item` + 尾部值/自定义图标 + Chevron，对应旧 ArrowPreference 的常用形态。 */
@Composable
fun EtaNavItem(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    value: String? = null,
    valueColor: Color = Color.Unspecified,
    trailing: (@Composable () -> Unit)? = null,
    showChevron: Boolean = true,
    highlighted: Boolean = false,
    titleColor: Color = Color.Unspecified,
) {
    val dark = CouiTheme.isDark
    val colors = EtaTheme.colors
    val resolvedTitleColor = titleColor.takeOrElse {
        if (highlighted && enabled) colors.primary else Color.Unspecified
    }
    Item(
        modifier = modifier,
        icon = icon?.let { leading -> { EtaItemLeadingIcon(leading, enabled) } },
        title = { EtaItemTitle(text = title, enabled = enabled, color = resolvedTitleColor) },
        summary = summary?.takeIf { it.isNotBlank() }?.let { text ->
            { EtaItemSummary(text = text, enabled = enabled) }
        },
        trailing = trailing ?: {
            if (value != null || showChevron) {
                // 尾部值最多占行宽约一半，超出单行省略，避免挤压/覆盖标题。
                BoxWithConstraints {
                    val valueMaxWidth = (
                        maxWidth * 0.55f - if (showChevron) 22.dp else 0.dp
                        ).coerceAtLeast(0.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (value != null) {
                            EtaItemValue(
                                text = value,
                                color = valueColor,
                                enabled = enabled,
                                modifier = Modifier.widthIn(max = valueMaxWidth),
                            )
                            if (showChevron) {
                                Spacer(Modifier.width(4.dp))
                            }
                        }
                        if (showChevron) {
                            EtaItemChevron(enabled)
                        }
                    }
                }
            }
        },
        onClick = onClick,
        enabled = enabled,
        dark = dark,
    )
}

/** 开关行：按 COUI 规范由整行 `Item` 拥有点击与 `Role.Switch` 语义，尾部滑块只保留拖动并共用同一 interactionSource。 */
@Composable
fun EtaSwitchItem(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    extraTrailing: (@Composable () -> Unit)? = null,
    summaryMaxLines: Int = 2,
    loading: Boolean = false,
    loadingDescription: String? = null,
) {
    val dark = CouiTheme.isDark
    val view = LocalView.current
    val source = remember { MutableInteractionSource() }
    val interactive = enabled && !loading
    Item(
        modifier = modifier
            .couiButtonFeedback(dark, source, interactive, list = true)
            .toggleable(checked, source, null, interactive, Role.Switch) { target ->
                view.performCouiHapticFeedback(CouiHapticFeedback.Switch)
                onCheckedChange(target)
            },
        icon = icon?.let { leading -> { EtaItemLeadingIcon(leading, enabled) } },
        title = { EtaItemTitle(text = title, enabled = enabled) },
        summary = summary?.takeIf { it.isNotBlank() }?.let { text ->
            { EtaItemSummary(text = text, enabled = enabled, maxLines = summaryMaxLines) }
        },
        trailing = {
            extraTrailing?.invoke()
            EtaSwitch(
                checked = checked,
                onCheckedChange = null,
                onDragCheckedChange = onCheckedChange,
                interactionSource = source,
                enabled = enabled,
                loading = loading,
                loadingDescription = loadingDescription,
                dark = dark,
            )
        },
        enabled = enabled,
        dark = dark,
    )
}
