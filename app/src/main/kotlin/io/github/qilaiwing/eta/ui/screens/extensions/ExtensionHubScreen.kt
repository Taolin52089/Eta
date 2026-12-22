package io.github.qilaiwing.eta.ui.screens.extensions

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaConfigStore
import io.github.qilaiwing.eta.agent.pixiv.PixivConfigStore
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.screens.manga.MangaSettingsActivity
import io.github.qilaiwing.eta.ui.screens.pixiv.PixivSettingsActivity
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ExtensionHubScreen(
    context: Context,
    onBack: () -> Unit,
) {
    val appContext = remember(context) { context.applicationContext }
    val lifecycleOwner = LocalLifecycleOwner.current
    val mangaConfigFlow = remember(appContext) { MangaConfigStore.configFlow(appContext) }
    val liveMangaConfig by mangaConfigFlow.collectAsStateWithLifecycle()
    val pixivConfigFlow = remember(appContext) { PixivConfigStore.configFlow(appContext) }
    val livePixivConfig by pixivConfigFlow.collectAsStateWithLifecycle()

    var effectiveMangaEnabled by remember(appContext) {
        mutableStateOf(MangaConfigStore.snapshot(appContext).enabled)
    }
    var effectivePixivEnabled by remember(appContext) {
        mutableStateOf(PixivConfigStore.snapshot(appContext).enabled)
    }

    LaunchedEffect(liveMangaConfig.enabled) {
        effectiveMangaEnabled = liveMangaConfig.enabled
    }

    LaunchedEffect(livePixivConfig.enabled) {
        effectivePixivEnabled = livePixivConfig.enabled
    }

    DisposableEffect(lifecycleOwner, appContext) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                effectiveMangaEnabled = MangaConfigStore.snapshot(appContext).enabled
                effectivePixivEnabled = PixivConfigStore.snapshot(appContext).enabled
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    ScaffoldPage(
        title = stringResource(R.string.extension_hub_title),
        onBack = onBack,
    ) {
        item(key = "dimension_hero") {
            DimensionHeroCard(
                title = stringResource(R.string.extension_hub_title),
                subtitle = stringResource(R.string.extension_hub_hero_subtitle),
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(top = 4.dp, bottom = 14.dp),
            )
        }

        item(key = "dimension_modules") {
            Card(
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 16.dp),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    DimensionModuleRow(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        iconTint = MiuixTheme.colorScheme.primary,
                        title = stringResource(R.string.extension_hub_manga_title),
                        checked = effectiveMangaEnabled,
                        onCheckedChange = { checked ->
                            effectiveMangaEnabled = checked
                            MangaConfigStore.update(appContext) { it.copy(enabled = checked) }
                        },
                        onClick = { MangaSettingsActivity.launch(context) },
                    )

                    DimensionModuleRow(
                        icon = Icons.Rounded.PhotoLibrary,
                        iconTint = MiuixTheme.colorScheme.primary,
                        title = stringResource(R.string.extension_hub_pixiv_title),
                        checked = effectivePixivEnabled,
                        onCheckedChange = { checked ->
                            effectivePixivEnabled = checked
                            PixivConfigStore.update(appContext) { it.copy(enabled = checked) }
                        },
                        onClick = { PixivSettingsActivity.launch(context) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DimensionHeroCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val primary = MiuixTheme.colorScheme.primary
    val surface = MiuixTheme.colorScheme.surfaceContainerHigh
    val heroBrush = remember(primary, surface) {
        Brush.linearGradient(
            colors = listOf(
                primary.copy(alpha = 0.14f),
                primary.copy(alpha = 0.05f),
                surface,
            ),
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(surface)
            .background(heroBrush)
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = primary,
                    modifier = Modifier.size(22.dp),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = title,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DimensionModuleRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(iconTint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp),
            )
        }

        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
