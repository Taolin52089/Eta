package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.pixiv.PixivActivityPayload
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusWarning
import java.util.Locale
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PixivErrorCardBody(
    title: String,
    message: String,
    authRequired: Boolean,
    onOpenSettings: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        PixivCardHeader(
            icon = if (authRequired) Icons.AutoMirrored.Rounded.Login else Icons.Rounded.ErrorOutline,
            iconTint = if (authRequired) StatusWarning else StatusError,
            title = title,
            subtitle = null,
        )
        Text(
            text = message,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        CardActionButton(
            text = stringResource(R.string.pixiv_card_open_settings),
            icon = Icons.Rounded.Settings,
            primary = authRequired,
            onClick = onOpenSettings,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun PixivCardHeader(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    iconTint: Color = MiuixTheme.colorScheme.primary,
    badge: String? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.subtitle,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!badge.isNullOrBlank()) {
            Text(
                text = badge,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
internal fun CardActionButton(
    text: String,
    icon: ImageVector? = null,
    primary: Boolean = false,
    destructive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = when {
        destructive -> StatusError
        primary -> MiuixTheme.colorScheme.primary
        else -> MiuixTheme.colorScheme.surfaceContainerHighest
    }
    val fg = when {
        destructive -> Color.White
        primary -> MiuixTheme.colorScheme.onPrimary
        else -> MiuixTheme.colorScheme.onSurface
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun headerTitleForAction(action: String): String = when (action) {
    PixivActivityPayload.ACTION_RANKING -> stringResource(R.string.pixiv_card_title_ranking)
    PixivActivityPayload.ACTION_ILLUST -> stringResource(R.string.pixiv_card_title_illust)
    PixivActivityPayload.ACTION_ARTIST -> stringResource(R.string.pixiv_card_title_artist)
    PixivActivityPayload.ACTION_RELATED -> stringResource(R.string.pixiv_card_title_related)
    PixivActivityPayload.ACTION_BOOKMARKS -> stringResource(R.string.pixiv_card_title_bookmarks)
    PixivActivityPayload.ACTION_BOOKMARK -> stringResource(R.string.pixiv_card_title_bookmark)
    PixivActivityPayload.ACTION_DOWNLOAD -> stringResource(R.string.pixiv_card_title_download)
    else -> stringResource(R.string.pixiv_card_title_search)
}

internal fun headerIconForAction(action: String): ImageVector = when (action) {
    PixivActivityPayload.ACTION_RANKING -> Icons.Rounded.Leaderboard
    PixivActivityPayload.ACTION_ARTIST -> Icons.Rounded.Person
    PixivActivityPayload.ACTION_BOOKMARKS -> Icons.Rounded.BookmarkAdded
    PixivActivityPayload.ACTION_DOWNLOAD -> Icons.Rounded.Download
    else -> Icons.Rounded.Search
}

@Composable
internal fun buildHeaderSubtitle(
    payload: PixivActivityPayload,
    displayPage: Int = payload.page,
): String {
    val pageLabel = if (displayPage > 1) stringResource(R.string.pixiv_card_page_num, displayPage) else null
    val restrictLabel = when (payload.action) {
        PixivActivityPayload.ACTION_BOOKMARKS -> stringResource(
            if (payload.restrict == "public") {
                R.string.pixiv_card_restrict_public
            } else {
                R.string.pixiv_card_restrict_private
            },
        )
        else -> null
    }
    val relatedLabel = if (payload.action == PixivActivityPayload.ACTION_RELATED && payload.query.isNotBlank()) {
        stringResource(R.string.pixiv_card_related_prefix, payload.query)
    } else {
        null
    }
    return buildString {
        when (payload.action) {
            PixivActivityPayload.ACTION_SEARCH -> {
                if (payload.query.isNotBlank()) append("「${payload.query}」")
                if (pageLabel != null) {
                    if (isNotEmpty()) append(" · ")
                    append(pageLabel)
                }
            }
            PixivActivityPayload.ACTION_RANKING -> {
                append(payload.mode.ifBlank { "day" })
                if (payload.date.isNotBlank()) append(" · ${payload.date}")
                if (pageLabel != null) append(" · $pageLabel")
            }
            PixivActivityPayload.ACTION_BOOKMARKS -> {
                if (restrictLabel != null) append(restrictLabel)
                if (payload.tag.isNotBlank()) append(" · #${payload.tag}")
            }
            PixivActivityPayload.ACTION_RELATED -> {
                if (relatedLabel != null) append(relatedLabel)
            }
            PixivActivityPayload.ACTION_ARTIST -> {
                if (pageLabel != null) append(pageLabel)
            }
        }
    }
}

internal fun formatCompactCount(value: Int): String = when {
    value >= 10000 -> String.format(Locale.US, "%.1fw", value / 10000.0)
    value >= 1000 -> String.format(Locale.US, "%.1fk", value / 1000.0)
    else -> value.toString()
}

internal fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes.toDouble() / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes.toDouble() / 1024.0)
    else -> "$bytes B"
}
