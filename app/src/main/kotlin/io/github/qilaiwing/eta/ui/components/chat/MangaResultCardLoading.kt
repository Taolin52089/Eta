package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Download
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MangaLoadingCard(
    messageId: String,
    isDownload: Boolean,
    maxCardWidth: androidx.compose.ui.unit.Dp,
) {
    var elapsedSeconds by remember(messageId) { mutableIntStateOf(0) }
    LaunchedEffect(messageId) {
        while (true) {
            delay(1_000L)
            elapsedSeconds += 1
        }
    }
    val transition = rememberInfiniteTransition(label = "manga_shimmer")
    val pulse by transition.animateFloat(
        initialValue = 0.36f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "manga_pulse",
    )
    val surfaceBg = MiuixTheme.colorScheme.surfaceContainerHigh
    val accent = MiuixTheme.colorScheme.primary
    val titleColor = MiuixTheme.colorScheme.onSurface
    val summaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth()
            .squircleSurface(color = surfaceBg, cornerRadius = 18.dp)
            .squircleBorder(0.75.dp, accent.copy(alpha = 0.16f), 18.dp)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.06f * pulse),
                        accent.copy(alpha = 0.14f * pulse),
                        accent.copy(alpha = 0.04f * pulse),
                    ),
                ),
            )
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (isDownload) {
                    Icons.Rounded.Download
                } else {
                    Icons.AutoMirrored.Rounded.MenuBook
                },
                contentDescription = null,
                tint = accent.copy(alpha = pulse),
                modifier = Modifier.size(20.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(
                    if (isDownload) {
                        R.string.manga_card_downloading
                    } else {
                        R.string.manga_card_loading
                    },
                ),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = titleColor,
            )
            if (elapsedSeconds > 0) {
                Text(
                    text = stringResource(
                        if (isDownload) {
                            R.string.manga_card_downloading_elapsed
                        } else {
                            R.string.manga_card_loading_elapsed
                        },
                        elapsedSeconds,
                    ),
                    fontSize = 12.sp,
                    color = summaryColor,
                )
            }
        }
    }
}
