package io.github.qilaiwing.eta.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.icon.Icon
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaTheme

// 保留原 Miuix TextField 的浮动标签指标：普通 17sp，悬浮 10sp，聚焦描边 2dp。
private val SecureTextFieldBorderWidth = 2.dp
private val SecureFieldInsideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
private const val SecureLabelNormalSp = 17f
private const val SecureLabelFloatingSp = 10f

/**
 * Eta 敏感文本输入框（用于 API Key、Bearer Token、OAuth Client Secret 等密钥）。
 *
 * 实现仍基于 foundation 的 [BasicSecureTextField]（COUI 没有安全输入等价物）：
 * - 默认使用 [KeyboardType.Ascii] 并关闭自动纠错，避免 `KeyboardType.Password` 触发 ColorOS 安全键盘
 *   导致相邻输入框切换焦点时软键盘切出切入或无法粘贴密钥；
 * - 密文遮罩、禁复制/剪切及密码语义由 [BasicSecureTextField] 负责；
 * - 外观改用 COUI 圆角、容器色、强调色描边与 Eta 排版，不再引用 Miuix 颜色/方形容器。
 */
@Composable
internal fun SecureTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    visible: Boolean = false,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions(
        autoCorrectEnabled = false,
        keyboardType = KeyboardType.Ascii,
    ),
    inputTransformation: InputTransformation? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hasText by remember(state) { derivedStateOf { state.text.isNotEmpty() } }
    val labelFloating = label.isNotEmpty() && hasText
    val colors = EtaTheme.colors
    val shape = CouiPageDefaults.shape
    val borderWidthState = animateDpAsState(if (focused) SecureTextFieldBorderWidth else 0.dp, label = "secure_field_border")
    val borderColorState = animateColorAsState(
        if (focused) colors.primary else colors.dividerLine,
        label = "secure_field_border_color",
    )
    val containerColor = if (enabled) colors.surfaceContainerHigh else colors.surfaceContainer
    val labelOffsetState = animateDpAsState(
        if (labelFloating) -SecureFieldInsideMargin.calculateTopPadding() / 2 - 2.dp else 0.dp,
        label = "secure_field_label_offset",
    )
    val labelScaleState = animateFloatAsState(
        if (labelFloating) SecureLabelFloatingSp / SecureLabelNormalSp else 1f,
        label = "secure_field_label_scale",
    )
    val hasTrailingIcon = trailingIcon != null
    val layoutDirection = LocalLayoutDirection.current
    val startPadding = SecureFieldInsideMargin.calculateStartPadding(layoutDirection)
    val paddingModifier = remember(hasTrailingIcon, startPadding) {
        if (hasTrailingIcon) {
            Modifier.padding(
                start = startPadding,
                top = SecureFieldInsideMargin.calculateTopPadding(),
                bottom = SecureFieldInsideMargin.calculateBottomPadding(),
            )
        } else {
            Modifier.padding(SecureFieldInsideMargin)
        }
    }
    val cursorBrush = remember(colors.primary) { SolidColor(colors.primary) }
    val isLtr = layoutDirection == LayoutDirection.Ltr
    val textColor = if (enabled) colors.onSurface else colors.disabledOnSurface

    BasicSecureTextField(
        state = state,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
        enabled = enabled,
        interactionSource = interaction,
        keyboardOptions = keyboardOptions,
        inputTransformation = inputTransformation,
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        textStyle = EtaTheme.textStyles.main.copy(color = textColor),
        cursorBrush = cursorBrush,
        decorator = { inner ->
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(containerColor)
                    .border(width = borderWidthState.value, color = borderColorState.value, shape = shape),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.weight(1f).then(paddingModifier),
                        contentAlignment = Alignment.TopStart,
                    ) {
                        if (label.isNotEmpty()) {
                            Text(
                                text = label,
                                kind = CouiTextKind.ItemSummary,
                                color = if (enabled) colors.onSurfaceVariantSummary else colors.disabledOnSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Start,
                                modifier = Modifier
                                    .offset { IntOffset(0, labelOffsetState.value.roundToPx()) }
                                    .graphicsLayer {
                                        val s = labelScaleState.value
                                        scaleX = s
                                        scaleY = s
                                        transformOrigin = TransformOrigin(if (isLtr) 0f else 1f, 0f)
                                    },
                            )
                        }
                        Box(
                            modifier = Modifier.offset(y = if (labelFloating) SecureFieldInsideMargin.calculateTopPadding() / 2 else 0.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            inner()
                        }
                    }
                    trailingIcon?.let { icon ->
                        Box(modifier = Modifier.padding(end = 6.dp)) {
                            icon()
                        }
                    }
                }
            }
        },
    )
}

@Composable
internal fun SecretVisibilityToggleButton(
    visible: Boolean,
    enabled: Boolean = true,
    onToggle: () -> Unit,
) {
    val colors = EtaTheme.colors
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            modifier = Modifier.size(22.dp),
            imageVector = if (visible) EtaIcons.Hide else EtaIcons.Show,
            contentDescription = stringResource(
                if (visible) R.string.page_hide_bb0e7e else R.string.page_show_71b677,
            ),
            tint = if (enabled) colors.onSurfaceVariantActions else colors.disabledOnSurface,
        )
    }
}
