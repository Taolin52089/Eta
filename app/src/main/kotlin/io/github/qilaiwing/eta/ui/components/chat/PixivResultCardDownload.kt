package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Download
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.pixiv.PixivCardBookmark
import io.github.qilaiwing.eta.agent.pixiv.PixivCardDownload
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PixivDownloadCardBody(
    download: PixivCardDownload,
    onOpenFile: (contentUri: String, mimeType: String) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        PixivCardHeader(
            icon = Icons.Rounded.Download,
            iconTint = StatusSuccess,
            title = stringResource(R.string.pixiv_card_title_download),
            subtitle = "#${download.illustId}",
        )
        Text(
            text = download.title.ifBlank { "Pixiv #${download.illustId}" },
            style = MiuixTheme.textStyles.subtitle,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(
                R.string.pixiv_card_saved_summary,
                download.pageCount,
                formatFileSize(download.totalBytes),
                download.relativeDir,
            ),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        if (download.firstFileName.isNotBlank()) {
            Text(
                text = download.firstFileName,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (download.firstContentUri.isNotBlank()) {
            CardActionButton(
                text = stringResource(R.string.pixiv_card_open_file),
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                primary = true,
                onClick = { onOpenFile(download.firstContentUri, download.firstMimeType) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun PixivBookmarkDoneBody(bookmark: PixivCardBookmark) {
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        PixivCardHeader(
            icon = Icons.Rounded.BookmarkAdded,
            iconTint = StatusSuccess,
            title = stringResource(R.string.pixiv_card_title_bookmark),
            subtitle = "#${bookmark.illustId}",
        )
        Text(
            text = bookmark.message.ifBlank { stringResource(R.string.pixiv_card_bookmark_done_default) },
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}
