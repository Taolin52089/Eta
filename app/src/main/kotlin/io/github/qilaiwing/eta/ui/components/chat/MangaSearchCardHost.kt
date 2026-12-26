package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaActivityPayload
import io.github.qilaiwing.eta.agent.manga.MangaBrowseCategory
import io.github.qilaiwing.eta.agent.manga.MangaPagingMeta
import io.github.qilaiwing.eta.agent.manga.MangaProgress
import io.github.qilaiwing.eta.agent.manga.MangaRuntime
import io.github.qilaiwing.eta.agent.manga.MangaSearchItem
import io.github.qilaiwing.eta.agent.manga.MangaSearchOrder
import io.github.qilaiwing.eta.agent.manga.MangaSearchScope
import io.github.qilaiwing.eta.agent.manga.MangaTimeRange
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.etaBorder
import io.github.qilaiwing.eta.ui.coui.etaSurface
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun MangaSearchCardHost(
    messageId: String,
    payload: MangaActivityPayload,
    progressMap: Map<String, MangaProgress>,
    maxCardWidth: Dp,
    assistantOverlay: Boolean,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val appContext = remember(context) { context.applicationContext }

    val storeKey = remember(messageId, payload) {
        DimensionCardStateStore.mangaPayloadKey(messageId, payload)
    }
    val mangaEpoch by DimensionCardStateStore.mangaEpoch.collectAsStateWithLifecycle()
    val cardStateFlow = remember(storeKey, mangaEpoch) {
        DimensionCardStateStore.observeMangaSearchState(storeKey, payload)
    }
    val cardState by cardStateFlow.collectAsStateWithLifecycle()

    val pagingMeta = cardState.pagingMeta
    val batchItems = cardState.batchItems
    val totalCount = cardState.totalCount
    val batchLoading = cardState.batchLoading
    val batchError = cardState.batchError
    val failedBatch = cardState.failedBatch

    var activeDetailSeed by remember(storeKey, mangaEpoch) {
        mutableStateOf<MangaDetailSheetSeed?>(null)
    }

    fun loadBatch(targetBatch: Int) {
        DimensionCardStateStore.loadMangaSearchBatch(
            storeKey = storeKey,
            deckKey = messageId,
            payload = payload,
            targetBatch = targetBatch,
            errorFallback = resources.getString(R.string.manga_card_error_title),
            loader = { meta, target ->
                MangaRuntime.get(appContext).batchPager.loadBatch(
                    meta = meta,
                    targetBatchIndex = target,
                )
            },
            preloadCover = { albumId ->
                MangaRuntime.get(appContext).loadCover(albumId)
            },
        )
    }

    val isBrowse = payload.action == MangaActivityPayload.ACTION_BROWSE
    val surfaceBg = EtaTheme.colors.surfaceContainer
    val outline = EtaTheme.colors.outline.copy(alpha = 0.24f)
    val accent = EtaTheme.colors.primary
    val onSurface = EtaTheme.colors.onSurface
    val summaryColor = EtaTheme.colors.onSurfaceVariantSummary

    val headerTitle = if (isBrowse) {
        formatBrowseHeaderTitle(payload)
    } else {
        val scopeLabel = resolveScopeLabel(payload.scope)
        if (scopeLabel != null) {
            stringResource(R.string.manga_card_search_scoped_header, scopeLabel, payload.query)
        } else {
            stringResource(R.string.manga_card_search_header, payload.query)
        }
    }

    val deckItems = rememberMangaDeckItems(batchItems, progressMap)
    val currentBatch = pagingMeta?.batchIndex ?: 1
    val hasMore = pagingMeta?.hasMore ?: false
    val displayPage = pagingMeta?.apiPage ?: payload.page

    Column(
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .etaSurface(color = surfaceBg, cornerRadius = 18.dp)
                .etaBorder(0.5.dp, outline, 18.dp)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                EtaIcon(
                    imageVector = if (isBrowse) Icons.Rounded.Leaderboard else Icons.Rounded.Search,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    EtaText(
                        text = headerTitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    EtaText(
                        text = stringResource(R.string.manga_card_search_count, totalCount, displayPage),
                        fontSize = 11.sp,
                        color = summaryColor,
                    )
                }
            }

            DimensionDeckCard(
                messageId = messageId,
                items = deckItems,
                batchIndex = currentBatch,
                hasMore = hasMore,
                totalCount = totalCount,
                batchSize = pagingMeta?.batchSize ?: MangaPagingMeta.DEFAULT_BATCH_SIZE,
                assistantOverlay = assistantOverlay,
                module = DimensionCardModule.MANGA,
                batchLoading = batchLoading,
                batchError = batchError,
                loadingItemId = null,
                emptyText = stringResource(R.string.manga_card_search_empty),
                onItemClick = { deckItem ->
                    val matched = batchItems.firstOrNull { it.albumId == deckItem.id }
                    activeDetailSeed = MangaDetailSheetSeed(
                        albumId = deckItem.id,
                        title = matched?.title?.ifBlank { deckItem.title } ?: deckItem.title,
                        author = matched?.author.orEmpty(),
                        detailStateKey = "${messageId}_detail_${deckItem.id}",
                    )
                },
                onPrevBatch = {
                    if (currentBatch > 1) loadBatch(currentBatch - 1)
                },
                onNextBatch = {
                    if (hasMore) loadBatch(currentBatch + 1)
                },
                onRetryBatch = { loadBatch(failedBatch) },
                onPreloadItems = { preloadItems ->
                    DimensionCardStateStore.preloadMangaCovers(
                        albumIds = preloadItems.map { it.id },
                        loader = { albumId -> MangaRuntime.get(appContext).loadCover(albumId) },
                    )
                },
                coverContent = { deckItem, coverModifier ->
                    MangaCoverThumbnail(
                        albumId = deckItem.id,
                        modifier = coverModifier,
                    )
                },
            )
        }

        MangaDetailDrawerHost(
            seed = activeDetailSeed,
            progressMap = progressMap,
            assistantOverlay = assistantOverlay,
            onDismiss = { activeDetailSeed = null },
        )
    }
}

@Composable
internal fun rememberMangaDeckItems(
    items: List<MangaSearchItem>,
    progressMap: Map<String, MangaProgress>,
): List<DimensionDeckItem> {
    val context = LocalContext.current
    val resources = LocalResources.current
    return remember(items, progressMap, context) {
        items.map { item ->
            val saved = progressMap[item.albumId]
            val sub = buildString {
                if (item.author.isNotBlank()) append(item.author)
                if (item.category.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(item.category)
                }
                if (isEmpty()) append("JM${item.albumId}")
            }
            val progressText = saved?.let {
                resources.getString(R.string.manga_card_continue_reading, it.chapterIndex, it.displayPageNumber)
            }
            DimensionDeckItem(
                id = item.albumId,
                title = item.title,
                subtitle = sub,
                topBadge = null,
                isSensitiveBadge = false,
                progressLabel = progressText,
            )
        }
    }
}

@Composable
internal fun formatBrowseHeaderTitle(payload: MangaActivityPayload): String {
    val categoryLabel = when (MangaBrowseCategory.fromWireValue(payload.category)) {
        MangaBrowseCategory.ALL -> stringResource(R.string.manga_cat_all)
        MangaBrowseCategory.DOUJIN -> stringResource(R.string.manga_cat_doujin)
        MangaBrowseCategory.SINGLE -> stringResource(R.string.manga_cat_single)
        MangaBrowseCategory.SHORT -> stringResource(R.string.manga_cat_short)
        MangaBrowseCategory.HANMAN -> stringResource(R.string.manga_cat_hanman)
        MangaBrowseCategory.MEIMAN -> stringResource(R.string.manga_cat_meiman)
        MangaBrowseCategory.COSPLAY -> stringResource(R.string.manga_cat_cosplay)
        MangaBrowseCategory.THREE_D -> stringResource(R.string.manga_cat_3d)
        MangaBrowseCategory.ANOTHER -> stringResource(R.string.manga_cat_another)
    }
    val orderEnum = MangaSearchOrder.fromWireValue(payload.order, defaultOrder = MangaSearchOrder.POPULAR)
    val orderLabel = when (orderEnum) {
        MangaSearchOrder.LATEST -> stringResource(R.string.manga_order_latest)
        MangaSearchOrder.POPULAR -> stringResource(R.string.manga_order_popular)
        MangaSearchOrder.PICTURES -> stringResource(R.string.manga_order_pictures)
        MangaSearchOrder.LIKES -> stringResource(R.string.manga_order_likes)
        MangaSearchOrder.SCORE -> stringResource(R.string.manga_order_score)
    }
    val timeEnum = MangaTimeRange.fromWireValue(payload.timeRange)
    val timeLabel = when (timeEnum) {
        MangaTimeRange.TODAY -> stringResource(R.string.manga_time_today)
        MangaTimeRange.WEEK -> stringResource(R.string.manga_time_week)
        MangaTimeRange.MONTH -> stringResource(R.string.manga_time_month)
        MangaTimeRange.ALL -> stringResource(R.string.manga_time_all)
    }
    return buildString {
        append(categoryLabel)
        append(" · ")
        append(orderLabel)
        if (orderEnum == MangaSearchOrder.POPULAR) {
            append(" · ")
            append(timeLabel)
        }
    }
}

@Composable
internal fun resolveScopeLabel(rawScope: String): String? =
    when (MangaSearchScope.fromWireValue(rawScope)) {
        MangaSearchScope.ALL -> null
        MangaSearchScope.WORK -> stringResource(R.string.manga_scope_work)
        MangaSearchScope.AUTHOR -> stringResource(R.string.manga_scope_author)
        MangaSearchScope.TAG -> stringResource(R.string.manga_scope_tag)
        MangaSearchScope.CHARACTER -> stringResource(R.string.manga_scope_character)
    }
