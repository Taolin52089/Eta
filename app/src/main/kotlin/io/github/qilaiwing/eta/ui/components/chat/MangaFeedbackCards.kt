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
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.etaBorder
import io.github.qilaiwing.eta.ui.coui.etaSurface
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun MangaErrorCard(
    detail: String,
    maxCardWidth: androidx.compose.ui.unit.Dp,
    onOpenSettings: () -> Unit,
) {
    val surfaceBg = EtaTheme.colors.surfaceContainerHigh
    val onSurface = EtaTheme.colors.onSurface
    val summaryColor = EtaTheme.colors.onSurfaceVariantSummary
    val accent = EtaTheme.colors.primary

    Column(
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth()
            .etaSurface(color = surfaceBg, cornerRadius = 18.dp)
            .etaBorder(0.75.dp, StatusError.copy(alpha = 0.28f), 18.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EtaIcon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = StatusError,
                modifier = Modifier.size(18.dp),
            )
            EtaText(
                text = stringResource(R.string.manga_card_error_title),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
            )
        }
        EtaText(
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
            EtaIcon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp),
            )
            EtaText(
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
    val surfaceBg = EtaTheme.colors.surfaceContainerHigh
    val accent = EtaTheme.colors.primary
    val onSurface = EtaTheme.colors.onSurface
    val summaryColor = EtaTheme.colors.onSurfaceVariantSummary

    Column(
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth()
            .etaSurface(color = surfaceBg, cornerRadius = 18.dp)
            .etaBorder(0.75.dp, StatusWarning.copy(alpha = 0.35f), 18.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EtaIcon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = StatusWarning,
                modifier = Modifier.size(18.dp),
            )
            EtaText(
                text = stringResource(R.string.manga_card_login_required_title),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
            )
        }
        EtaText(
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
            EtaIcon(
                imageVector = Icons.AutoMirrored.Rounded.Login,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp),
            )
            EtaText(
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
    val surfaceBg = EtaTheme.colors.surfaceContainerHigh
    val outline = EtaTheme.colors.outline.copy(alpha = 0.24f)
    val onSurface = EtaTheme.colors.onSurface
    val summaryColor = EtaTheme.colors.onSurfaceVariantSummary
    val accent = EtaTheme.colors.primary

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
            .etaSurface(color = surfaceBg, cornerRadius = 18.dp)
            .etaBorder(0.75.dp, outline, 18.dp)
            .padding(14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f)),
        ) {
            EtaIcon(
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
            EtaText(
                text = titleText,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
            )
            if (subText.isNotBlank()) {
                EtaText(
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
    val surfaceBg = EtaTheme.colors.surfaceContainerHigh
    val onSurface = EtaTheme.colors.onSurface
    val summaryColor = EtaTheme.colors.onSurfaceVariantSummary
    val badgeColor = if (checkin.alreadyCheckedIn) EtaTheme.colors.primary else StatusSuccess

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth()
            .etaSurface(color = surfaceBg, cornerRadius = 18.dp)
            .etaBorder(0.75.dp, badgeColor.copy(alpha = 0.30f), 18.dp)
            .padding(14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(badgeColor.copy(alpha = 0.14f)),
        ) {
            EtaIcon(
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
            EtaText(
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
                EtaText(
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
