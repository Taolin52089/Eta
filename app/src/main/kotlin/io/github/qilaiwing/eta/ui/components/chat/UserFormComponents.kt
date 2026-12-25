package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.components.chat.shell.ChatGlassCornerRadius
import io.github.qilaiwing.eta.ui.components.chat.shell.chatGlassSurface
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 候选表单浮层与折叠摘要共用的材质规格：
 * 跟随底部输入框/实时任务清单的 24dp 玻璃容器；没有 backdrop 时退回到更清晰的主题容器
 * `surfaceContainerHigh` + outline 描边，不再使用工作过程卡片的浅灰 surfaceVariant 底。
 */
internal object UserFormCardStyle {
    val CornerRadius: Dp = ChatGlassCornerRadius
    val BorderWidth: Dp = 0.5.dp
    const val BorderAlpha: Float = 0.5f
    const val FallbackBorderAlpha: Float = 0.55f
    const val FALLBACK_SURFACE_TOKEN: String = "surfaceContainerHigh"
    val OptionCornerRadius: Dp = 10.dp
    val OptionMinHeight: Dp = 48.dp
    val IndicatorSize: Dp = 18.dp
    val InputMinHeight: Dp = 44.dp
    val ButtonMinHeight: Dp = 36.dp
    val ContentHorizontalPadding: Dp = 12.dp
    val ContentVerticalPadding: Dp = 10.dp
    /** 拖拽/键盘钳制后的最大可用高度：占窗口 88%，且不超过输入栏/任务清单/IME 之上的剩余空间。 */
    const val MAX_WINDOW_FRACTION: Float = 0.88f
    /** 手动拖拽的最小高度（若可用空间不足则按可用空间钳制，保证不压坏标题/操作区）。 */
    val MIN_DRAG_HEIGHT: Dp = 200.dp
    /** 未手动拖拽时展开表单的默认上限，保持原有合理的紧凑展开高度。 */
    val DEFAULT_EXPANDED_MAX_HEIGHT: Dp = 360.dp
    val ResizeHandleHeight: Dp = 22.dp
    val ResizeHandleWidth: Dp = 36.dp
}

internal enum class UserFormActionTone { Danger, Neutral, Subtle }

/** 候选表单操作按钮语义：提交醒目的红色主操作，跳过清晰中性，取消保持低调。 */
internal object UserFormActionRoles {
    val Submit: UserFormActionTone = UserFormActionTone.Danger
    val Skip: UserFormActionTone = UserFormActionTone.Neutral
    val Cancel: UserFormActionTone = UserFormActionTone.Subtle
    val Secondary: UserFormActionTone = UserFormActionTone.Subtle
}

/**
 * 消息流终态摘要卡与归档任务清单共用的卡片规格：
 * 10dp squircle、surfaceVariant 浅底、0.5dp outline(0.5 alpha)、36dp 标题栏与内缩分隔线。
 */
internal object UserFormSummaryStyle {
    val CornerRadius: Dp = WorkProcessCardStyle.CornerRadius
    val HeaderMinHeight: Dp = WorkProcessCardStyle.HeaderMinHeight
    val ContentHorizontalPadding: Dp = WorkProcessCardStyle.ContentHorizontalPadding
    val ContentVerticalPadding: Dp = WorkProcessCardStyle.ContentVerticalPadding
    val MaxDetailHeight: Dp = 220.dp
    const val FADED_ALPHA: Float = 0.72f
}

/** 纯函数便于单测断言：无玻璃采样时的兜底容器色明确来自 surfaceContainerHigh。 */
internal fun userFormFallbackSurfaceColor(surfaceContainerHigh: Color): Color = surfaceContainerHigh

/** 浮层：优先与输入框共享 backdrop 的玻璃材质；摘要/无采样场景使用 surfaceContainerHigh + outline。 */
@Composable
internal fun Modifier.userFormGlassSurface(
    glassBackdrop: Backdrop?,
    isDark: Boolean,
): Modifier {
    val colors = MiuixTheme.colorScheme
    val shape = remember(UserFormCardStyle.CornerRadius) {
        GlassShape(UserFormCardStyle.CornerRadius)
    }
    if (glassBackdrop != null) {
        return chatGlassSurface(
            backdrop = glassBackdrop,
            isDark = isDark,
            shape = shape,
            borderColor = colors.outline.copy(alpha = UserFormCardStyle.BorderAlpha),
            borderWidth = UserFormCardStyle.BorderWidth,
        )
    }
    val fill = userFormFallbackSurfaceColor(colors.surfaceContainerHigh)
    return squircleSurface(
        color = fill,
        cornerRadius = UserFormCardStyle.CornerRadius,
    ).squircleBorder(
        width = UserFormCardStyle.BorderWidth,
        color = colors.outline.copy(alpha = UserFormCardStyle.FallbackBorderAlpha),
        cornerRadius = UserFormCardStyle.CornerRadius,
    )
}

/** 单选圆点 / 多选勾选框，可独立复用于后续控件统一。 */
@Composable
internal fun UserFormChoiceIndicator(
    selected: Boolean,
    multiSelect: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val active = colors.primary
    val idleBorder = colors.outline.copy(alpha = 0.55f)
    val shape = if (multiSelect) RoundedCornerShape(5.dp) else CircleShape
    val background = when {
        selected -> active
        else -> Color.Transparent
    }
    val borderColor = when {
        !enabled && !selected -> colors.outline.copy(alpha = 0.28f)
        selected -> active
        else -> idleBorder
    }
    Box(
        modifier = modifier
            .size(UserFormCardStyle.IndicatorSize)
            .clip(shape)
            .background(background, shape)
            .border(width = if (selected) 0.dp else 1.5.dp, color = borderColor, shape = shape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            if (multiSelect) {
                Icon(
                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                    contentDescription = null,
                    modifier = Modifier.size(11.dp),
                    tint = colors.onPrimary,
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(colors.onPrimary),
                )
            }
        }
    }
}

/**
 * 选项字母徽章（A–H）：纯视觉标记，读屏通过选项 contentDescription 合并读取一次，不重复播报。
 */
@Composable
private fun UserFormOptionLetterBadge(
    letter: String,
    emphasized: Boolean,
    enabled: Boolean,
) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(7.dp)
    val background = when {
        emphasized -> colors.primary.copy(alpha = 0.16f)
        else -> colors.surfaceContainerHighest.copy(alpha = 0.78f)
    }
    val color = when {
        emphasized -> colors.primary
        enabled -> colors.onSurfaceVariantSummary
        else -> colors.onSurfaceVariantSummary.copy(alpha = 0.55f)
    }
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(shape)
            .background(background, shape)
            .border(
                width = if (emphasized) 0.5.dp else 0.dp,
                color = if (emphasized) colors.primary.copy(alpha = 0.32f) else Color.Transparent,
                shape = shape,
            )
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = color,
            maxLines = 1,
        )
    }
}

/** 推荐徽章：主色轻底提示，不覆盖当前选中态的视觉层级。 */
@Composable
internal fun UserFormRecommendedBadge(
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val shape = CircleShape
    val label = stringResource(R.string.user_form_recommended)
    Text(
        text = label,
        style = MiuixTheme.textStyles.footnote2.copy(
            fontSize = 10.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Medium,
        ),
        color = colors.primary,
        maxLines = 1,
        modifier = modifier
            .clearAndSetSemantics {}
            .clip(shape)
            .background(colors.primary.copy(alpha = 0.13f), shape)
            .border(0.5.dp, colors.primary.copy(alpha = 0.26f), shape)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** 问题级推荐理由区域：轻量主色底 + 推荐选项（含字母）+ 理由，无推荐时不渲染。 */
@Composable
internal fun UserFormRecommendationNote(
    letter: String?,
    optionLabel: String,
    reason: String,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val optionText = if (letter != null) "$letter · $optionLabel" else optionLabel
    val title = stringResource(R.string.user_form_recommendation_title, optionText)
    val reasonLabel = stringResource(R.string.user_form_recommendation_reason)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.primary.copy(alpha = 0.065f), shape)
            .border(0.5.dp, colors.primary.copy(alpha = 0.22f), shape)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.footnote2.copy(
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = colors.primary,
        )
        if (reason.isNotBlank()) {
            Text(
                text = stringResource(R.string.user_form_recommendation_reason_value, reasonLabel, reason),
                style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp, lineHeight = 16.sp),
                color = colors.onSurfaceVariantSummary,
            )
        }
    }
}

/**
 * 整行可点的选项：左侧单选/复选指示器 + A–H 字母徽章 + 标签/说明；
 * 推荐项额外显示主色徽章与轻主色底，但仍保持用户当前选中态更强的描边/底色。
 * 无障碍语义包含 Role（单选/复选）、selected、disabled、stateDescription 与 contentDescription；
 * 字母与“推荐”合并进 contentDescription，徽章本身不重复播报。
 */
@Composable
internal fun UserFormOptionRow(
    label: String,
    description: String,
    selected: Boolean,
    multiSelect: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    limitReached: Boolean = false,
    letter: String = "",
    recommended: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(UserFormCardStyle.OptionCornerRadius)
    val selectedState = stringResource(R.string.user_form_option_selected_state)
    val unselectedState = stringResource(R.string.user_form_option_unselected_state)
    val limitState = stringResource(R.string.user_form_option_limit_reached_state)
    val recommendedText = stringResource(R.string.user_form_recommended)
    val stateText = when {
        selected -> selectedState
        limitReached && !enabled -> limitState
        else -> unselectedState
    }
    val accessibleLabel = buildList {
        if (letter.isNotBlank()) add(letter)
        add(label)
        if (description.isNotBlank()) add(description)
        if (recommended) add(recommendedText)
    }.joinToString(" · ")
    val background = when {
        selected -> colors.primary.copy(alpha = 0.10f)
        recommended -> colors.primary.copy(alpha = 0.045f)
        else -> Color.Transparent
    }
    val borderColor = when {
        selected -> colors.primary.copy(alpha = 0.55f)
        recommended -> colors.primary.copy(alpha = 0.24f)
        else -> Color.Transparent
    }
    val borderWidth = when {
        selected -> 1.dp
        recommended -> 0.5.dp
        else -> 0.dp
    }
    val rowModifier = modifier
        .fillMaxWidth()
        .heightIn(min = UserFormCardStyle.OptionMinHeight)
        .clip(shape)
        .background(background, shape)
        .border(width = borderWidth, color = borderColor, shape = shape)
        .selectable(
            selected = selected,
            enabled = enabled,
            role = if (multiSelect) Role.Checkbox else Role.RadioButton,
            onClick = onClick,
        )
        .semantics {
            contentDescription = accessibleLabel
            stateDescription = stateText
            if (!enabled) disabled()
        }
    Row(
        modifier = rowModifier.padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UserFormChoiceIndicator(
            selected = selected,
            multiSelect = multiSelect,
            enabled = enabled,
        )
        if (letter.isNotBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            UserFormOptionLetterBadge(
                letter = letter,
                emphasized = selected || recommended,
                enabled = enabled,
            )
        }
        Spacer(modifier = Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.body2.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    ),
                    color = if (enabled) colors.onSurface else colors.onSurfaceVariantSummary.copy(alpha = 0.7f),
                    modifier = Modifier.weight(1f),
                )
                if (recommended) {
                    Spacer(modifier = Modifier.width(6.dp))
                    UserFormRecommendedBadge()
                }
            }
            if (description.isNotBlank()) {
                Text(
                    text = description,
                    style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp, lineHeight = 16.sp),
                    color = colors.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
    }
}

/** 表单内统一输入框（其他答案 / 备注）：主题描边与占位符，聚焦时主色描边。 */
@Composable
internal fun UserFormInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    maxChars: Int,
    modifier: Modifier = Modifier,
    maxLines: Int = 4,
    enabled: Boolean = true,
    onFocusChanged: (Boolean) -> Unit = {},
) {
    val colors = MiuixTheme.colorScheme
    val shape = RoundedCornerShape(UserFormCardStyle.OptionCornerRadius)
    var focused by remember { mutableStateOf(false) }
    val borderColor = if (focused) colors.primary.copy(alpha = 0.75f) else colors.outline.copy(alpha = 0.55f)
    val textStyle = MiuixTheme.textStyles.body2.copy(
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = if (enabled) colors.onSurface else colors.onSurfaceVariantSummary,
    )
    BasicTextField(
        value = value,
        onValueChange = { next -> onValueChange(next.take(maxChars.coerceAtLeast(0))) },
        enabled = enabled,
        textStyle = textStyle,
        cursorBrush = SolidColor(colors.primary),
        maxLines = maxLines,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = UserFormCardStyle.InputMinHeight)
            .clip(shape)
            .background(colors.surface, shape)
            .border(width = 1.dp, color = borderColor, shape = shape)
            .onFocusChanged {
                focused = it.isFocused
                onFocusChanged(it.isFocused)
            }
            .semantics {
                contentDescription = placeholder
                if (!enabled) disabled()
            },
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = textStyle.copy(color = colors.onSurfaceVariantSummary),
                        maxLines = maxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                innerTextField()
            }
        },
    )
}

/** 紧凑胶囊按钮：提交=主题 error 红色主操作；跳过=中性深色可读；取消/次要=低调文字按钮。 */
@Composable
internal fun UserFormActionButton(
    label: String,
    tone: UserFormActionTone,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    contentDescription: String = label,
    loadingDescription: String? = null,
) {
    val colors = MiuixTheme.colorScheme
    val shape = CircleShape
    val background = when (tone) {
        UserFormActionTone.Danger -> if (enabled) colors.error else colors.error.copy(alpha = 0.14f)
        UserFormActionTone.Neutral -> if (enabled) {
            colors.surfaceContainerHighest.copy(alpha = 0.72f)
        } else {
            Color.Transparent
        }
        UserFormActionTone.Subtle -> Color.Transparent
    }
    val contentColor = when (tone) {
        UserFormActionTone.Danger -> if (enabled) colors.onError else colors.error.copy(alpha = 0.62f)
        UserFormActionTone.Neutral -> if (enabled) colors.onSurface else colors.disabledOnSurface
        UserFormActionTone.Subtle -> if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSurface
    }
    val shapeBorder = when (tone) {
        UserFormActionTone.Neutral -> colors.outline.copy(alpha = if (enabled) 0.20f else 0.10f)
        else -> Color.Transparent
    }
    val horizontalPadding = when (tone) {
        UserFormActionTone.Danger -> 16.dp
        UserFormActionTone.Neutral -> 12.dp
        UserFormActionTone.Subtle -> 9.dp
    }
    val clickableModifier = Modifier
        .clip(shape)
        .background(background, shape)
        .border(
            width = if (tone == UserFormActionTone.Neutral) 0.5.dp else 0.dp,
            color = shapeBorder,
            shape = shape,
        )
        .clickable(
            enabled = enabled && !loading,
            role = Role.Button,
            onClick = onClick,
        )
        .semantics {
            this.contentDescription = contentDescription
            if (!enabled || loading) disabled()
            if (loading && loadingDescription != null) {
                stateDescription = loadingDescription
            }
        }
    Row(
        modifier = modifier
            .heightIn(min = UserFormCardStyle.ButtonMinHeight)
            .then(clickableModifier)
            .padding(horizontal = horizontalPadding, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(size = 14.dp)
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2.copy(
                fontSize = 13.sp,
                fontWeight = if (tone == UserFormActionTone.Danger) FontWeight.SemiBold else FontWeight.Medium,
                lineHeight = 18.sp,
            ),
            color = contentColor,
            maxLines = 1,
        )
    }
}

/** 已提交/已跳过等折叠摘要里的小状态胶囊。 */
@Composable
internal fun UserFormStateBadge(
    label: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MiuixTheme.colorScheme
    val shape = CircleShape
    val background = if (highlighted) {
        colors.primary.copy(alpha = 0.12f)
    } else {
        colors.surfaceContainerHighest.copy(alpha = 0.75f)
    }
    val color = if (highlighted) colors.primary else colors.onSurfaceVariantSummary
    Text(
        text = label,
        style = MiuixTheme.textStyles.footnote2.copy(
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            lineHeight = 14.sp,
        ),
        color = color,
        maxLines = 1,
        modifier = modifier
            .clip(shape)
            .background(background, shape)
            .border(width = 0.5.dp, color = color.copy(alpha = 0.25f), shape = shape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}
