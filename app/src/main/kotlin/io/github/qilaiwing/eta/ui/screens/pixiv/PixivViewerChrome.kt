package io.github.qilaiwing.eta.ui.screens.pixiv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.pixiv.PixivDownloadProgress
import io.github.qilaiwing.eta.agent.pixiv.PixivIllust
import io.github.qilaiwing.eta.ui.coui.EtaIconButton
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun PixivViewerLoadState(
    loading: Boolean,
    loadError: String?,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        if (loading) {
            EtaLoadingIndicator()
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                EtaText(
                    text = loadError ?: stringResource(R.string.pixiv_viewer_load_failed),
                    style = EtaTheme.textStyles.body2,
                    color = Color.White,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ViewerPillButton(
                        label = stringResource(R.string.pixiv_viewer_retry),
                        onClick = onRetry,
                    )
                    ViewerPillButton(
                        label = stringResource(R.string.pixiv_viewer_close),
                        onClick = onClose,
                    )
                }
            }
        }
    }
}

@Composable
internal fun PixivViewerTopBar(
    visible: Boolean,
    illust: PixivIllust,
    pageCount: Int,
    currentPage: Int,
    isBookmarked: Boolean,
    bookmarkBusy: Boolean,
    onClose: () -> Unit,
    onToggleBookmark: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 顶部沉浸栏
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(ViewerOverlayBg, Color.Transparent),
                    ),
                )
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            EtaIconButton(onClick = onClose) {
                EtaIcon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.pixiv_viewer_close),
                    tint = Color.White,
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                EtaText(
                    text = illust.title.ifBlank { "Pixiv #${illust.id}" },
                    style = EtaTheme.textStyles.subtitle,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = buildString {
                    if (illust.userName.isNotBlank()) append(illust.userName)
                    if (pageCount > 1) {
                        if (isNotEmpty()) append(" · ")
                        append("${currentPage + 1}/$pageCount")
                    }
                }
                if (sub.isNotEmpty()) {
                    EtaText(
                        text = sub,
                        style = EtaTheme.textStyles.footnote1,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            EtaIconButton(
                onClick = onToggleBookmark,
                enabled = !bookmarkBusy,
            ) {
                EtaIcon(
                    imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    contentDescription = stringResource(
                        if (isBookmarked) R.string.pixiv_viewer_bookmark_remove else R.string.pixiv_viewer_bookmark_add,
                    ),
                    tint = if (isBookmarked) Color(0xFFFF6B8B) else Color.White,
                )
            }
        }
    }
}

@Composable
internal fun PixivViewerBottomBar(
    visible: Boolean,
    pageCount: Int,
    downloadProgress: PixivDownloadProgress?,
    onCancelDownload: () -> Unit,
    onDownloadPage: () -> Unit,
    onDownloadAll: () -> Unit,
    onDownloadSingle: () -> Unit,
    onOpenInfo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 底部沉浸下载与快捷操作栏
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, ViewerOverlayBg),
                    ),
                )
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            val prog = downloadProgress
            if (prog != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xD91E212B))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        EtaLoadingIndicator(size = 18.dp)
                        EtaText(
                            text = stringResource(
                                R.string.pixiv_viewer_downloading,
                                prog.completedPages,
                                prog.totalPages,
                            ),
                            style = EtaTheme.textStyles.footnote1,
                            color = Color.White,
                        )
                    }
                    EtaText(
                        text = stringResource(R.string.pixiv_viewer_download_cancel),
                        style = EtaTheme.textStyles.footnote1,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFFF8A80),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onCancelDownload)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (pageCount > 1) {
                        ViewerPillButton(
                            label = stringResource(R.string.pixiv_viewer_download_page),
                            icon = Icons.Rounded.Download,
                            compact = true,
                            onClick = onDownloadPage,
                            modifier = Modifier.weight(1f),
                        )
                        ViewerPillButton(
                            label = stringResource(R.string.pixiv_viewer_download_all),
                            icon = Icons.Rounded.Download,
                            compact = true,
                            onClick = onDownloadAll,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        ViewerPillButton(
                            label = stringResource(R.string.pixiv_viewer_download_single),
                            icon = Icons.Rounded.Download,
                            compact = true,
                            onClick = onDownloadSingle,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    ViewerPillButton(
                        label = stringResource(R.string.pixiv_viewer_info),
                        icon = Icons.Rounded.Info,
                        compact = true,
                        onClick = onOpenInfo,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
