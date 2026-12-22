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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaCheckinPayload
import io.github.qilaiwing.eta.agent.manga.MangaFavoriteActionPayload
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.components.StatusWarning
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MangaErrorCard(
    detail: String,
    maxCardWidth: androidx.compose.ui.unit.Dp,
    onOpenSettings: () -> Unit,
) {
    val surfaceBg = MiuixTheme.colorScheme.surfaceContainerHigh
    val onSurface = MiuixTheme.colorScheme.onSurface
    val summaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val accent = MiuixTheme.colorScheme.primary

    Column(
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth()
            .squircleSurface(color = surfaceBg, cornerRadius = 18.dp)
            .squircleBorder(0.75.dp, StatusError.copy(alpha = 0.28f), 18.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = StatusError,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.manga_card_error_title),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
            )
        }
        Text(
            text = detail,
            fontSize = 12.sp,
            color = summaryColor,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.14f))
                .clickable(onClick = onOpenSettings)
                .padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = stringResource(R.string.manga_card_open_settings),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = accent,
            )
        }
    }
}

@Composable
internal fun MangaLoginRequiredCard(
    detail: String,
    maxCardWidth: androidx.compose.ui.unit.Dp,
    onGoLogin: () -> Unit,
) {
    val surfaceBg = MiuixTheme.colorScheme.surfaceContainerHigh
    val accent = MiuixTheme.colorScheme.primary
    val onSurface = MiuixTheme.colorScheme.onSurface
    val summaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary

    Column(
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth()
            .squircleSurface(color = surfaceBg, cornerRadius = 18.dp)
            .squircleBorder(0.75.dp, StatusWarning.copy(alpha = 0.35f), 18.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = StatusWarning,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.manga_card_login_required_title),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
            )
        }
        Text(
            text = detail,
            fontSize = 12.sp,
            color = summaryColor,
            lineHeight = 17.sp,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.14f))
                .clickable(onClick = onGoLogin)
                .padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Login,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = stringResource(R.string.manga_card_go_login),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = accent,
            )
        }
    }
}

@Composable
internal fun MangaFavoriteResultCard(
    favoriteAction: MangaFavoriteActionPayload,
    maxCardWidth: androidx.compose.ui.unit.Dp,
) {
    val surfaceBg = MiuixTheme.colorScheme.surfaceContainerHigh
    val outline = MiuixTheme.colorScheme.outline.copy(alpha = 0.24f)
    val onSurface = MiuixTheme.colorScheme.onSurface
    val summaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val accent = MiuixTheme.colorScheme.primary

    val titleText = when (favoriteAction.action) {
        "create" -> stringResource(R.string.manga_card_folder_created_title)
        "move" -> stringResource(R.string.manga_card_folder_moved_title)
        else -> if (favoriteAction.alreadyInState) {
            stringResource(R.string.manga_card_favorite_already_added_title)
        } else {
            stringResource(R.string.manga_card_favorite_added_title)
        }
    }
    val subText = favoriteAction.message.ifBlank {
        buildString {
            if (favoriteAction.albumId.isNotBlank()) append("JM${favoriteAction.albumId}")
            if (favoriteAction.folderName.isNotBlank()) {
                if (isNotEmpty()) append(" · ")
                append(favoriteAction.folderName)
            }
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth()
            .squircleSurface(color = surfaceBg, cornerRadius = 18.dp)
            .squircleBorder(0.75.dp, outline, 18.dp)
            .padding(14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f)),
        ) {
            Icon(
                imageVector = if (favoriteAction.action == "create" || favoriteAction.action == "move") {
                    Icons.Rounded.Folder
                } else {
                    Icons.Rounded.BookmarkAdded
                },
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = titleText,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
            )
            if (subText.isNotBlank()) {
                Text(
                    text = subText,
                    fontSize = 12.sp,
                    color = summaryColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun MangaCheckinCard(
    checkin: MangaCheckinPayload,
    maxCardWidth: androidx.compose.ui.unit.Dp,
) {
    val surfaceBg = MiuixTheme.colorScheme.surfaceContainerHigh
    val onSurface = MiuixTheme.colorScheme.onSurface
    val summaryColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val badgeColor = if (checkin.alreadyCheckedIn) MiuixTheme.colorScheme.primary else StatusSuccess

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth()
            .squircleSurface(color = surfaceBg, cornerRadius = 18.dp)
            .squircleBorder(0.75.dp, badgeColor.copy(alpha = 0.30f), 18.dp)
            .padding(14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(badgeColor.copy(alpha = 0.14f)),
        ) {
            Icon(
                imageVector = Icons.Rounded.EventAvailable,
                contentDescription = null,
                tint = badgeColor,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = stringResource(
                    if (checkin.alreadyCheckedIn) {
                        R.string.manga_card_checkin_already_title
                    } else {
                        R.string.manga_card_checkin_done_title
                    },
                ),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
            )
            if (checkin.message.isNotBlank()) {
                Text(
                    text = checkin.message,
                    fontSize = 12.sp,
                    color = summaryColor,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
