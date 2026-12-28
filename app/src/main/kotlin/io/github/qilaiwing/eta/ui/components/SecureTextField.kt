package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.icon.Icon
import com.itos.coui.textfield.CouiTextFieldDefaults
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaTheme

/**
 * Eta 敏感文本输入框（用于 API Key、Bearer Token、OAuth Client Secret 等密钥）。
 *
 * 安全路径基于 foundation 的 [BasicSecureTextField]（COUI 没有安全输入等价物）：
 * - 默认使用 [KeyboardType.Ascii] 并关闭自动纠错，避免 `KeyboardType.Password` 触发 ColorOS 安全键盘
 *   导致相邻输入框切换焦点时软键盘切出切入或无法粘贴密钥；
 * - 密文遮罩、禁复制/剪切及密码语义由 [BasicSecureTextField] 负责。
 *
 * 外观与 COUI `TextField(title = ...)` 同构：静态顶部标题（[CouiTextFieldDefaults.titleStyle]）、
 * [CouiTextFieldDefaults.titledContentPadding] 内边距、[CouiTextFieldDefaults.colors] 配色、
 * 无自绘容器/描边，表面由外层 Group 卡片提供，与同页普通字段一致。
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
    val fieldColors = CouiTextFieldDefaults.colors()
    val contentColor = if (enabled) fieldColors.text else fieldColors.disabled
    BasicSecureTextField(
        state = state,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = CouiTextFieldDefaults.minHeight)
            .semantics { contentDescription = label },
        enabled = enabled,
        interactionSource = interaction,
        keyboardOptions = keyboardOptions,
        inputTransformation = inputTransformation,
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        // COUI 输入正文样式为 internal，用同规格 15sp 近似。
        textStyle = TextStyle(fontSize = 15.sp, lineHeight = 17.sp, color = contentColor),
        cursorBrush = SolidColor(fieldColors.cursor),
        decorator = { inner ->
            Row(
                modifier = Modifier.padding(CouiTextFieldDefaults.titledContentPadding),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    if (label.isNotEmpty()) {
                        BasicText(
                            text = label,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            style = CouiTextFieldDefaults.titleStyle().copy(color = contentColor),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
                trailingIcon?.invoke()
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
            modifier = Modifier.size(EtaIconSizes.Standard),
            imageVector = if (visible) EtaIcons.Hide else EtaIcons.Show,
            contentDescription = stringResource(
                if (visible) R.string.page_hide_bb0e7e else R.string.page_show_71b677,
            ),
            tint = if (enabled) colors.onSurfaceVariantActions else colors.disabledOnSurface,
        )
    }
}
