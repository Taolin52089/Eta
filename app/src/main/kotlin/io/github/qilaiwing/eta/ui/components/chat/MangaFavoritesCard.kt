package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaActivityPayload
import io.github.qilaiwing.eta.agent.manga.MangaBatchPager
import io.github.qilaiwing.eta.agent.manga.MangaFavoriteOrder
import io.github.qilaiwing.eta.agent.manga.MangaFolderBrief
import io.github.qilaiwing.eta.agent.manga.MangaPagingMeta
import io.github.qilaiwing.eta.agent.manga.MangaProgress
import io.github.qilaiwing.eta.agent.manga.MangaRuntime
import io.github.qilaiwing.eta.ui.components.StatusError
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MangaFavoritesCardHost(
    messageId: String,
    payload: MangaActivityPayload,
    progressMap: Map<String, MangaProgress>,
    maxCardWidth: androidx.compose.ui.unit.Dp,
    assistantOverlay: Boolean,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }

    val storeKey = remember(messageId, payload) {
        DimensionCardStateStore.mangaPayloadKey(messageId, payload)
    }
    val mangaEpoch by DimensionCardStateStore.mangaEpoch.collectAsStateWithLifecycle()
    val cardStateFlow = remember(storeKey, mangaEpoch) {
        DimensionCardStateStore.observeMangaFavoritesState(storeKey, payload)
    }
    val cardState by cardStateFlow.collectAsStateWithLifecycle()

    val currentFolderId = cardState.currentFolderId
    val pagingMeta = cardState.pagingMeta
    val currentPage = cardState.currentPage
    val totalCount = cardState.totalCount
    val folders = cardState.folders
    val items = cardState.items
    val loadingList = cardState.loadingList
    val listError = cardState.listError
    val listAuthRequired = cardState.listAuthRequired
    val failedBatch = cardState.failedBatch
    val failedFolderId = cardState.failedFolderId

    var activeDetailSeed by remember(storeKey, mangaEpoch) {
        mutableStateOf<MangaDetailSheetSeed?>(null)
    }

    val favoriteOrder = remember(payload.order) {
        MangaFavoriteOrder.fromWireValue(payload.order)
    }

    fun loadFavoritesFolder(targetFolderId: String) {
        DimensionCardStateStore.loadMangaFavoritesFolder(
            storeKey = storeKey,
            messageId = messageId,
            payload = payload,
            targetFolderId = targetFolderId,
            errorFallback = appContext.getString(R.string.manga_card_favorites_load_failed),
            loader = { folderId ->
                val repo = MangaRuntime.get(appContext)
                val res = repo.fetchFavorites(
                    page = 1,
                    folderId = folderId,
                    order = favoriteOrder,
                )
                val safePage = res.page.coerceAtLeast(1)
                val hasNextApiPage = MangaBatchPager.computeHasNextApiPage(
                    apiPage = safePage,
                    pageItemCount = res.items.size,
                    total = res.total,
                    batchSize = MangaPagingMeta.DEFAULT_BATCH_SIZE,
                    pageSizeHint = res.items.size,
                )
                val effectiveTotal = if (res.total > 0) {
                    res.total
                } else if (!hasNextApiPage) {
                    res.items.size
                } else {
                    0
                }
                val nextMeta = MangaPagingMeta(
                    action = MangaActivityPayload.ACTION_FAVORITES,
                    order = res.order,
                    folderId = res.folderId,
                    baseApiPage = safePage,
                    apiPage = safePage,
                    pageOffset = 0,
                    batchIndex = 1,
                    batchSize = MangaPagingMeta.DEFAULT_BATCH_SIZE,
                    hasMore = res.items.size > MangaPagingMeta.DEFAULT_BATCH_SIZE || hasNextApiPage,
                    total = effectiveTotal,
                ).normalized()
                repo.batchPager.seedPage(
                    meta = nextMeta,
                    apiPage = safePage,
                    items = res.items,
                    total = res.total,
                )
                MangaFavoritesFolderLoadResult(
                    folderId = res.folderId,
                    page = safePage,
                    total = effectiveTotal,
                    items = res.items,
                    folders = res.folders,
                    paging = nextMeta,
                )
            },
            preloadCover = { albumId ->
                MangaRuntime.get(appContext).loadCover(albumId)
            },
        )
    }

    fun loadFavoritesBatch(targetBatch: Int) {
        DimensionCardStateStore.loadMangaFavoritesBatch(
            storeKey = storeKey,
            messageId = messageId,
            payload = payload,
            targetBatch = targetBatch,
            errorFallback = appContext.getString(R.string.manga_card_favorites_load_failed),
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

    val surfaceBg = MiuixTheme.colorScheme.surfaceContainer
    val outline = MiuixTheme.colorScheme.outline.copy(alpha = 0.24f)
    val accent = MiuixTheme.colorScheme.primary
    val onSurface = MiuixTheme.colorScheme.onSurface
    val summaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary

    val activeFolderTitle = if (currentFolderId == "0") {
        stringResource(R.string.manga_card_favorites_title)
    } else {
        folders.firstOrNull { it.folderId == currentFolderId }?.name
            ?: payload.selectedFolderName.takeIf { it.isNotBlank() }
            ?: stringResource(R.string.manga_card_favorites_title)
    }

    Column(
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .squircleSurface(color = surfaceBg, cornerRadius = 18.dp)
                .squircleBorder(0.5.dp, outline, 18.dp)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeFolderTitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(R.string.manga_card_favorites_count, totalCount, currentPage),
                        fontSize = 11.sp,
                        color = summaryColor,
                    )
                }
                if (loadingList) {
                    CircularProgressIndicator(size = 16.dp)
                }
            }

            // 文件夹横向 Chips（全部 + 各自定义收藏夹，点击直接在卡片内本地切换）
            if (folders.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    item(key = "folder_all") {
                        val selected = currentFolderId == "0"
                        MangaFolderChip(
                            label = stringResource(R.string.manga_card_favorites_all),
                            selected = selected,
                            enabled = !loadingList,
                            onClick = {
                                if (!selected) loadFavoritesFolder(targetFolderId = "0")
                            },
                        )
                    }
                    items(items = folders, key = { it.folderId }) { folder: MangaFolderBrief ->
                        val selected = currentFolderId == folder.folderId
                        val chipText = if (folder.count != null) "${folder.name} (${folder.count})" else folder.name
                        MangaFolderChip(
                            label = chipText,
                            selected = selected,
                            enabled = !loadingList,
                            onClick = {
                                if (!selected) loadFavoritesFolder(targetFolderId = folder.folderId)
                            },
                        )
                    }
                }
            }

            val activeErr = if (items.isEmpty() || listAuthRequired) {
                listError
            } else {
                null
            }
            if (activeErr != null) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(StatusError.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = StatusError,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = activeErr,
                            fontSize = 12.sp,
                            color = StatusError,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (listAuthRequired) {
                        Text(
                            text = stringResource(R.string.manga_card_go_login),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = accent,
                            modifier = Modifier.clickable(onClick = onOpenSettings),
                        )
                    }
                }
            }

            val deckItems = rememberMangaDeckItems(items, progressMap)
            val currentBatch = pagingMeta?.batchIndex ?: 1
            val hasMore = pagingMeta?.hasMore ?: false

            if (loadingList && items.isEmpty()) {
                Text(
                    text = stringResource(R.string.manga_card_favorites_loading),
                    fontSize = 13.sp,
                    color = summaryColor,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                DimensionDeckCard(
                    messageId = DimensionCardStateStore.favoritesDeckKey(messageId, currentFolderId),
                    items = deckItems,
                    batchIndex = currentBatch,
                    hasMore = hasMore,
                    totalCount = totalCount,
                    batchSize = pagingMeta?.batchSize ?: MangaPagingMeta.DEFAULT_BATCH_SIZE,
                    assistantOverlay = assistantOverlay,
                    module = DimensionCardModule.MANGA,
                    batchLoading = loadingList,
                    batchError = if (!listAuthRequired && items.isNotEmpty()) listError else null,
                    loadingItemId = null,
                    emptyText = stringResource(R.string.manga_card_favorites_empty),
                    onItemClick = { deckItem ->
                        val matched = items.firstOrNull { it.albumId == deckItem.id }
                        activeDetailSeed = MangaDetailSheetSeed(
                            albumId = deckItem.id,
                            title = matched?.title?.ifBlank { deckItem.title } ?: deckItem.title,
                            author = matched?.author.orEmpty(),
                            detailStateKey = "${messageId}_fav_${currentFolderId}_detail_${deckItem.id}",
                        )
                    },
                    onPrevBatch = {
                        if (currentBatch > 1) loadFavoritesBatch(currentBatch - 1)
                    },
                    onNextBatch = {
                        if (hasMore) loadFavoritesBatch(currentBatch + 1)
                    },
                    onRetryBatch = {
                        val retryFolder = failedFolderId
                        if (retryFolder != null) {
                            loadFavoritesFolder(retryFolder)
                        } else {
                            loadFavoritesBatch(failedBatch)
                        }
                    },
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
internal fun MangaFolderChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val accent = MiuixTheme.colorScheme.primary
    val bg = if (selected) accent.copy(alpha = 0.16f) else MiuixTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
    val textColor = if (selected) accent else MiuixTheme.colorScheme.onSurfaceVariantSummary
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
