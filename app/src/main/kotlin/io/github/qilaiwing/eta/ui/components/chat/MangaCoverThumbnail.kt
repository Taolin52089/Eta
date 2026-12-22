package io.github.qilaiwing.eta.ui.components.chat

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaRuntime
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal sealed interface MangaCoverUiState {
    data object Loading : MangaCoverUiState
    data class Loaded(val bitmap: Bitmap) : MangaCoverUiState
    data object Failed : MangaCoverUiState
}

@Composable
internal fun MangaCoverThumbnail(
    albumId: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    var retryNonce by remember(albumId) { mutableIntStateOf(0) }
    var state by remember(albumId) {
        val cached = MangaRuntime.get(appContext).coverLoader.getCached(albumId)
        mutableStateOf<MangaCoverUiState>(
            if (cached != null && !cached.isRecycled) {
                MangaCoverUiState.Loaded(cached)
            } else {
                MangaCoverUiState.Loading
            },
        )
    }

    LaunchedEffect(albumId, retryNonce) {
        if (state is MangaCoverUiState.Loaded) return@LaunchedEffect
        state = MangaCoverUiState.Loading
        val loaded = MangaRuntime.get(appContext).loadCover(albumId)
        state = if (loaded != null && !loaded.isRecycled) {
            MangaCoverUiState.Loaded(loaded)
        } else {
            MangaCoverUiState.Failed
        }
    }

    MangaCoverThumbnailContent(
        state = state,
        onRetry = {
            if (state is MangaCoverUiState.Failed) {
                state = MangaCoverUiState.Loading
                retryNonce += 1
            }
        },
        modifier = modifier,
    )
}

@Composable
internal fun MangaCoverThumbnailContent(
    state: MangaCoverUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val placeholderBg = MiuixTheme.colorScheme.surfaceContainerHighest
    val iconTint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f)

    Box(
        modifier = modifier.background(placeholderBg),
        contentAlignment = Alignment.Center,
    ) {
        when (state) {
            is MangaCoverUiState.Loaded -> {
                val loaded = state.bitmap
                if (!loaded.isRecycled) {
                    Image(
                        bitmap = loaded.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            MangaCoverUiState.Loading -> {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
            MangaCoverUiState.Failed -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onRetry),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.manga_card_retry),
                        tint = MiuixTheme.colorScheme.primary.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}
