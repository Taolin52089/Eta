package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.itos.coui.textfield.TextField

/**
 * 设置页单行/多行文本输入：普通输入使用 COUI `TextField`（`TextFieldState` 重载，支持
 * [InputTransformation] 与草稿同步），密钥输入复用 MIT 的安全输入包装 [SecureTextField] 并附带显隐按钮。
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
