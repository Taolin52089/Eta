package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.qilaiwing.eta.ui.markdown.ANSWER_LINE_HEIGHT_SP
import io.github.qilaiwing.eta.ui.markdown.EditorialLineHeightStyle
import io.github.qilaiwing.eta.ui.markdown.LocalMarkdownForceLightPalette
import io.github.qilaiwing.eta.ui.markdown.MarkdownLightCodeSurface
import io.github.qilaiwing.eta.ui.markdown.MarkdownLightInk
import io.github.qilaiwing.eta.ui.markdown.MarkdownLightLink
import io.github.qilaiwing.eta.ui.coui.EtaColors
import io.github.qilaiwing.eta.ui.coui.EtaText
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.coui.LocalEtaColors

internal const val AssistantBubbleTestTag = "assistant-bubble"
internal const val AssistantBubbleContentTestTag = "assistant-bubble-content"
internal const val UserBubbleTestTag = "user-bubble"
internal const val AITypingIndicatorTestTag = "ai-typing-indicator"
internal const val AITypingDotTestTagPrefix = "ai-typing-dot-"

internal val ChatBubblePhoneMaxWidth = 316.dp
internal val ChatBubbleWideMaxWidth = 520.dp
internal val ChatBubbleOverlayMaxWidth = 248.dp
internal const val ChatBubbleAvailableWidthFraction = 0.92f

// 用户与助手气泡共用圆角比例与内边距 token，但来源侧小收角互为镜像：
// 用户气泡靠右 -> 右下角 4dp；助手气泡靠左 -> 左下角 4dp。
internal data class ChatBubbleCornerTokens(
    val topStart: Dp,
    val topEnd: Dp,
    val bottomEnd: Dp,
    val bottomStart: Dp,
) {
    fun toShape(): RoundedCornerShape = RoundedCornerShape(
        topStart = topStart,
        topEnd = topEnd,
        bottomEnd = bottomEnd,
        bottomStart = bottomStart,
    )
}

internal val UserBubbleCorners = ChatBubbleCornerTokens(
    topStart = 22.dp,
    topEnd = 22.dp,
    bottomEnd = 4.dp,
    bottomStart = 22.dp,
)
internal val OverlayUserBubbleCorners = ChatBubbleCornerTokens(
    topStart = 14.dp,
    topEnd = 14.dp,
    bottomEnd = 4.dp,
    bottomStart = 14.dp,
)
internal val AssistantBubbleCorners = ChatBubbleCornerTokens(
    topStart = 22.dp,
    topEnd = 22.dp,
    bottomEnd = 22.dp,
    bottomStart = 4.dp,
)
internal val OverlayAssistantBubbleCorners = ChatBubbleCornerTokens(
    topStart = 14.dp,
    topEnd = 14.dp,
    bottomEnd = 14.dp,
    bottomStart = 4.dp,
)

internal val UserBubbleShape = UserBubbleCorners.toShape()
internal val OverlayUserBubbleShape = OverlayUserBubbleCorners.toShape()
internal val AssistantBubbleShape = AssistantBubbleCorners.toShape()
internal val OverlayAssistantBubbleShape = OverlayAssistantBubbleCorners.toShape()

internal val ChatBubblePaddingHorizontal = 16.dp
internal val ChatBubblePaddingVertical = 10.5.dp
internal val OverlayChatBubblePaddingHorizontal = 14.dp
internal val OverlayChatBubblePaddingVertical = 9.dp

// 助手气泡固定白色背景与固定深色前景，确保深色/动态取色主题下仍然可读。
internal val AssistantBubbleWhite = Color.White
internal val AssistantBubbleInk = Color(0xFF1B1B1F)
internal val AssistantBubbleDots = Color(0xFF6B7078)
internal val AssistantBubbleWeakWhite = Color(0xFFF3F4F5)
internal val AssistantBubbleWeakInk = Color(0xFF4B4F55)

/** 占位内容与默认一行正文保持一致的单行宽度 token 与不可见高度参考文本。 */
internal val AssistantBubblePlaceholderContentWidth = 112.dp
internal const val AssistantBubblePlaceholderReferenceText = "Eta reply"

internal fun userBubbleShape(assistantOverlay: Boolean): RoundedCornerShape =
    if (assistantOverlay) OverlayUserBubbleShape else UserBubbleShape

internal fun assistantBubbleShape(assistantOverlay: Boolean): RoundedCornerShape =
    if (assistantOverlay) OverlayAssistantBubbleShape else AssistantBubbleShape

internal fun chatBubbleHorizontalPadding(assistantOverlay: Boolean): Dp =
    if (assistantOverlay) OverlayChatBubblePaddingHorizontal else ChatBubblePaddingHorizontal

internal fun chatBubbleVerticalPadding(assistantOverlay: Boolean): Dp =
    if (assistantOverlay) OverlayChatBubblePaddingVertical else ChatBubblePaddingVertical

internal fun chatBubbleTokenMaxWidth(
    assistantOverlay: Boolean,
    wideScreen: Boolean,
): Dp = when {
    assistantOverlay -> ChatBubbleOverlayMaxWidth
    wideScreen -> ChatBubbleWideMaxWidth
    else -> ChatBubblePhoneMaxWidth
}

internal fun chatBubbleMaxWidth(
    availableWidth: Dp,
    assistantOverlay: Boolean,
    wideScreen: Boolean,
): Dp {
    val cap = chatBubbleTokenMaxWidth(assistantOverlay, wideScreen)
    if (availableWidth <= 0.dp) return cap
    return minOf(availableWidth * ChatBubbleAvailableWidthFraction, cap)
}

internal data class ChatBubblePalette(
    val container: Color,
    val content: Color,
)

internal fun assistantBubblePalette(isSystemNotice: Boolean = false): ChatBubblePalette =
    if (isSystemNotice) {
        ChatBubblePalette(container = AssistantBubbleWeakWhite, content = AssistantBubbleWeakInk)
    } else {
        ChatBubblePalette(container = AssistantBubbleWhite, content = AssistantBubbleInk)
    }

internal fun userBubblePalette(colors: EtaColors): ChatBubblePalette = ChatBubblePalette(
    container = colors.primary,
    content = colors.onPrimary,
)

/** 白色气泡内的受控浅色主题色：确保富块、强调色与图标在深色主题下仍可读。 */
internal fun assistantBubbleLightColors(colors: EtaColors): EtaColors = colors.copy(
    primary = MarkdownLightLink,
    onPrimary = Color.White,
    error = Color(0xFFB42318),
    onError = Color.White,
    onSurface = MarkdownLightInk,
    onBackground = MarkdownLightInk,
    surface = Color.White,
    background = Color.White,
    surfaceContainer = MarkdownLightCodeSurface,
    surfaceVariant = MarkdownLightCodeSurface,
    onSurfaceVariantSummary = AssistantBubbleWeakInk,
    onSurfaceVariantActions = AssistantBubbleWeakInk,
    onSurfaceSecondary = AssistantBubbleWeakInk,
    outline = Color(0xFFD0D4DA),
)

@Composable
internal fun assistantBubbleBodyStyle(): TextStyle = EtaTheme.textStyles.body1.copy(
    lineHeight = ANSWER_LINE_HEIGHT_SP.sp,
    lineHeightStyle = EditorialLineHeightStyle,
)

@Composable
internal fun AssistantBubbleSurface(
    assistantOverlay: Boolean,
    isSystemNotice: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val palette = assistantBubblePalette(isSystemNotice)
    val shape = assistantBubbleShape(assistantOverlay)
    Column(
        modifier = modifier
            .testTag(AssistantBubbleTestTag)
            .clip(shape)
            .background(palette.container, shape)
            .padding(
                horizontal = chatBubbleHorizontalPadding(assistantOverlay),
                vertical = chatBubbleVerticalPadding(assistantOverlay),
            ),
    ) {
        CompositionLocalProvider(LocalMarkdownForceLightPalette provides true) {
            CompositionLocalProvider(LocalEtaColors provides assistantBubbleLightColors(EtaTheme.colors)) {
                content()
            }
        }
    }
}

/**
 * 三点占位内容：用透明且从无障碍语义中清除的单行参考文本维持与一行正文相同的宽高，
 * 弹跳点只在自己的固定区域内做位移，不参与测量，因此不会改变气泡尺寸。
 */
@Composable
internal fun AssistantPlaceholderLineContent(
    modifier: Modifier = Modifier,
    dotColor: Color? = AssistantBubbleDots,
) {
    Box(
        modifier = modifier.width(AssistantBubblePlaceholderContentWidth),
        contentAlignment = Alignment.CenterStart,
    ) {
        EtaText(
            text = AssistantBubblePlaceholderReferenceText,
            style = assistantBubbleBodyStyle(),
            color = Color.Transparent,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics { },
        )
        AITypingIndicator(color = dotColor)
    }
}
