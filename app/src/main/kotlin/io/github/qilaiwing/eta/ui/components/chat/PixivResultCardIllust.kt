package io.github.qilaiwing.eta.ui.components.chat

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.pixiv.PixivCardIllust
import io.github.qilaiwing.eta.agent.pixiv.PixivRuntime
import io.github.qilaiwing.eta.ui.components.StatusError
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
private fun TileBadge(text: String, bg: Color) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote2,
        fontWeight = FontWeight.SemiBold,
        color = Color.White,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PixivSingleIllustCardBody(
    detail: PixivCardIllust,
    appContext: Context,
    onOpenViewer: () -> Unit,
) {
    val repo = remember(appContext) { PixivRuntime.get(appContext) }
    val targetUrl = detail.previewUrl.ifBlank { detail.thumbUrl }
    val cached = remember(targetUrl) {
        repo.imageLoader.getCachedDisplay(targetUrl, maxWidthPx = 1280)
    }
    var bmp by remember(targetUrl) { mutableStateOf(cached) }
    var loading by remember(targetUrl) { mutableStateOf(cached == null && targetUrl.isNotBlank()) }
    var failed by remember(targetUrl) { mutableStateOf(cached == null && targetUrl.isBlank()) }
    var retryNonce by remember(targetUrl) { mutableIntStateOf(0) }

    LaunchedEffect(targetUrl, retryNonce) {
        val existing = bmp
        if (existing != null && !existing.isRecycled) {
            loading = false
            failed = false
            return@LaunchedEffect
        }
        if (targetUrl.isBlank()) {
            loading = false
            failed = true
            return@LaunchedEffect
        }
        loading = true
        failed = false
        val loaded = repo.loadDisplay(targetUrl, maxWidthPx = 1280)
        bmp = loaded
        loading = false
        failed = loaded == null
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        PixivCardHeader(
            icon = Icons.Rounded.Palette,
            title = stringResource(R.string.pixiv_card_title_illust),
            subtitle = "#${detail.id}",
            badge = if (detail.pageCount > 1) "${detail.pageCount}P" else null,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.25f)
                .clip(RoundedCornerShape(14.dp))
                .background(MiuixTheme.colorScheme.surfaceContainerHighest)
                .clickable {
                    if (failed) {
                        if (targetUrl.isNotBlank()) retryNonce += 1
                    } else {
                        onOpenViewer()
                    }
                },
        ) {
            val loaded = bmp
            when {
                loaded != null && !loaded.isRecycled -> {
                    Image(
                        bitmap = loaded.asImageBitmap(),
                        contentDescription = detail.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                failed -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(16.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(
                            text = stringResource(R.string.pixiv_card_load_failed),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (targetUrl.isNotBlank()) {
                            Text(
                                text = stringResource(R.string.pixiv_card_confirm_retry),
                                style = MiuixTheme.textStyles.footnote2,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                        }
                    }
                }
                loading || targetUrl.isNotBlank() -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        CircularProgressIndicator(size = 24.dp)
                    }
                }
                else -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }
            if (detail.isR18) {
                Box(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                    TileBadge(text = "R-18", bg = StatusError.copy(alpha = 0.9f))
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = detail.title.ifBlank { "Pixiv #${detail.id}" },
                style = MiuixTheme.textStyles.subtitle,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val stats = buildString {
                if (detail.userName.isNotBlank()) append(detail.userName)
                if (detail.totalBookmarks > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("♥ ${formatCompactCount(detail.totalBookmarks)}")
                }
                if (detail.totalView > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("👁 ${formatCompactCount(detail.totalView)}")
                }
            }
            if (stats.isNotEmpty()) {
                Text(
                    text = stats,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }

        if (detail.tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                detail.tags.take(6).forEach { tag ->
                    Text(
                        text = "#$tag",
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }
        }

        if (detail.caption.isNotBlank()) {
            Text(
                text = detail.caption,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }

        CardActionButton(
            text = stringResource(R.string.pixiv_card_open_viewer),
            icon = Icons.Rounded.Fullscreen,
            primary = true,
            onClick = onOpenViewer,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
