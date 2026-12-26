package io.github.qilaiwing.eta.ui.screens.extensions

import android.content.Context
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.icon.Icon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Item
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
private fun DimensionModuleRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val colors = EtaTheme.colors
    val dark = CouiTheme.isDark
    Item(
        modifier = Modifier.fillMaxWidth(),
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(24.dp),
            )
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
