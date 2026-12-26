package io.github.qilaiwing.eta.ui.components.chat

import io.github.qilaiwing.eta.ui.coui.EtaLoadingIndicator

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.pixiv.PixivCardBookmark
import io.github.qilaiwing.eta.agent.pixiv.PixivConfirmExecutionState
import io.github.qilaiwing.eta.agent.pixiv.PixivRuntime
import io.github.qilaiwing.eta.ui.components.StatusError
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import io.github.qilaiwing.eta.ui.components.StatusWarning
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme

@Composable
internal fun PixivRemoveBookmarkConfirmBody(
    messageId: String,
    bookmark: PixivCardBookmark,
    appContext: Context,
    onOpenSettings: () -> Unit,
) {
    val repo = remember(appContext) { PixivRuntime.get(appContext) }
    val statesMap by repo.confirmActionStore.states.collectAsStateWithLifecycle()
    val execState = statesMap[messageId]
    val submitRemove: () -> Unit = {
        repo.confirmActionStore.submit(messageId) {
            bookmark.validateAccountMatch(repo.currentAccount())
            repo.deleteBookmark(bookmark.illustId)
            val label = if (bookmark.title.isNotBlank()) {
                "「${bookmark.title}」(#${bookmark.illustId})"
            } else {
                "#${bookmark.illustId}"
            }
            appContext.getString(R.string.pixiv_card_unbookmarked, label)
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        PixivCardHeader(
            icon = Icons.Rounded.WarningAmber,
            iconTint = StatusWarning,
            title = stringResource(R.string.pixiv_card_confirm_remove_title),
            subtitle = "#${bookmark.illustId}",
        )
        EtaText(
            text = bookmark.message.ifBlank {
                stringResource(R.string.pixiv_card_confirm_remove_prompt, bookmark.illustId)
            },
            style = EtaTheme.textStyles.body2,
            color = EtaTheme.colors.onSurface,
        )

        when (execState) {
            null -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CardActionButton(
                        text = stringResource(R.string.pixiv_card_confirm_cancel),
                        primary = false,
                        onClick = { repo.confirmActionStore.markCancelled(messageId) },
                        modifier = Modifier.weight(1f),
                    )
                    CardActionButton(
                        text = stringResource(R.string.pixiv_card_confirm_remove_action),
                        icon = Icons.Rounded.DeleteOutline,
                        destructive = true,
                        onClick = submitRemove,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            PixivConfirmExecutionState.Executing -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EtaLoadingIndicator(size = 16.dp)
                    EtaText(
                        text = stringResource(R.string.pixiv_card_confirm_executing),
                        style = EtaTheme.textStyles.footnote1,
                        color = EtaTheme.colors.onSurfaceVariantSummary,
                    )
                }
            }

            is PixivConfirmExecutionState.Succeeded -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    EtaIcon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = StatusSuccess,
                        modifier = Modifier.size(18.dp),
                    )
                    EtaText(
                        text = execState.message,
                        style = EtaTheme.textStyles.footnote1,
                        color = StatusSuccess,
                    )
                }
            }

            PixivConfirmExecutionState.Cancelled -> {
                EtaText(
                    text = stringResource(R.string.pixiv_card_confirm_cancelled),
                    style = EtaTheme.textStyles.footnote1,
                    color = EtaTheme.colors.onSurfaceVariantSummary,
                )
            }

            is PixivConfirmExecutionState.Failed -> {
                EtaText(
                    text = execState.message,
                    style = EtaTheme.textStyles.footnote1,
                    color = StatusError,
                )
                if (execState.message != PixivCardBookmark.ACCOUNT_MISMATCH_MESSAGE) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (execState.authRequired) {
                            CardActionButton(
                                text = stringResource(R.string.pixiv_card_open_settings),
                                icon = Icons.AutoMirrored.Rounded.Login,
                                primary = true,
                                onClick = onOpenSettings,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            CardActionButton(
                                text = stringResource(R.string.pixiv_card_confirm_retry),
                                destructive = true,
                                onClick = submitRemove,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}
