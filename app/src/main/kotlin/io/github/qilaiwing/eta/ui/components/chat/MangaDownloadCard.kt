package io.github.qilaiwing.eta.ui.components.chat

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaDownloadSummary
import io.github.qilaiwing.eta.agent.manga.MangaExportFormat
import java.util.Locale
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MangaDownloadCard(
    summary: MangaDownloadSummary,
    maxCardWidth: androidx.compose.ui.unit.Dp,
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val surfaceBg = MiuixTheme.colorScheme.surfaceContainerHigh
    val outline = MiuixTheme.colorScheme.outline.copy(alpha = 0.24f)
    val accent = MiuixTheme.colorScheme.primary
    val onSurface = MiuixTheme.colorScheme.onSurface
    val summaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary

    val exportFormat = remember(summary.format) { MangaExportFormat.fromWireValue(summary.format) }
    val formatBadge = exportFormat.extension.uppercase(Locale.US)
    val scopeLabel = when {
        summary.downloadScope == MangaDownloadSummary.SCOPE_CHAPTER && summary.chapterTitle.isNotBlank() ->
            summary.chapterTitle
        summary.chapterCount > 1 ->
            stringResource(R.string.manga_card_chapters_count, summary.chapterCount)
        else ->
            stringResource(R.string.manga_card_download_scope_album_single)
    }
    val pageLabel = stringResource(R.string.manga_card_pages_count, summary.pageCount)
    val sizeLabel = remember(summary.fileSizeBytes) { formatDownloadSize(summary.fileSizeBytes) }
    val metaLine = buildString {
        append(scopeLabel)
        append(" · ")
        append(pageLabel)
        if (summary.fileSizeBytes > 0L) {
            append(" · ")
            append(sizeLabel)
        }
    }
    val displayPath = summary.relativePath.ifBlank { summary.fileName }

    Column(
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth()
            .squircleSurface(color = surfaceBg, cornerRadius = 18.dp)
            .squircleBorder(0.75.dp, outline, 18.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.manga_card_download_done),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(
                    text = formatBadge,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            MangaCoverThumbnail(
                albumId = summary.albumId,
                modifier = Modifier
                    .width(56.dp)
                    .aspectRatio(3f / 4f)
                    .clip(RoundedCornerShape(9.dp)),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = summary.albumTitle,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = metaLine,
                    fontSize = 12.sp,
                    color = summaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (displayPath.isNotBlank()) {
                    Text(
                        text = displayPath,
                        fontSize = 11.sp,
                        color = summaryColor.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (summary.contentUri.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f))
                    .clickable {
                        val opened = runCatching {
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(Uri.parse(summary.contentUri), exportFormat.mimeType)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                if (context !is android.app.Activity) {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            }
                            context.startActivity(intent)
                        }.isSuccess
                        if (!opened) {
                            Toast.makeText(
                                appContext,
                                appContext.getString(R.string.manga_card_download_no_app, displayPath),
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = stringResource(R.string.manga_card_download_open_file),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = accent,
                )
            }
        }
    }
}

internal fun formatDownloadSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}
