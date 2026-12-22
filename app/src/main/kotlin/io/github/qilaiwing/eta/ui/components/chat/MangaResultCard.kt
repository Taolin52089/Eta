package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.manga.MangaActivityPayload
import io.github.qilaiwing.eta.agent.manga.MangaProgressStore
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi
import io.github.qilaiwing.eta.ui.screens.manga.MangaSettingsActivity
import java.util.Locale

/**
 * 聊天流中的原生禁漫漫画卡片（脱离工作过程折叠条，直接展示在对话正文）。
 *
 * 四态渲染：
 * - Running：呼吸渐变加载占位；
 * - Search / Browse / Favorites：纵版封面牌堆（多条支持水平滑切），点击任意作品原地保持不动，唤起底部详情抽屉；
 * - Detail / Read：单本竖版海报卡片 + 轻操作条（主阅读 CTA + 「作品信息」唤起统一详情抽屉）；
 * - Error：清晰错误说明 + 打开设置按钮。
 */
@Composable
internal fun MangaResultCard(
    message: ToolActivityMessageUi,
    assistantOverlay: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val payload = remember(message.command) { MangaActivityPayload.decode(message.command) }
    val progressMap by remember(appContext) {
        MangaProgressStore.progressFlow(appContext)
    }.collectAsStateWithLifecycle()

    val horizontalPad = if (assistantOverlay) 14.dp else 20.dp
    val maxCardWidth = if (assistantOverlay) 300.dp else 380.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPad, vertical = 6.dp),
    ) {
        when {
            message.status == ToolActivityStatusUi.Running -> {
                MangaLoadingCard(
                    messageId = message.id,
                    isDownload = isDownloadArguments(message.argumentsSummary),
                    maxCardWidth = maxCardWidth,
                )
            }

            payload != null && payload.loginRequired -> {
                MangaLoginRequiredCard(
                    detail = payload.errorMessage?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.manga_card_login_required_body),
                    maxCardWidth = maxCardWidth,
                    onGoLogin = { MangaSettingsActivity.launch(context) },
                )
            }

            payload != null && payload.confirmRequired && payload.favoriteAction != null -> {
                MangaConfirmActionCard(
                    messageId = message.id,
                    favoriteAction = payload.favoriteAction,
                    maxCardWidth = maxCardWidth,
                    onOpenSettings = { MangaSettingsActivity.launch(context) },
                )
            }

            message.status == ToolActivityStatusUi.Failed ||
                message.status == ToolActivityStatusUi.Unknown ||
                payload == null ||
                !payload.errorMessage.isNullOrBlank() -> {
                val detail = payload?.errorMessage
                    ?: message.resultSummary
                    ?: stringResource(R.string.manga_card_error_title)
                MangaErrorCard(
                    detail = detail,
                    maxCardWidth = maxCardWidth,
                    onOpenSettings = { MangaSettingsActivity.launch(context) },
                )
            }

            payload.action == MangaActivityPayload.ACTION_DOWNLOAD && payload.download != null -> {
                MangaDownloadCard(
                    summary = payload.download,
                    maxCardWidth = maxCardWidth,
                )
            }

            payload.action == MangaActivityPayload.ACTION_FAVORITES -> {
                MangaFavoritesCardHost(
                    messageId = message.id,
                    payload = payload,
                    progressMap = progressMap,
                    maxCardWidth = maxCardWidth,
                    assistantOverlay = assistantOverlay,
                    onOpenSettings = { MangaSettingsActivity.launch(context) },
                )
            }

            (payload.action == MangaActivityPayload.ACTION_FAVORITE ||
                payload.action == MangaActivityPayload.ACTION_FAVORITE_FOLDER) &&
                payload.favoriteAction != null -> {
                MangaFavoriteResultCard(
                    favoriteAction = payload.favoriteAction,
                    maxCardWidth = maxCardWidth,
                )
            }

            payload.action == MangaActivityPayload.ACTION_CHECKIN && payload.checkin != null -> {
                MangaCheckinCard(
                    checkin = payload.checkin,
                    maxCardWidth = maxCardWidth,
                )
            }

            payload.album != null -> {
                MangaDetailPosterCard(
                    album = payload.album,
                    totalChapterCount = payload.effectiveChapterCount,
                    preferredChapterId = payload.targetChapterId,
                    preferredPageIndex = payload.targetPageIndex,
                    savedProgress = progressMap[payload.album.albumId],
                    maxCardWidth = maxCardWidth,
                    assistantOverlay = assistantOverlay,
                    detailStateKey = "${message.id}_${payload.album.albumId}",
                )
            }

            else -> {
                MangaSearchCardHost(
                    messageId = message.id,
                    payload = payload,
                    progressMap = progressMap,
                    maxCardWidth = maxCardWidth,
                    assistantOverlay = assistantOverlay,
                )
            }
        }
    }
}

private fun isDownloadArguments(argumentsSummary: String): Boolean {
    if (argumentsSummary.isBlank()) return false
    val lower = argumentsSummary.lowercase(Locale.US)
    return lower.contains("\"action\":\"download\"") ||
        lower.contains("\"action\": \"download\"") ||
        lower.contains("action=download") ||
        lower.contains("action: download")
}
