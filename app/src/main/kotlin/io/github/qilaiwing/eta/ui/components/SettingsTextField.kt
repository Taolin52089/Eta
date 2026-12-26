package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.itos.coui.textfield.TextField
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaTextFieldSurface
import io.github.qilaiwing.eta.ui.coui.EtaTheme

/**
 * 设置页单行/多行文本输入：普通输入使用 COUI `TextField`（`TextFieldState` 重载，支持
 * [InputTransformation] 与草稿同步），密钥输入复用 MIT 的安全输入包装 [SecureTextField] 并附带显隐按钮。
 *
 * COUI `TextField` 是无边框输入行，本身不绘制卡片背景；普通字段需要放在 `Group`/`EtaSettingsGroup`
 * 等卡片表面内。独立于分组之外的搜索框请使用 [SettingsSearchField]，它自带同规格 COUI 卡片表面。
 */
@Composable
internal fun SettingsTextField(
    label: String,
    value: String,
    secret: Boolean = false,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    inputTransformation: InputTransformation? = if (singleLine) TrimWhitespace else null,
    onChange: (String) -> Unit,
) {
    var visible by rememberSaveable(label) { mutableStateOf(false) }
    val fieldState = rememberDraftTextFieldState(value, onChange)
    if (secret) {
        SecureTextField(
            state = fieldState,
            inputTransformation = inputTransformation,
            label = label,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            visible = visible,
            trailingIcon = {
                SecretVisibilityToggleButton(
                    visible = visible,
                    enabled = enabled,
                    onToggle = { visible = !visible },
                )
            },
        )
    } else {
        TextField(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            state = fieldState,
            enabled = enabled,
            minLines = 1,
            maxLines = if (singleLine) 1 else 6,
            inputTransformation = inputTransformation,
            title = label,
        )
    }
}

/**
 * 独立搜索输入框：COUI 搜索行（放大镜 + 占位文案）放入标准圆角卡片表面，
 * 保证脱离 `Group` 使用时仍有可见容器、可点击输入与稳定的无障碍描述。
 */
@Composable
internal fun SettingsSearchField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onChange: (String) -> Unit,
) {
    val fieldState = rememberDraftTextFieldState(value, onChange)
    val colors = EtaTheme.colors
    EtaTextFieldSurface(modifier = modifier.fillMaxWidth()) {
        TextField(
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = label },
            state = fieldState,
            enabled = enabled,
            minLines = 1,
            maxLines = 1,
            inputTransformation = null,
            placeholder = label,
            leading = {
                EtaIcon(
                    imageVector = EtaIcons.Search,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = colors.onSurfaceVariantActions,
                )
            },
        )
    }
}
