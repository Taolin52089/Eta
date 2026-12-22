package io.github.qilaiwing.eta.ui.markdown.rich

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Schema
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.ui.components.EtaMonospace
import io.github.qilaiwing.eta.ui.markdown.MarkdownStyle
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 聊天流内的 Mermaid 卡片：
 * - 流式生成中只显示占位与源码摘要，不渲染半截代码；
 * - 生成结束后自动用离线 WebView 在卡片内联渲染图表（无需点击按钮）；
 * - 保留标题、MERMAID 标记、源码切换、复制与全屏预览入口；
 * - 渲染失败时回退为本地化错误提示与“查看源码”。
 */
@Composable
internal fun MermaidPreviewCard(
    spec: MermaidBlockSpec,
    style: MarkdownStyle,
    isStreamingOpen: Boolean,
    modifier: Modifier = Modifier,
) {
    var showSource by rememberSaveable(spec.code) { mutableStateOf(false) }
    var showFullscreen by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var renderState by remember(spec.code, style.isDark) {
        mutableStateOf<MermaidInlineRenderState>(MermaidInlineRenderState.Rendering)
    }

    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_400L)
            copied = false
        }
    }

    val kindLabel = spec.kind.displayLabel()
    val cardTitle = spec.title ?: kindLabel
    val canRender = !isStreamingOpen && spec.code.isNotBlank()

    // 页面加载、JS 执行或 bridge 回调任一环节卡住时，在 6 秒后回退到可见的失败提示，避免永久白屏。
    LaunchedEffect(spec.code, style.isDark, showSource, isStreamingOpen, renderState) {
        if (!canRender || showSource) return@LaunchedEffect
        if (renderState !is MermaidInlineRenderState.Rendering) return@LaunchedEffect
        delay(MERMAID_INLINE_RENDER_TIMEOUT_MS)
        if (renderState is MermaidInlineRenderState.Rendering) {
            renderState = MermaidInlineRenderState.Failed("Mermaid render timed out.")
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleSurface(color = style.codeBackground, cornerRadius = 14.dp)
            .squircleBorder(width = 0.5.dp, color = style.subtleBorderColor, cornerRadius = 14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
                .background(style.codeHeaderBackground)
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.AccountTree,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = MiuixTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = cardTitle,
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = style.strongColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "MERMAID",
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontFamily = EtaMonospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = style.secondaryColor,
                modifier = Modifier.padding(end = 4.dp),
            )
            IconButton(
                onClick = { showSource = !showSource },
                minWidth = 32.dp,
                minHeight = 32.dp,
            ) {
                Icon(
                    imageVector = if (showSource) Icons.Rounded.Schema else Icons.Rounded.Code,
                    contentDescription = stringResource(
                        if (showSource) R.string.rich_mermaid_view_diagram else R.string.rich_mermaid_view_source,
                    ),
                    modifier = Modifier.size(15.dp),
                    tint = style.secondaryColor,
                )
            }
            IconButton(
                onClick = {
                    @Suppress("DEPRECATION")
                    clipboard.setText(AnnotatedString(spec.code))
                    copied = true
                },
                minWidth = 32.dp,
                minHeight = 32.dp,
            ) {
                Icon(
                    imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(if (copied) R.string.copy_copied else R.string.copy_code),
                    modifier = Modifier.size(14.dp),
                    tint = if (copied) MiuixTheme.colorScheme.primary else style.secondaryColor,
                )
            }
            if (canRender) {
                IconButton(
                    onClick = { showFullscreen = true },
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInFull,
                        contentDescription = stringResource(R.string.rich_mermaid_open_fullscreen),
                        modifier = Modifier.size(14.dp),
                        tint = MiuixTheme.colorScheme.primary,
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(style.subtleBorderColor),
        )

        when {
            showSource -> MermaidSourceBody(spec = spec, style = style)
            !canRender -> MermaidSummaryBody(
                spec = spec,
                style = style,
                isStreamingOpen = isStreamingOpen,
                kindLabel = kindLabel,
            )
            renderState is MermaidInlineRenderState.Failed -> MermaidFailedBody(
                detail = (renderState as MermaidInlineRenderState.Failed).message,
                style = style,
                onViewSource = { showSource = true },
            )
            else -> {
                val targetHeight = when (val state = renderState) {
                    is MermaidInlineRenderState.Rendered -> state.heightDp.dp
                    else -> MERMAID_INLINE_MIN_HEIGHT_DP.dp
                }
                // AndroidView 会绘制在 Compose 兄弟节点之上，因此状态文案与全屏按钮都放在 WebView 外。
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (renderState is MermaidInlineRenderState.Rendering) {
                        Text(
                            text = stringResource(R.string.rich_mermaid_rendering),
                            style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.5.sp),
                            color = style.secondaryColor,
                            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 2.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(targetHeight),
                    ) {
                        MermaidInlineWebView(
                            code = spec.code,
                            isDark = style.isDark,
                            backgroundColor = style.codeBackground,
                            onRenderStateChange = { renderState = it },
                        )
                    }
                    if (renderState is MermaidInlineRenderState.Rendered) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 10.dp, top = 2.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.rich_mermaid_summary, kindLabel, spec.nodeCountHint),
                                style = MiuixTheme.textStyles.footnote2.copy(fontSize = 11.5.sp),
                                color = style.secondaryColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MiuixTheme.colorScheme.primary.copy(alpha = if (style.isDark) 0.16f else 0.10f))
                                    .border(
                                        width = 0.5.dp,
                                        color = MiuixTheme.colorScheme.primary.copy(alpha = 0.28f),
                                        shape = CircleShape,
                                    )
                                    .clickable { showFullscreen = true }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenInFull,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                    tint = MiuixTheme.colorScheme.primary,
                                )
                                Text(
                                    text = stringResource(R.string.rich_mermaid_open_fullscreen),
                                    style = MiuixTheme.textStyles.footnote2.copy(
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }
                    } else if (renderState is MermaidInlineRenderState.Rendering) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
    }

    if (showFullscreen) {
        MermaidFullscreenDialog(
            spec = spec,
            isDark = style.isDark,
            onDismiss = { showFullscreen = false },
        )
    }
}

@Composable
private fun MermaidSourceBody(
    spec: MermaidBlockSpec,
    style: MarkdownStyle,
) {
    val codePalette = rememberCodeHighlightPalette(style.isDark)
    val highlighted = remember(spec.code, codePalette) {
        CodeSyntaxHighlighter.highlight(spec.code, "mermaid", codePalette)
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Text(
            text = highlighted,
            style = style.code,
            softWrap = false,
        )
    }
}

@Composable
private fun MermaidSummaryBody(
    spec: MermaidBlockSpec,
    style: MarkdownStyle,
    isStreamingOpen: Boolean,
    kindLabel: String,
) {
    val previewRows = remember(spec.code) {
        spec.code.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("%%") }
            .take(4)
            .toList()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = if (isStreamingOpen) {
                stringResource(R.string.rich_mermaid_streaming)
            } else {
                stringResource(R.string.rich_mermaid_summary, kindLabel, spec.nodeCountHint)
            },
            style = MiuixTheme.textStyles.footnote1.copy(fontSize = 12.5.sp),
            color = style.secondaryColor,
        )
        if (previewRows.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(style.quoteBackground)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                previewRows.forEach { line ->
                    Text(
                        text = line,
                        style = style.code.copy(fontSize = 11.5.sp, lineHeight = 17.sp),
                        color = style.secondaryColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MermaidFailedBody(
    detail: String,
    style: MarkdownStyle,
    onViewSource: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Warning,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = MiuixTheme.colorScheme.error,
            )
            Text(
                text = stringResource(R.string.rich_mermaid_render_failed),
                style = MiuixTheme.textStyles.footnote1.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = style.strongColor,
            )
        }
        val safeDetail = detail.trim()
        if (safeDetail.isNotEmpty()) {
            Text(
                text = safeDetail,
                style = style.code.copy(fontSize = 11.5.sp, lineHeight = 17.sp),
                color = style.secondaryColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.primary.copy(alpha = if (style.isDark) 0.16f else 0.10f))
                .border(
                    width = 0.5.dp,
                    color = MiuixTheme.colorScheme.primary.copy(alpha = 0.28f),
                    shape = CircleShape,
                )
                .clickable(onClick = onViewSource)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Code,
                contentDescription = null,
                modifier = Modifier.size(12.dp),
                tint = MiuixTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.rich_mermaid_view_source),
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                ),
                color = MiuixTheme.colorScheme.primary,
            )
        }
    }
}
