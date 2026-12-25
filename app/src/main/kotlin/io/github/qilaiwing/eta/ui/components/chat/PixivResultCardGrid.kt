package io.github.qilaiwing.eta.ui.components.chat

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.pixiv.PixivActivityPayload
import io.github.qilaiwing.eta.agent.pixiv.PixivCardArtist
import io.github.qilaiwing.eta.agent.pixiv.PixivPagingMeta
import io.github.qilaiwing.eta.agent.pixiv.PixivRuntime
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PixivGridCardBody(
    messageId: String,
    payload: PixivActivityPayload,
    assistantOverlay: Boolean,
    appContext: Context,
    onOpenIllust: (String) -> Unit,
) {
    val storeKey = remember(messageId, payload) {
        DimensionCardStateStore.pixivPayloadKey(messageId, payload)
    }
    val pixivEpoch by DimensionCardStateStore.pixivEpoch.collectAsStateWithLifecycle()
    val cardStateFlow = remember(storeKey, pixivEpoch) {
        DimensionCardStateStore.observePixivGridState(storeKey, payload)
    }
    val cardState by cardStateFlow.collectAsStateWithLifecycle()

    val pagingMeta = cardState.pagingMeta
    val batchItems = cardState.batchItems
    val hiddenR18Count = cardState.hiddenR18Count
    val batchLoading = cardState.batchLoading
    val batchError = cardState.batchError
    val failedBatch = cardState.failedBatch

    fun loadBatch(targetBatch: Int) {
        DimensionCardStateStore.loadPixivGridBatch(
            storeKey = storeKey,
            deckKey = messageId,
            payload = payload,
            targetBatch = targetBatch,
            errorFallback = appContext.getString(R.string.pixiv_card_load_failed),
            loader = { meta, target ->
                PixivRuntime.get(appContext).batchPager.loadBatch(
                    meta = meta,
                    targetBatchIndex = target,
                )
            },
            preloadThumb = { thumbUrl ->
                PixivRuntime.get(appContext).loadThumb(thumbUrl)
            },
        )
    }

    val itemById = remember(batchItems) { batchItems.associateBy { it.id } }
    val deckItems = remember(batchItems) {
        batchItems.map { item ->
            val topBadge = when {
                item.isR18 && item.pageCount > 1 -> "R-18 · ${item.pageCount}P"
                item.isR18 -> "R-18"
                item.pageCount > 1 -> "${item.pageCount}P"
                else -> null
            }
            val sub = buildString {
                if (item.userName.isNotBlank()) append(item.userName)
                if (item.totalBookmarks > 0) {
                    if (isNotEmpty()) append(" · ")
                    append("♥ ${formatCompactCount(item.totalBookmarks)}")
                }
            }
            DimensionDeckItem(
                id = item.id,
                title = item.title.ifBlank { "#${item.id}" },
                subtitle = sub.ifBlank { "UID ${item.userId}" },
                topBadge = topBadge,
                isSensitiveBadge = item.isR18,
            )
        }
    }
    val currentBatch = pagingMeta?.batchIndex ?: 1
    val hasMore = pagingMeta?.hasMore ?: false
    val totalCount = pagingMeta?.estimatedTotal?.takeIf { it > 0 } ?: payload.total

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        PixivCardHeader(
            icon = headerIconForAction(payload.action),
            title = headerTitleForAction(payload.action),
            subtitle = buildHeaderSubtitle(payload, displayPage = pagingMeta?.apiPage ?: payload.page),
            badge = when {
                payload.isPopularPreview -> stringResource(R.string.pixiv_card_popular_preview)
                hiddenR18Count > 0 -> stringResource(R.string.pixiv_card_hidden_r18, hiddenR18Count)
                else -> null
            },
        )

        payload.artist?.let { artist ->
            PixivArtistBanner(artist = artist)
        }

        DimensionDeckCard(
            messageId = messageId,
            items = deckItems,
            batchIndex = currentBatch,
            hasMore = hasMore,
            totalCount = totalCount,
            batchSize = pagingMeta?.batchSize ?: PixivPagingMeta.DEFAULT_BATCH_SIZE,
            assistantOverlay = assistantOverlay,
            module = DimensionCardModule.PIXIV,
            batchLoading = batchLoading,
            batchError = batchError,
            emptyText = stringResource(R.string.pixiv_card_empty),
            onItemClick = { deckItem -> onOpenIllust(deckItem.id) },
            onPrevBatch = {
                if (currentBatch > 1) loadBatch(currentBatch - 1)
            },
            onNextBatch = {
                if (hasMore) loadBatch(currentBatch + 1)
            },
            onRetryBatch = { loadBatch(failedBatch) },
            onPreloadItems = { preloadItems ->
                val urls = preloadItems.mapNotNull { itemById[it.id]?.thumbUrl?.takeIf(String::isNotBlank) }
                DimensionCardStateStore.preloadPixivThumbs(
                    thumbUrls = urls,
                    loader = { url -> PixivRuntime.get(appContext).loadThumb(url) },
                )
            },
            coverContent = { deckItem, coverModifier ->
                val raw = itemById[deckItem.id]
                PixivDeckThumb(
                    thumbUrl = raw?.thumbUrl.orEmpty(),
                    title = deckItem.title,
                    appContext = appContext,
                    modifier = coverModifier,
                )
            },
        )
    }
}

@Composable
private fun PixivDeckThumb(
    thumbUrl: String,
    title: String,
    appContext: Context,
    modifier: Modifier = Modifier,
) {
    val repo = remember(appContext) { PixivRuntime.get(appContext) }
    val cached = remember(thumbUrl) { repo.imageLoader.getCachedThumb(thumbUrl) }
    var bmp by remember(thumbUrl) { mutableStateOf(cached) }
    var loading by remember(thumbUrl) { mutableStateOf(cached == null && thumbUrl.isNotBlank()) }
    var failed by remember(thumbUrl) { mutableStateOf(cached == null && thumbUrl.isBlank()) }
    var retryNonce by remember(thumbUrl) { mutableIntStateOf(0) }

    LaunchedEffect(thumbUrl, retryNonce) {
        val existing = bmp
        if (existing != null && !existing.isRecycled) {
            loading = false
            failed = false
            return@LaunchedEffect
        }
        if (thumbUrl.isBlank()) {
            loading = false
            failed = true
            return@LaunchedEffect
        }
        loading = true
        failed = false
        val loaded = repo.loadThumb(thumbUrl)
        bmp = loaded
        loading = false
        failed = loaded == null
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.background(MiuixTheme.colorScheme.surfaceContainerHighest),
    ) {
        val loaded = bmp
        when {
            loaded != null && !loaded.isRecycled -> {
                Image(
                    bitmap = loaded.asImageBitmap(),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            failed -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(enabled = thumbUrl.isNotBlank()) { retryNonce += 1 }
                        .padding(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.65f),
                        modifier = Modifier.size(22.dp),
                    )
                    if (thumbUrl.isNotBlank()) {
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
            else -> {
                Icon(
                    imageVector = Icons.Rounded.Palette,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.35f),
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

@Composable
private fun PixivArtistBanner(artist: PixivCardArtist) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = artist.name.ifBlank { "UID ${artist.userId}" },
            style = MiuixTheme.textStyles.subtitle,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val illustText = if (artist.totalIllusts > 0) {
            stringResource(R.string.pixiv_card_artist_illust_count, artist.totalIllusts)
        } else {
            null
        }
        val mangaText = if (artist.totalManga > 0) {
            stringResource(R.string.pixiv_card_artist_manga_count, artist.totalManga)
        } else {
            null
        }
        val info = buildString {
            append("UID ${artist.userId}")
            if (illustText != null) append(" · $illustText")
            if (mangaText != null) append(" · $mangaText")
        }
        Text(
            text = info,
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
