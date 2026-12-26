package io.github.qilaiwing.eta.ui.screens.providers

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.data.model.ProviderSetting
import io.github.qilaiwing.eta.data.provider.ProviderSourceRegistry
import io.github.qilaiwing.eta.ui.components.providerBrandLogoRes as sharedProviderBrandLogoRes
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons
import io.github.qilaiwing.eta.ui.coui.EtaSettingsGroup
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun ProviderSection(
    title: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    EtaSettingsGroup(title = title, modifier = modifier) {
        content()
    }
}

/** 厂商品牌原色图标；资源已经包含适合圆形裁剪的背景与安全区。 */
@Composable
internal fun ProviderBrandIcon(
    sourceType: String,
    modifier: Modifier = Modifier,
) {
    val logo = providerBrandLogoRes(sourceType) ?: return
    ProviderBrandImage(logo = logo, modifier = modifier)
}

@Composable
private fun ProviderBrandImage(
    @DrawableRes logo: Int,
    modifier: Modifier = Modifier,
) {
    Image(
        painter = painterResource(logo),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier
            .padding(end = 8.dp)
            .size(24.dp)
            .clip(CircleShape),
    )
}

@DrawableRes
internal fun providerBrandLogoRes(provider: ProviderSetting): Int? =
    sharedProviderBrandLogoRes(provider)

@DrawableRes
internal fun providerBrandLogoRes(sourceType: String): Int? =
    sharedProviderBrandLogoRes(sourceType)

/** 列表展示只对已识别的官方/内置来源显示品牌图标，避免第三方兼容网关套用协议原厂 Logo。 */
@DrawableRes
internal fun providerDisplayBrandLogoRes(provider: ProviderSetting): Int? =
    ProviderSourceRegistry.resolveExplicitBrand(provider)?.let(::sharedProviderBrandLogoRes)

/** 已知厂商使用品牌图标，未知来源统一使用中性网关图标。 */
@Composable
internal fun ProviderIcon(
    provider: ProviderSetting,
    modifier: Modifier = Modifier,
) {
    val logo = providerDisplayBrandLogoRes(provider)
    if (logo != null) {
        ProviderBrandImage(logo = logo, modifier = modifier)
        return
    }

    Box(
        modifier = modifier
            .padding(end = 8.dp)
            .size(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        EtaIcon(
            imageVector = EtaIcons.Router,
            contentDescription = null,
            modifier = Modifier.size(EtaIconSizes.ListAction),
            tint = EtaTheme.colors.onSurfaceVariantActions,
        )
    }
}

internal enum class TagChipTone { Normal, Emphasized }

/** 小胶囊标签，用于能力标签与状态标记。 */
@Composable
internal fun TagChip(
    text: String,
    tone: TagChipTone = TagChipTone.Normal,
) {
    val background: Color
    val foreground: Color
    val weight: FontWeight
    when (tone) {
        TagChipTone.Normal -> {
            background = EtaTheme.colors.secondaryContainer
            foreground = EtaTheme.colors.onSurfaceVariantSummary
            weight = FontWeight.Normal
        }
        TagChipTone.Emphasized -> {
            background = EtaTheme.colors.tertiaryContainer
            foreground = EtaTheme.colors.onTertiaryContainer
            weight = FontWeight.Medium
        }
    }
    EtaText(
        text = text,
        style = EtaTheme.textStyles.footnote2,
        fontWeight = weight,
        color = foreground,
        modifier = Modifier
            .background(background, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
