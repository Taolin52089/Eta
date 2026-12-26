package io.github.qilaiwing.eta.ui.components.browser
import io.github.qilaiwing.eta.ui.coui.EtaIconSizes
import io.github.qilaiwing.eta.ui.coui.EtaIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.browser.AgentBrowserSession
import io.github.qilaiwing.eta.agent.browser.BrowserSessionSnapshot
import io.github.qilaiwing.eta.agent.browser.BrowserViewportMode
import io.github.qilaiwing.eta.ui.components.StatusRunning
import io.github.qilaiwing.eta.ui.components.StatusSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import io.github.qilaiwing.eta.ui.coui.EtaIcon
import io.github.qilaiwing.eta.ui.coui.EtaIconButton
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.etaBorder
import io.github.qilaiwing.eta.ui.coui.etaSurface
import io.github.qilaiwing.eta.ui.coui.EtaTheme

/**
 * 平板与折叠屏展开态（>= 840dp）右侧伴随浏览器工作台。
 *
 * 与左侧聊天流并行呈现实时活体网页与 120fps AI 操作轨迹；
 * 支持手指直接在右侧网页原位滑动/点击接管，完成后一键交还 Eta 继续执行。
 */
@Composable
internal fun BrowserCompanionPane(
    session: AgentBrowserSession,
    snapshot: BrowserSessionSnapshot,
    topInset: Dp,
    onOpenFullBrowser: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = EtaTheme.colors
    val isDesktop = snapshot.viewportMode == BrowserViewportMode.DESKTOP

    Row(modifier = modifier.fillMaxHeight()) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.dp)
                .background(colors.outline.copy(alpha = 0.22f)),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(colors.surface)
                .padding(top = topInset + 8.dp, start = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 伴随顶栏：导航 + 地址胶囊 + 桌面/移动模式 + 接管/全屏/收起
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                EtaIconButton(
                    onClick = { scope.launch(Dispatchers.IO) { session.goBackFromUser() } },
                    enabled = snapshot.canGoBack,
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                ) {
                    EtaIcon(
                        imageVector = EtaIcons.Back,
                        contentDescription = stringResource(R.string.browser_back),
                        modifier = Modifier.size(EtaIconSizes.Meta),
                        tint = if (snapshot.canGoBack) colors.onSurface else colors.disabledOnSecondaryVariant,
                    )
                }
                EtaIconButton(
                    onClick = { scope.launch(Dispatchers.IO) { session.goForwardFromUser() } },
                    enabled = snapshot.canGoForward,
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                ) {
                    EtaIcon(
                        imageVector = EtaIcons.NextForward,
                        contentDescription = stringResource(R.string.browser_forward),
                        modifier = Modifier.size(EtaIconSizes.Meta),
                        tint = if (snapshot.canGoForward) colors.onSurface else colors.disabledOnSecondaryVariant,
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .etaSurface(color = colors.surfaceContainerHigh, cornerRadius = 17.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EtaIcon(
                        imageVector = if (snapshot.url.startsWith("https://")) EtaIcons.Lock else EtaIcons.GlobalVpn,
                        contentDescription = null,
                        modifier = Modifier.size(EtaIconSizes.Meta),
                        tint = colors.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.width(6.dp))
                    EtaText(
                        text = snapshot.host.ifBlank { snapshot.title.ifBlank { stringResource(R.string.browser_stage_companion_title) } },
                        style = EtaTheme.textStyles.footnote1,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                EtaIconButton(
                    onClick = {
                        scope.launch(Dispatchers.IO) {
                            if (snapshot.isLoading) session.stopFromUser() else session.reloadFromUser()
                        }
                    },
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                ) {
                    EtaIcon(
                        imageVector = (if (snapshot.isLoading) EtaIcons.Close1 else EtaIcons.Refresh),
                        contentDescription = stringResource(if (snapshot.isLoading) R.string.browser_stop_loading else R.string.browser_refresh),
                        modifier = Modifier.size(EtaIconSizes.Meta),
                        tint = colors.onSurface,
                    )
                }
                EtaIconButton(
                    onClick = {
                        val next = if (isDesktop) BrowserViewportMode.MOBILE else BrowserViewportMode.DESKTOP
                        scope.launch(Dispatchers.IO) {
                            session.setViewportModeFromUser(context.applicationContext, next)
                        }
                    },
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                ) {
                    EtaIcon(
                        imageVector = (if (isDesktop) EtaIcons.Computer else EtaIcons.MyDevice),
                        contentDescription = stringResource(
                            if (isDesktop) R.string.browser_stage_mobile_mode else R.string.browser_stage_desktop_mode,
                        ),
                        modifier = Modifier.size(EtaIconSizes.Meta),
                        tint = if (isDesktop) colors.primary else colors.onSurfaceVariantActions,
                    )
                }
                EtaIconButton(
                    onClick = onOpenFullBrowser,
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                ) {
                    EtaIcon(
                        imageVector = EtaIcons.FullScreen,
                        contentDescription = stringResource(R.string.browser_stage_fullscreen),
                        modifier = Modifier.size(EtaIconSizes.Meta),
                        tint = colors.onSurfaceVariantActions,
                    )
                }
                EtaIconButton(
                    onClick = onDismiss,
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                ) {
                    EtaIcon(
                        imageVector = EtaIcons.Close1,
                        contentDescription = stringResource(R.string.browser_stage_dismiss),
                        modifier = Modifier.size(EtaIconSizes.Meta),
                        tint = colors.onSurfaceVariantActions,
                    )
                }
            }

            // 活体大画布：支持原位触摸直接接管 + 120fps AI 光标与轨迹
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .etaBorder(
                        width = 0.75.dp,
                        color = if (snapshot.isUserControlling || snapshot.needsUserAttention) {
                            colors.primary.copy(alpha = 0.45f)
                        } else {
                            colors.outline.copy(alpha = 0.24f)
                        },
                        cornerRadius = 18.dp,
                    ),
            ) {
                BrowserLiveCanvas(
                    session = session,
                    snapshot = snapshot,
                    cornerRadius = 18.dp,
                    useLiveSurface = true,
                    allowInlineTouch = true,
                    clipToViewport = false,
                    showFloatingActionLabel = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            snapshot.pendingDialog?.let { dialog ->
                BrowserPendingDialogBanner(
                    dialog = dialog,
                    onConfirm = { scope.launch(Dispatchers.IO) { session.resolvePendingDialogFromUser(true) } },
                    onCancel = { scope.launch(Dispatchers.IO) { session.resolvePendingDialogFromUser(false) } },
                )
            }

            // 底部控制状态栏：展示当前语义动作与一键「接管 / 交还 Eta」切换
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .etaSurface(color = colors.surfaceContainerHigh, cornerRadius = 14.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (snapshot.isAgentActive || snapshot.isLoading) StatusRunning else StatusSuccess),
                )
                EtaText(
                    text = resolveStageStatusLine(snapshot),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                BrowserStageActionPill(
                    label = stringResource(
                        if (snapshot.isUserControlling) R.string.browser_stage_resume_ai else R.string.browser_stage_takeover,
                    ),
                    highlighted = snapshot.isUserControlling || snapshot.needsUserAttention,
                    onClick = {
                        session.setInlineUserControl(!snapshot.isUserControlling)
                    },
                )
            }
        }
    }
}
