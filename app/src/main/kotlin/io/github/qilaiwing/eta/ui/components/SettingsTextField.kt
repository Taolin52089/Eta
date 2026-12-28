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
import io.github.qilaiwing.eta.ui.coui.EtaSearchBar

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
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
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
 * 设置页/弹层统一搜索框：直接封装 COUI 常驻 `SearchBar`（[EtaSearchBar]）。
 *
 * - 真机 API 34+ 走 COUI 双胶囊模糊材质搜索栏（收起胶囊 → 点击展开 → 输入/清除/取消/IME 搜索）；
 * - Robolectric 或渲染器不可用时自动降级为同规格 COUI 风格静态搜索栏，交互与语义保持一致；
 * - `SearchBar` 自带 16dp 横向外边距，调用方外层不要再叠加水平 16dp padding。
 */
@Composable
internal fun SettingsSearchField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onChange: (String) -> Unit,
) {
    EtaSearchBar(
        query = value,
        onQueryChange = onChange,
        placeholder = label,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
    )
}
