package io.github.qilaiwing.eta.ui.components.chat

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.pixiv.PixivActivityPayload
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi
import io.github.qilaiwing.eta.ui.screens.pixiv.PixivSettingsActivity
import io.github.qilaiwing.eta.ui.screens.pixiv.PixivViewerActivity
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 聊天流中的原生 Pixiv 结果卡片（脱离工作过程折叠条，直接呈现在对话正文）。
 *
 * 支持形态：
 * - Running：呼吸渐变加载占位；
 * - 列表牌堆（search / ranking / artist / related / bookmarks）：接入 [DimensionDeckCard]（居中纵版牌堆，支持水平滑切与两级零 Token 分页），点击直达全屏看图；
 * - 单作品详情卡（illust）：预览图、标题、画师、统计、标签与全屏看图入口；
 * - 下载完成卡（download）：保存摘要与打开文件入口；
 * - 收藏结果 / 取消收藏确认卡（bookmark）：取消收藏接入仓库级 [io.github.qilaiwing.eta.agent.pixiv.PixivConfirmActionStore]；
 * - 未登录引导 / 错误卡：直达 [PixivSettingsActivity]。
 */
@Composable
internal fun PixivResultCard(
    message: ToolActivityMessageUi,
    assistantOverlay: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appContext = remember(context) { context.applicationContext }
    val payload = remember(message.command) { PixivActivityPayload.decodeOrNull(message.command) }

    val horizontalPad = if (assistantOverlay) 14.dp else 20.dp
    val maxWidth = if (assistantOverlay) 300.dp else 380.dp
    val cardRadius = 18.dp
    val surfaceColor = MiuixTheme.colorScheme.surfaceContainer
    val borderColor = MiuixTheme.colorScheme.outline.copy(alpha = 0.24f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPad, vertical = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = maxWidth)
                .fillMaxWidth()
                .squircleSurface(
                    color = surfaceColor,
                    cornerRadius = cardRadius,
                )
                .squircleBorder(
                    width = 0.5.dp,
                    color = borderColor,
                    cornerRadius = cardRadius,
                )
                .padding(if (assistantOverlay) 11.dp else 14.dp),
        ) {
            when {
            message.status == ToolActivityStatusUi.Running && payload == null -> {
                PixivRunningPlaceholder(
                    label = message.argumentsSummary.ifBlank { stringResource(R.string.pixiv_card_running_default) },
                )
            }

            payload == null -> {
                PixivErrorCardBody(
                    title = stringResource(R.string.pixiv_card_title_search),
                    message = message.argumentsSummary.ifBlank { stringResource(R.string.pixiv_card_parse_error) },
                    authRequired = false,
                    onOpenSettings = { PixivSettingsActivity.launch(context) },
                )
            }

            payload.confirmRequired && payload.bookmark != null -> {
                PixivRemoveBookmarkConfirmBody(
                    messageId = message.id,
                    bookmark = payload.bookmark,
                    appContext = appContext,
                    onOpenSettings = { PixivSettingsActivity.launch(context) },
                )
            }

            payload.authRequired || payload.errorMessage.isNotBlank() -> {
                PixivErrorCardBody(
                    title = headerTitleForAction(payload.action),
                    message = payload.errorMessage.ifBlank {
                        message.argumentsSummary.ifBlank { stringResource(R.string.pixiv_card_request_failed) }
                    },
                    authRequired = payload.authRequired,
                    onOpenSettings = { PixivSettingsActivity.launch(context) },
                )
            }

            payload.action == PixivActivityPayload.ACTION_DOWNLOAD && payload.download != null -> {
                PixivDownloadCardBody(
                    download = payload.download,
                    onOpenFile = { uriStr, mime ->
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(Uri.parse(uriStr), mime.ifBlank { "image/*" })
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }.onFailure {
                            Toast.makeText(
                                appContext,
                                appContext.getString(R.string.pixiv_card_open_file_failed),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                )
            }

            payload.action == PixivActivityPayload.ACTION_BOOKMARK && payload.bookmark != null -> {
                PixivBookmarkDoneBody(bookmark = payload.bookmark)
            }

            payload.action == PixivActivityPayload.ACTION_ILLUST && payload.detail != null -> {
                PixivSingleIllustCardBody(
                    detail = payload.detail,
                    appContext = appContext,
                    onOpenViewer = { PixivViewerActivity.launch(context, payload.detail.id) },
                )
            }

            else -> {
                PixivGridCardBody(
                    messageId = message.id,
                    payload = payload,
                    assistantOverlay = assistantOverlay,
                    appContext = appContext,
                    onOpenIllust = { illustId -> PixivViewerActivity.launch(context, illustId) },
                )
            }
        }
        }
    }
}

@Composable
private fun PixivRunningPlaceholder(label: String) {
    val transition = rememberInfiniteTransition(label = "pixiv_shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pixiv_shimmer_alpha",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        CircularProgressIndicator(size = 18.dp)
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = alpha),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
