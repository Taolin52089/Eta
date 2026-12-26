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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.ConfirmExecutionState
import io.github.qilaiwing.eta.agent.manga.MangaFavoriteActionPayload
import io.github.qilaiwing.eta.agent.manga.MangaRuntime
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.etaBorder
import io.github.qilaiwing.eta.ui.coui.etaSurface
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun MangaConfirmActionCard(
    messageId: String,
    favoriteAction: MangaFavoriteActionPayload,
    maxCardWidth: androidx.compose.ui.unit.Dp,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }

    // 确认执行态托管在仓库级 MangaConfirmActionStore，不绑定随列表离屏销毁的协程作用域，
    // 也不把瞬态 EXECUTING 存入 SavedState（进程重启后恢复为初始可操作态）
    val confirmStates by MangaRuntime.confirmActionStore.states.collectAsStateWithLifecycle()
    val execState = confirmStates[messageId]

    val isDeleteFolder = favoriteAction.action == "delete"
    val folderDisplayLabel = if (favoriteAction.folderName.isNotBlank()) {
        "「${favoriteAction.folderName}」(#${favoriteAction.folderId})"
    } else {
        "#${favoriteAction.folderId}"
    }

    val surfaceBg = EtaTheme.colors.surfaceContainerHigh
    val onSurface = EtaTheme.colors.onSurface
    val summaryColor = EtaTheme.colors.onSurfaceVariantSummary
    val accent = EtaTheme.colors.primary

    val borderColor = when (execState) {
        is ConfirmExecutionState.Succeeded -> StatusSuccess.copy(alpha = 0.35f)
        is ConfirmExecutionState.Cancelled -> EtaTheme.colors.outline.copy(alpha = 0.24f)
        else -> StatusError.copy(alpha = 0.35f)
    }

    Column(
        modifier = Modifier
            .widthIn(max = maxCardWidth)
            .fillMaxWidth()
            .etaSurface(color = surfaceBg, cornerRadius = 18.dp)
            .etaBorder(0.75.dp, borderColor, 18.dp)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EtaIcon(
                imageVector = when (execState) {
                    is ConfirmExecutionState.Succeeded -> Icons.Rounded.CheckCircle
                    is ConfirmExecutionState.Cancelled -> Icons.Rounded.BookmarkBorder
                    else -> Icons.Rounded.DeleteOutline
                },
                contentDescription = null,
                tint = when (execState) {
                    is ConfirmExecutionState.Succeeded -> StatusSuccess
                    is ConfirmExecutionState.Cancelled -> summaryColor
                    else -> StatusError
                },
                modifier = Modifier.size(18.dp),
            )
            EtaText(
                text = stringResource(
                    if (isDeleteFolder) {
                        R.string.manga_card_confirm_delete_folder_title
                    } else {
                        R.string.manga_card_confirm_remove_fav_title
                    },
                ),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = onSurface,
            )
        }

        val bodyText = when (execState) {
            is ConfirmExecutionState.Succeeded -> execState.message.ifBlank {
                if (isDeleteFolder) {
                    stringResource(R.string.manga_card_confirm_done_delete_folder, folderDisplayLabel)
                } else {
                    stringResource(R.string.manga_card_confirm_done_remove_fav, favoriteAction.albumId)
                }
            }
            is ConfirmExecutionState.Cancelled -> stringResource(R.string.manga_card_confirm_cancelled)
            is ConfirmExecutionState.Failed -> execState.message
            null, ConfirmExecutionState.Executing -> if (isDeleteFolder) {
                stringResource(R.string.manga_card_confirm_delete_folder_body, folderDisplayLabel)
            } else {
                stringResource(R.string.manga_card_confirm_remove_fav_body, favoriteAction.albumId)
            }
        }

        EtaText(
            text = bodyText,
            fontSize = 12.sp,
            color = if (execState is ConfirmExecutionState.Failed) StatusError else summaryColor,
            lineHeight = 17.sp,
        )

        if (execState is ConfirmExecutionState.Failed && execState.authRequired) {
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

        if (execState == null || execState is ConfirmExecutionState.Executing || execState is ConfirmExecutionState.Failed) {
            val busy = execState is ConfirmExecutionState.Executing
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(EtaTheme.colors.surfaceContainerHighest.copy(alpha = 0.7f))
                        .clickable(enabled = !busy) {
                            MangaRuntime.confirmActionStore.markCancelled(messageId)
                        }
                        .padding(vertical = 8.dp),
                ) {
                    EtaText(
                        text = stringResource(R.string.manga_card_confirm_cancel_btn),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = onSurface,
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(StatusError.copy(alpha = if (busy) 0.08f else 0.16f))
                        .clickable(enabled = !busy) {
                            val repo = MangaRuntime.get(appContext)
                            val expectedUid = favoriteAction.accountUid.trim()
                            val currentAccount = repo.currentAccount()
                            val precheckFailure: Pair<String, Boolean>? = when {
                                expectedUid.isEmpty() -> appContext.getString(
                                    R.string.manga_card_confirm_missing_account,
                                ) to false
                                currentAccount == null || currentAccount.expired -> appContext.getString(
                                    R.string.manga_card_confirm_login_required,
                                ) to true
                                currentAccount.uid.trim() != expectedUid -> appContext.getString(
                                    R.string.manga_card_confirm_account_changed,
                                ) to false
                                else -> null
                            }
                            if (precheckFailure != null) {
                                MangaRuntime.confirmActionStore.fail(
                                    messageId = messageId,
                                    message = precheckFailure.first,
                                    authRequired = precheckFailure.second,
                                )
                            } else {
                                MangaRuntime.confirmActionStore.submit(messageId) {
                                    if (isDeleteFolder) {
                                        repo.deleteFavoriteFolderConfirmed(
                                            folderId = favoriteAction.folderId,
                                            expectedAccountUid = expectedUid,
                                        ).message
                                    } else {
                                        repo.setFavoriteConfirmed(
                                            albumId = favoriteAction.albumId,
                                            desiredAdded = false,
                                            expectedAccountUid = expectedUid,
                                        ).message
                                    }
                                }
                            }
                        }
                        .padding(vertical = 8.dp),
                ) {
                    EtaText(
                        text = stringResource(
                            when {
                                busy -> R.string.manga_card_confirm_executing
                                isDeleteFolder -> R.string.manga_card_confirm_delete_folder_btn
                                else -> R.string.manga_card_confirm_remove_fav_btn
                            },
                        ),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = StatusError,
                    )
                }
            }
        }
    }
}
