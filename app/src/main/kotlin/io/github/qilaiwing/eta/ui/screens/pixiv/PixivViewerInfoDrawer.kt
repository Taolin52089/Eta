package io.github.qilaiwing.eta.ui.screens.pixiv

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import io.github.qilaiwing.eta.agent.pixiv.PixivIllust
import io.github.qilaiwing.eta.agent.pixiv.PixivRepository
import io.github.qilaiwing.eta.agent.pixiv.PixivUserDetail
import io.github.qilaiwing.eta.ui.coui.EtaIconButton
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PixivInfoDrawer(
    illust: PixivIllust,
    isBookmarked: Boolean,
    bookmarkBusy: Boolean,
    artistDetail: PixivUserDetail?,
    followBusy: Boolean,
    artistWorks: List<PixivIllust>,
    relatedWorks: List<PixivIllust>,
    extrasLoading: Boolean,
    extrasError: Boolean,
    extrasErrorMessage: String?,
    repository: PixivRepository,
    onClose: () -> Unit,
    onRetryExtras: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleFollow: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onSelectIllust: (String) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.68f)
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(ViewerDrawerBg)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                EtaText(
                    text = illust.title.ifBlank { "Pixiv #${illust.id}" },
                    style = EtaTheme.textStyles.title4,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
                val metaLine = buildString {
                    append("#${illust.id}")
                    append(" · ♥ ${illust.totalBookmarks}")
                    if (illust.totalView > 0) append(" · 👁 ${illust.totalView}")
                    if (illust.createDate.isNotBlank()) append(" · ${illust.createDate.take(10)}")
                }
                EtaText(
                    text = metaLine,
                    style = EtaTheme.textStyles.footnote1,
                    color = Color.White.copy(alpha = 0.7f),
                )
            }
            EtaIconButton(onClick = onClose) {
                EtaIcon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.pixiv_viewer_close),
                    tint = Color.White,
                )
            }
        }

        // 画师与快捷操作行
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                EtaText(
                    text = illust.userName.ifBlank { "User #${illust.userId}" },
                    style = EtaTheme.textStyles.subtitle,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (illust.userId.isNotBlank()) {
                    EtaText(
                        text = "UID ${illust.userId}",
                        style = EtaTheme.textStyles.footnote1,
                        color = Color.White.copy(alpha = 0.65f),
                    )
                }
            }
            if (illust.userId.isNotBlank()) {
                val followed = artistDetail?.isFollowed == true
                ViewerPillButton(
                    label = stringResource(
                        if (followed) R.string.pixiv_viewer_following else R.string.pixiv_viewer_follow,
                    ),
                    icon = if (followed) Icons.Rounded.PersonRemove else Icons.Rounded.PersonAdd,
                    enabled = !followBusy && artistDetail != null,
                    highlighted = followed,
                    onClick = onToggleFollow,
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            ViewerPillButton(
                label = stringResource(
                    if (isBookmarked) R.string.pixiv_viewer_bookmark_remove else R.string.pixiv_viewer_bookmark_add,
                ),
                icon = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                enabled = !bookmarkBusy,
                highlighted = isBookmarked,
                onClick = onToggleBookmark,
                modifier = Modifier.weight(1f),
            )
            ViewerPillButton(
                label = stringResource(R.string.pixiv_viewer_open_browser),
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                onClick = onOpenInBrowser,
                modifier = Modifier.weight(1f),
            )
        }

        // 标签
        if (illust.tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                illust.tags.take(12).forEach { tag ->
                    EtaText(
                        text = "#$tag",
                        style = EtaTheme.textStyles.footnote2,
                        color = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(ViewerChipBg)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }

        // 简介
        if (illust.caption.isNotBlank()) {
            EtaText(
                text = illust.caption,
                style = EtaTheme.textStyles.footnote1,
                color = Color.White.copy(alpha = 0.82f),
            )
        }

        if (extrasLoading) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                EtaLoadingIndicator(size = 16.dp)
                EtaText(
                    text = stringResource(R.string.pixiv_card_running_default),
                    style = EtaTheme.textStyles.footnote1,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }
        } else if (extrasError) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ViewerChipBg)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                EtaIcon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = Color(0xFFFF8A80),
                    modifier = Modifier.size(16.dp),
                )
                EtaText(
                    text = extrasErrorMessage ?: stringResource(R.string.pixiv_card_load_failed),
                    style = EtaTheme.textStyles.footnote1,
                    color = Color.White.copy(alpha = 0.86f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                EtaText(
                    text = stringResource(R.string.pixiv_card_confirm_retry),
                    style = EtaTheme.textStyles.footnote1,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF8EC5FF),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onRetryExtras)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        // 同画师作品横向条
        if (artistWorks.isNotEmpty()) {
            ViewerThumbStrip(
                title = stringResource(R.string.pixiv_viewer_artist_works),
                items = artistWorks,
                repository = repository,
                onSelect = onSelectIllust,
            )
        }

        // 相似推荐横向条
        if (relatedWorks.isNotEmpty()) {
            ViewerThumbStrip(
                title = stringResource(R.string.pixiv_viewer_related_works),
                items = relatedWorks,
                repository = repository,
                onSelect = onSelectIllust,
            )
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun ViewerThumbStrip(
    title: String,
    items: List<PixivIllust>,
    repository: PixivRepository,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EtaText(
            text = title,
            style = EtaTheme.textStyles.footnote1,
            fontWeight = FontWeight.SemiBold,
            color = Color.White.copy(alpha = 0.9f),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 8.dp),
        ) {
            items(items, key = { it.id }) { item ->
                val thumbUrl = item.thumbUrl()
                var bmp by remember(thumbUrl) {
                    mutableStateOf(
                        repository.imageLoader.getCachedThumb(
                            thumbUrl,
                            maxDimPx = VIEWER_STRIP_THUMB_MAX_PX,
                        ),
                    )
                }
                LaunchedEffect(thumbUrl) {
                    if (bmp == null && thumbUrl.isNotBlank()) {
                        bmp = repository.loadThumb(thumbUrl, maxDimPx = VIEWER_STRIP_THUMB_MAX_PX)
                    }
                }
                Box(
                    modifier = Modifier
                        .width(88.dp)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF252833))
                        .clickable { onSelect(item.id) },
                ) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp!!.asImageBitmap(),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (item.effectivePageCount > 1) {
                        EtaText(
                            text = "${item.effectivePageCount}P",
                            style = EtaTheme.textStyles.footnote2,
                            color = Color.White,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xB3000000))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }
        }
    }
}
