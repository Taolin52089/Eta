package io.github.qilaiwing.eta.ui.screens.pixiv

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.pixiv.PixivRepository
import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun ZoomablePixivPage(
    imageUrl: String,
    fallbackUrl: String,
    repository: PixivRepository,
    onZoomedChange: (Boolean) -> Unit,
    onSingleTap: () -> Unit,
) {
    var bitmap by remember(imageUrl) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(imageUrl) { mutableStateOf(true) }
    var failed by remember(imageUrl) { mutableStateOf(false) }
    var retryKey by remember(imageUrl) { mutableIntStateOf(0) }

    var scale by remember(imageUrl) { mutableFloatStateOf(1f) }
    var panOffset by remember(imageUrl) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(imageUrl, retryKey) {
        loading = true
        failed = false
        val primary = repository.loadDisplay(imageUrl)
        val resolved = primary ?: if (fallbackUrl.isNotBlank() && fallbackUrl != imageUrl) {
            repository.loadDisplay(fallbackUrl)
        } else {
            null
        }
        bitmap = resolved
        failed = resolved == null
        loading = false
    }

    LaunchedEffect(scale) {
        onZoomedChange(scale > 1.02f)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(imageUrl) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = { tapOffset ->
                        if (scale > 1.05f) {
                            scale = 1f
                            panOffset = Offset.Zero
                        } else {
                            val targetScale = 2.5f
                            val centerX = containerSize.width / 2f
                            val centerY = containerSize.height / 2f
                            val rawOffset = Offset(
                                x = (centerX - tapOffset.x) * (targetScale - 1f),
                                y = (centerY - tapOffset.y) * (targetScale - 1f),
                            )
                            scale = targetScale
                            panOffset = clampViewerPan(rawOffset, targetScale, containerSize)
                        }
                    },
                )
            }
            .pointerInput(imageUrl) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var panAccumulated = Offset.Zero
                    var gestureLocked = false
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        if (pointerCount >= 2) {
                            gestureLocked = true
                            val zoomChange = event.calculateZoom()
                            val panChange = event.calculatePan()
                            val nextScale = (scale * zoomChange).coerceIn(1f, 3.5f)
                            scale = nextScale
                            panOffset = if (nextScale <= 1.02f) {
                                Offset.Zero
                            } else {
                                clampViewerPan(panOffset + panChange, nextScale, containerSize)
                            }
                            event.changes.forEach { it.consume() }
                        } else if (pointerCount == 1 && scale > 1.02f) {
                            val panChange = event.calculatePan()
                            if (!gestureLocked) {
                                panAccumulated += panChange
                                if (panAccumulated.getDistance() > touchSlop) {
                                    gestureLocked = true
                                    panOffset = clampViewerPan(panOffset + panAccumulated, scale, containerSize)
                                    event.changes.forEach { it.consume() }
                                }
                            } else {
                                panOffset = clampViewerPan(panOffset + panChange, scale, containerSize)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        when {
            bitmap != null -> {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        },
                )
            }
            loading -> {
                EtaLoadingIndicator()
            }
            failed -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    EtaText(
                        text = stringResource(R.string.pixiv_viewer_load_failed),
                        style = EtaTheme.textStyles.footnote1,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                    ViewerPillButton(
                        label = stringResource(R.string.pixiv_viewer_retry),
                        icon = Icons.Rounded.Refresh,
                        onClick = { retryKey += 1 },
                    )
                }
            }
        }
    }
}

private fun clampViewerPan(
    offset: Offset,
    scale: Float,
    containerSize: IntSize,
): Offset {
    if (scale <= 1f || containerSize.width <= 0 || containerSize.height <= 0) {
        return Offset.Zero
    }
    val maxX = (containerSize.width * (scale - 1f)) / 2f
    val maxY = (containerSize.height * (scale - 1f)) / 2f
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY),
    )
}
