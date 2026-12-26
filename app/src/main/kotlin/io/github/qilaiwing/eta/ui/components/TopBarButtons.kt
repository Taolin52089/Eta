package io.github.qilaiwing.eta.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.itos.coui.button.Button
import com.itos.coui.button.CouiButtonStyle
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarButton
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.app.LocalShowTopBarBackButton
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes

/**
 * COUI 顶栏按钮统一入口：真机优先使用 COUI [TopAppBarButton]（原生浮动材质、按压与光效）；
 * 当浮层渲染器无法在当前环境创建（例如 Robolectric 或个别 ROM 的 Mesh/RuntimeShader 限制）时，
 * 按迁移方案降级为 COUI 透明 [Button] 纯图标按钮，保持点击、禁用语义与无障碍描述不变。
 */
@Composable
internal fun EtaTopBarButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val clickModifier = modifier.semantics {
        if (!enabled) disabled()
    }
    val guardedOnClick: () -> Unit = { if (enabled) onClick() }
    val renderer = remember {
        // COUI TopAppBarButton 默认构造浮动渲染器，其 Skia Mesh 在 Robolectric/Native 图形下不可用。
        runCatching { CouiFloatingRenderer.standalone() }.getOrNull()
    }
    if (renderer != null) {
        TopAppBarButton(
            modifier = clickModifier,
            onClick = guardedOnClick,
            enabled = true,
            renderer = renderer,
        ) {
            content()
        }
    } else {
        Button(
            modifier = clickModifier.size(40.dp),
            onClick = guardedOnClick,
            dark = CouiTheme.isDark,
            style = CouiButtonStyle.Transparent,
            contentPadding = PaddingValues(0.dp),
        ) {
            content()
        }
    }
}

@Composable
internal fun EtaTopBarIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
) {
    val resolvedTint = if (tint != Color.Unspecified) tint else CouiTheme.contentColor
    EtaTopBarButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
    ) {
        EtaIcon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(EtaIconSizes.Standard),
            tint = if (enabled) resolvedTint else resolvedTint.copy(alpha = 0.38f),
        )
    }
}

/**
 * 二级页面统一 COUI 返回按钮，保持图标、语义、RTL 方向与点击区域一致；双栏详情根页可按需隐藏。
 */
@Composable
fun TopBarBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!LocalShowTopBarBackButton.current) return
    val backDescription = stringResource(R.string.action_back)
    EtaTopBarButton(onClick = onClick, modifier = modifier) {
        Icon(
            imageVector = CouiIcons.Filled.Back,
            contentDescription = backDescription,
            modifier = Modifier.size(24.dp),
        )
    }
}

/**
 * COUI 顶栏动作按钮：统一 24.dp 图标尺寸，并在禁用态阻断点击与补齐无障碍语义。
 */
@Composable
internal fun TopBarActionButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
) {
    EtaTopBarIconButton(
        icon = icon,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier.semantics(mergeDescendants = true) { role = Role.Button },
        enabled = enabled,
        tint = tint,
    )
}
