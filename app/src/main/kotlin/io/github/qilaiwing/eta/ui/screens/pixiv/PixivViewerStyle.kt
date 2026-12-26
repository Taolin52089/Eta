package io.github.qilaiwing.eta.ui.screens.pixiv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

internal val ViewerOverlayBg = Color(0xCC0D0E12)
internal val ViewerDrawerBg = Color(0xF015171E)
internal val ViewerChipBg = Color(0x29FFFFFF)
internal const val VIEWER_STRIP_THUMB_MAX_PX = 360

@Composable
internal fun ViewerPillButton(
    label: String,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    compact: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = when {
        !enabled -> Color(0x22FFFFFF)
        highlighted -> Color(0xFF0096FA).copy(alpha = 0.85f)
        else -> Color(0x38FFFFFF)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .border(0.75.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = 9.dp),
    ) {
        if (icon != null) {
            EtaIcon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = if (enabled) 1f else 0.5f),
                modifier = Modifier.size(EtaIconSizes.Meta),
            )
            Spacer(modifier = Modifier.width(if (compact) 4.dp else 6.dp))
        }
        EtaText(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = if (enabled) 1f else 0.5f),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
