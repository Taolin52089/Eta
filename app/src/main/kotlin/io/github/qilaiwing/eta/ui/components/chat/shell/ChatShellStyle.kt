package io.github.qilaiwing.eta.ui.components.chat.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.ui.coui.EtaTheme

/**
 * 精简版扁平聊天配色：全部派生自当前 Eta/COUI 主题语义色（跟随 Monet 与纯黑），
 * 不再硬编码独立色板。
 */
@Immutable
internal data class FlatChatPalette(
    val isDark: Boolean,
    val pageBackground: Color,
    val surfaceElevated: Color,
    val surfaceMuted: Color,
    val borderSubtle: Color,
    val shadowColor: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accentBackground: Color,
    val accentForeground: Color,
    val disabledBackground: Color,
    val disabledForeground: Color,
)

@Composable
internal fun rememberFlatChatPalette(): FlatChatPalette {
    val colors = EtaTheme.colors
    val isDark = EtaTheme.isDark
    return remember(colors, isDark) {
        FlatChatPalette(
            isDark = isDark,
            pageBackground = colors.surface,
            surfaceElevated = colors.surfaceContainer,
            surfaceMuted = colors.surfaceContainerHigh,
            borderSubtle = colors.dividerLine,
            shadowColor = Color.Black.copy(alpha = if (isDark) 0.42f else 0.08f),
            textPrimary = colors.onSurface,
            textSecondary = colors.onSurfaceVariantSummary,
            accentBackground = colors.onSurface,
            accentForeground = colors.surface,
            disabledBackground = colors.onSurface.copy(alpha = if (isDark) 0.08f else 0.06f),
            disabledForeground = colors.disabledOnSurface,
        )
    }
}

@Composable
internal fun FlatCircleIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    enabled: Boolean = true,
    contentDescription: String? = null,
    palette: FlatChatPalette = rememberFlatChatPalette(),
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val elevation = if (palette.isDark) 2.dp else 4.dp
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .size(size)
            .shadow(
                elevation = elevation,
                shape = CircleShape,
                ambientColor = palette.shadowColor,
                spotColor = palette.shadowColor,
            )
            .clip(CircleShape)
            .background(palette.surfaceElevated, CircleShape)
            .border(0.5.dp, palette.borderSubtle, CircleShape)
            .then(semanticsModifier)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
