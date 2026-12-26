package io.github.qilaiwing.eta.ui.screens.extensions

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Item
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text
import com.itos.coui.theme.CouiTheme
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaConfigStore
import io.github.qilaiwing.eta.agent.pixiv.PixivConfigStore
import io.github.qilaiwing.eta.ui.components.ScaffoldPage
import io.github.qilaiwing.eta.ui.coui.EtaDivider
import io.github.qilaiwing.eta.ui.coui.EtaItemTitle
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaSwitch
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.screens.manga.MangaSettingsActivity
import io.github.qilaiwing.eta.ui.screens.pixiv.PixivSettingsActivity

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
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp, bottom = 4.dp),
            )
        }

        item(key = "dimension_modules") {
            EtaSettingsGroup {
                DimensionModuleRow(
                    icon = CouiIcons.Filled.BookOpen,
                    title = stringResource(R.string.extension_hub_manga_title),
                    checked = effectiveMangaEnabled,
                    onCheckedChange = { checked ->
                        effectiveMangaEnabled = checked
                        MangaConfigStore.update(appContext) { it.copy(enabled = checked) }
                    },
                    onClick = { MangaSettingsActivity.launch(context) },
                )
                EtaDivider()
                DimensionModuleRow(
                    icon = CouiIcons.Filled.Photo,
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

@Composable
private fun DimensionHeroCard(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val colors = EtaTheme.colors
    val primary = colors.primary
    val surface = colors.surfaceContainerHigh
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
                    imageVector = CouiIcons.Filled.AI,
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
                    kind = CouiTextKind.ItemTitle,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    kind = CouiTextKind.ItemSummary,
                    color = colors.onSurfaceVariantSummary,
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
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val colors = EtaTheme.colors
    val iconTint = colors.primary
    val dark = CouiTheme.isDark
    Item(
        icon = {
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
        },
        title = { EtaItemTitle(text = title) },
        trailing = {
            EtaSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                dark = dark,
            )
        },
        onClick = onClick,
        dark = dark,
    )
}
