package io.github.qilaiwing.eta.ui.screens.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

internal val ReaderBackground = Color(0xFF0A0A0C)
internal val ReaderOverlayBg = Color(0xD9111216)
internal val ReaderCardBg = Color(0xFF1A1C22)
internal val ReaderAccent = Color(0xFF5B9CFF)
internal val ReaderTextPrimary = Color(0xFFF5F6FA)
internal val ReaderTextSecondary = Color(0xFFB4B9C6)

@Composable
internal fun ReaderLoadingPlaceholder(onTap: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onTap,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EtaLoadingIndicator(size = 34.dp)
            EtaText(
                text = stringResource(R.string.manga_reader_loading),
                color = ReaderTextSecondary,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
internal fun ReaderErrorView(
    message: String,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(ReaderCardBg)
                .padding(24.dp),
        ) {
            EtaIcon(
                imageVector = Icons.Rounded.WifiOff,
                contentDescription = null,
                tint = ReaderAccent,
                modifier = Modifier.size(36.dp),
            )
            EtaText(
                text = message.take(300),
                color = ReaderTextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
            EtaText(
                text = stringResource(R.string.manga_reader_network_hint),
                color = ReaderTextSecondary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ReaderPillButton(
                    label = stringResource(R.string.manga_card_retry),
                    icon = Icons.Rounded.Refresh,
                    enabled = true,
                    highlighted = true,
                    onClick = onRetry,
                )
                ReaderPillButton(
                    label = stringResource(R.string.manga_card_open_settings),
                    icon = Icons.Rounded.Settings,
                    enabled = true,
                    onClick = onOpenSettings,
                )
            }
        }
    }
}

@Composable
internal fun ReaderIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        EtaIcon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = ReaderTextPrimary,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
internal fun ReaderPillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    highlighted: Boolean = false,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = when {
        highlighted -> ReaderAccent
        enabled -> Color(0x28FFFFFF)
        else -> Color(0x12FFFFFF)
    }
    val fg = if (enabled) ReaderTextPrimary else ReaderTextSecondary.copy(alpha = 0.45f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(
            space = if (compact) 2.dp else 4.dp,
            alignment = Alignment.CenterHorizontally,
        ),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(
                horizontal = if (compact) 6.dp else 12.dp,
                vertical = 8.dp,
            ),
    ) {
        EtaIcon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(if (compact) 14.dp else 16.dp),
        )
        EtaText(
            text = label,
            color = fg,
            fontSize = if (compact) 11.sp else 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
