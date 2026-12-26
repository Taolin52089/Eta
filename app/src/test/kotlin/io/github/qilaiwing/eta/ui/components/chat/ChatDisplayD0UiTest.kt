package io.github.qilaiwing.eta.ui.components.chat

import android.app.Application
import android.content.Context
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.coui.EtaTheme
import io.github.qilaiwing.eta.ui.coui.LocalEtaColors
import io.github.qilaiwing.eta.ui.markdown.LocalMarkdownForceLightPalette
import io.github.qilaiwing.eta.ui.markdown.MarkdownStyle
import io.github.qilaiwing.eta.ui.markdown.MarkdownTone
import io.github.qilaiwing.eta.ui.markdown.rememberMarkdownStyle
import io.github.qilaiwing.eta.ui.screens.settings.AppearanceSettingsScreen
import io.github.qilaiwing.eta.ui.model.AgentMessageUi
import io.github.qilaiwing.eta.ui.model.MessageSourceUi
import io.github.qilaiwing.eta.ui.model.SystemNoticeCode
import io.github.qilaiwing.eta.ui.model.SystemNoticeMessageUi
import io.github.qilaiwing.eta.ui.model.ThinkingMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi
import io.github.qilaiwing.eta.ui.model.ToolSummaryMessageUi
import io.github.qilaiwing.eta.ui.model.UserMessageUi
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36], qualifiers = "en-rUS")
@LooperMode(LooperMode.Mode.PAUSED)
class ChatDisplayD0UiTest {
    private companion object {
        const val TestRootTestTag = "chat-display-test-root"
    }
    private fun shortAnswer() = AgentMessageUi(
        id = "answer-short",
        content = "Hi",
        renderMarkdown = false,
    )

    private fun longAnswer() = AgentMessageUi(
        id = "answer-long",
        content = "Long reply ".repeat(80).trim(),
        renderMarkdown = false,
    )

    @Test
    fun assistantBubbleShrinksForShortReplyAndCapsLongReply() {
        val shortFixture = mountFixture {
            AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                ChatMessageItem(
                    message = shortAnswer(),
                    onSuggestionClick = {},
                    onRunTraceClick = {},
                    onOpenBrowser = {},
                    showBrowserShortcut = false,
                    showCopyAction = false,
                )
            }
        }
        shortFixture.use {
            val root = requireNotNull(it.findTagged(TestRootTestTag))
            val bubble = requireNotNull(it.findTagged(AssistantBubbleTestTag))
            val content = requireNotNull(it.findTagged(AssistantBubbleContentTestTag))
            val bubbleWidthDp = bubble.size.width / it.density
            val contentWidthDp = content.size.width / it.density
            assertTrue("short bubble should shrink, width=$bubbleWidthDp", bubbleWidthDp < 180f)
            assertTrue("content should shrink, width=$contentWidthDp", contentWidthDp < 150f)
            val leftDp = (bubble.boundsInRoot.left - root.boundsInRoot.left) / it.density
            assertTrue("bubble should be left aligned, left=$leftDp", leftDp in 15f..25f)
        }

        val longFixture = mountFixture {
            AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                ChatMessageItem(
                    message = longAnswer(),
                    onSuggestionClick = {},
                    onRunTraceClick = {},
                    onOpenBrowser = {},
                    showBrowserShortcut = false,
                    showCopyAction = false,
                )
            }
        }
        longFixture.use {
            val root = requireNotNull(it.findTagged(TestRootTestTag))
            val bubble = requireNotNull(it.findTagged(AssistantBubbleTestTag))
            val widthDp = bubble.size.width / it.density
            // 360dp 容器减去左右各 20dp 后可用 320dp；92% = 294.4dp，小于 316dp 上限。
            assertTrue("long bubble width=$widthDp should cap at 92% available", widthDp in 280f..296f)
            assertTrue(
                "bubble must stay inside the container: bubbleRight=${bubble.boundsInRoot.right}, rootRight=${root.boundsInRoot.right}",
                bubble.boundsInRoot.right <= root.boundsInRoot.right + 0.5f,
            )
        }
    }

    @Test
    fun assistantBubbleKeepsSourcesAndActionsOutsideAndRestoresFullWidthWhenDisabled() {
        var appearance by mutableStateOf(
            AppearanceSettings(
                themeMode = AppearanceThemeMode.LIGHT,
                showAssistantBubble = true,
            ),
        )
        val message = AgentMessageUi(
            id = "answer-actions",
            content = "Short answer",
            renderMarkdown = false,
            sources = listOf(MessageSourceUi(url = "https://example.com", title = "Example")),
        )
        val fixture = mountFixture {
            AgentAppTheme(appearance = appearance) {
                ChatMessageItem(
                    message = message,
                    onSuggestionClick = {},
                    onRunTraceClick = {},
                    onOpenBrowser = {},
                    showBrowserShortcut = false,
                    showCopyAction = true,
                    showMessageActions = false,
                )
            }
        }
        fixture.use {
            val context = fixture.context
            val bubble = requireNotNull(it.findTagged(AssistantBubbleTestTag))
            val copy = requireNotNull(it.findByContentDescription(context.getString(R.string.copy_answer)))
            val sourceText = context.getString(R.string.chat_sources_pill, 1)
            val source = requireNotNull(it.findByText(sourceText))
            assertTrue(
                "copy action must stay below bubble: copy=${copy.boundsInRoot.top}, bubbleBottom=${bubble.boundsInRoot.bottom}",
                copy.boundsInRoot.top >= bubble.boundsInRoot.bottom - 1f,
            )
            assertTrue(
                "sources must stay below bubble: source=${source.boundsInRoot.top}, bubbleBottom=${bubble.boundsInRoot.bottom}",
                source.boundsInRoot.top >= bubble.boundsInRoot.bottom - 1f,
            )

            appearance = appearance.copy(showAssistantBubble = false)
            it.pumpFrames()
            assertNull("bubble must disappear immediately", it.findTagged(AssistantBubbleTestTag))
            val content = requireNotNull(it.findTagged(AssistantBubbleContentTestTag))
            val contentWidthDp = content.size.width / it.density
            assertTrue("disabled bubble restores full width, width=$contentWidthDp", contentWidthDp >= 300f)
            assertTrue(it.texts().contains("Short answer"))
        }
    }

    @Test
    fun assistantBubbleOverlayStaysCompactAndContainsMarkdownCode() {
        val overlayFixture = mountFixture(width = 300.dp) {
            AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                ChatMessageItem(
                    message = longAnswer(),
                    onSuggestionClick = {},
                    onRunTraceClick = {},
                    onOpenBrowser = {},
                    showBrowserShortcut = false,
                    showCopyAction = false,
                    assistantOverlay = true,
                )
            }
        }
        overlayFixture.use {
            val root = requireNotNull(it.findTagged(TestRootTestTag))
            val bubble = requireNotNull(it.findTagged(AssistantBubbleTestTag))
            val widthDp = bubble.size.width / it.density
            assertTrue("overlay bubble must stay within 248dp cap and available width, width=$widthDp", widthDp <= 248.5f)
            assertTrue(
                "overlay bubble must not overflow: bubbleRight=${bubble.boundsInRoot.right}, rootRight=${root.boundsInRoot.right}",
                bubble.boundsInRoot.right <= root.boundsInRoot.right + 0.5f,
            )
        }

        val markdownFixture = mountFixture {
            AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                ChatMessageItem(
                    message = AgentMessageUi(
                        id = "markdown-code",
                        content = "Title\n\n```kotlin\nval x = 1 // " + "longtoken".repeat(30) + "\n```",
                        renderMarkdown = true,
                    ),
                    onSuggestionClick = {},
                    onRunTraceClick = {},
                    onOpenBrowser = {},
                    showBrowserShortcut = false,
                    showCopyAction = false,
                )
            }
        }
        markdownFixture.use {
            it.pumpUntil { fixture -> fixture.texts().any { text -> text.contains("Title") } }
            val root = requireNotNull(it.findTagged(TestRootTestTag))
            val bubble = requireNotNull(it.findTagged(AssistantBubbleTestTag))
            val content = requireNotNull(it.findTagged(AssistantBubbleContentTestTag))
            val bubbleWidthDp = bubble.size.width / it.density
            assertTrue("markdown bubble width=$bubbleWidthDp must stay capped", bubbleWidthDp <= 296f)
            assertTrue(
                "markdown content must not overflow bubble: contentRight=${content.boundsInRoot.right}, bubbleRight=${bubble.boundsInRoot.right}",
                content.boundsInRoot.right <= bubble.boundsInRoot.right + 1f,
            )
            assertTrue(
                "bubble must not overflow container: bubbleRight=${bubble.boundsInRoot.right}, rootRight=${root.boundsInRoot.right}",
                bubble.boundsInRoot.right <= root.boundsInRoot.right + 0.5f,
            )
        }
    }

    @Test
    fun userBubblePaletteFollowsThemePrimaryAndOnPrimary() {
        var appearance by mutableStateOf(AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT))
        var capturedPalette: ChatBubblePalette? = null
        var capturedPrimary = Color.Unspecified
        var capturedOnPrimary = Color.Unspecified
        val fixture = mountFixture {
            AgentAppTheme(appearance = appearance) {
                val colors = EtaTheme.colors
                capturedPalette = userBubblePalette(colors)
                capturedPrimary = colors.primary
                capturedOnPrimary = colors.onPrimary
                ChatMessageItem(
                    message = UserMessageUi(id = "user-1", content = "hello"),
                    onSuggestionClick = {},
                    onRunTraceClick = {},
                    onOpenBrowser = {},
                    showBrowserShortcut = false,
                )
            }
        }
        fixture.use {
            assertNotNull(it.findTagged(UserBubbleTestTag))
            val lightPalette = requireNotNull(capturedPalette)
            assertEquals(capturedPrimary, lightPalette.container)
            assertEquals(capturedOnPrimary, lightPalette.content)
            assertTrue(lightPalette.container != Color.Unspecified)

            appearance = appearance.copy(themeMode = AppearanceThemeMode.DARK)
            it.pumpFrames()
            val darkPalette = requireNotNull(capturedPalette)
            assertEquals(capturedPrimary, darkPalette.container)
            assertEquals(capturedOnPrimary, darkPalette.content)
            assertTrue("dark theme should resolve theme colors", darkPalette.container != Color.Unspecified)
        }
    }

    @Test
    fun systemNoticeUsesWeakBubbleAndCompactionMarkerStaysUnwrapped() {
        val fixture = mountFixture {
            AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.DARK)) {
                androidx.compose.foundation.layout.Column {
                    ChatMessageItem(
                        message = SystemNoticeMessageUi(id = "stopped-1", code = SystemNoticeCode.Stopped),
                        onSuggestionClick = {},
                        onRunTraceClick = {},
                        onOpenBrowser = {},
                        showBrowserShortcut = false,
                        showCopyAction = false,
                    )
                    ChatMessageItem(
                        message = SystemNoticeMessageUi(
                            id = "compact-1",
                            code = SystemNoticeCode.ContextCompaction,
                        ),
                        onSuggestionClick = {},
                        onRunTraceClick = {},
                        onOpenBrowser = {},
                        showBrowserShortcut = false,
                        showCopyAction = false,
                    )
                }
            }
        }
        fixture.use {
            val bubbles = it.allTagged(AssistantBubbleTestTag)
            assertEquals("only the system notice gets a bubble; compaction marker stays centered", 1, bubbles.size)
            assertTrue(it.texts().any { text -> text.contains("Stopped") || text.contains("stopped", ignoreCase = true) })
            val weak = assistantBubblePalette(isSystemNotice = true)
            assertEquals(AssistantBubbleWeakInk, weak.content)
            assertEquals(AssistantBubbleWeakWhite, weak.container)
            assertTrue("weak white bubble ink must remain dark", weak.content.luminance() < 0.5f)
            assertTrue("weak white bubble must remain light", weak.container.luminance() > 0.7f)
        }
    }

    @Test
    fun whiteAssistantBubbleForcesReadableLightMarkdownPaletteInDarkTheme() {
        var capturedStyle: MarkdownStyle? = null
        var capturedPalette: ChatBubblePalette? = null
        var capturedBubblePrimary = Color.Unspecified
        var capturedBubbleSurface = Color.Unspecified
        val fixture = mountFixture {
            AgentAppTheme(
                appearance = AppearanceSettings(
                    themeMode = AppearanceThemeMode.DARK,
                    monetEnabled = true,
                ),
            ) {
                CompositionLocalProvider(LocalMarkdownForceLightPalette provides true) {
                    CompositionLocalProvider(LocalEtaColors provides assistantBubbleLightColors(EtaTheme.colors)) {
                        capturedStyle = rememberMarkdownStyle(MarkdownTone.Answer)
                        capturedPalette = assistantBubblePalette()
                        capturedBubblePrimary = EtaTheme.colors.primary
                        capturedBubbleSurface = EtaTheme.colors.surface
                    }
                }
            }
        }
        fixture.use {
            val style = requireNotNull(capturedStyle)
            val palette = requireNotNull(capturedPalette)
            assertEquals(Color.White, palette.container)
            assertTrue("white bubble ink must be dark in dark theme", palette.content.luminance() < 0.2f)
            assertTrue("white bubble controlled primary must stay dark", capturedBubblePrimary.luminance() < 0.4f)
            assertEquals(Color.White, capturedBubbleSurface)
            assertFalse("forced light palette must not report dark", style.isDark)
            assertTrue("markdown body must be dark on white", style.textColor.luminance() < 0.2f)
            assertTrue("markdown headings must be dark on white", style.strongColor.luminance() < 0.2f)
            assertTrue("markdown quote must be dark on white", style.quoteTextColor.luminance() < 0.3f)
            assertTrue("markdown code surface must be light", style.codeBackground.luminance() > 0.7f)
            assertTrue("markdown code ink must be dark", style.code.color.luminance() < 0.2f)
            assertTrue("markdown link must be readable on white", style.inline.linkColor.luminance() < 0.4f)
            assertTrue("markdown inline code background must be subtle", style.inline.codeBackground.alpha < 0.2f)
        }
    }

    @Test
    fun placeholderBubbleMatchesOneLineTextBubbleSizeInMainAndOverlay() {
        val referenceMessage = AgentMessageUi(
            id = "reference-line",
            content = AssistantBubblePlaceholderReferenceText,
            renderMarkdown = false,
        )
        val placeholderMessages = listOf(
            UserMessageUi(id = "user-1", content = "question"),
            ThinkingMessageUi(id = "think-1", content = "SECRET_THINKING", isStreaming = true),
            ToolActivityMessageUi(
                id = "tool-1",
                toolName = "run_command",
                status = ToolActivityStatusUi.Running,
                argumentsSummary = "SECRET_TOOL_ARGS",
            ),
        )

        val placeholderFixture = mountFixture {
            AgentAppTheme(
                appearance = AppearanceSettings(
                    themeMode = AppearanceThemeMode.LIGHT,
                    showThinkingProcess = false,
                    showAssistantBubble = true,
                ),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AgentConversationMessages(
                        visibleMessages = placeholderMessages,
                        scrollState = rememberLazyListState(),
                        isStreaming = true,
                        bottomInset = 0.dp,
                        keepBottomAnchored = true,
                        onBottomAnchorChanged = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        placeholderFixture.use { placeholder ->
            val referenceFixture = mountFixture {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    ChatMessageItem(
                        message = referenceMessage,
                        onSuggestionClick = {},
                        onRunTraceClick = {},
                        onOpenBrowser = {},
                        showBrowserShortcut = false,
                        showCopyAction = false,
                    )
                }
            }
            referenceFixture.use { reference ->
                val placeholderBubble = requireNotNull(placeholder.findTagged(AssistantBubbleTestTag))
                val placeholderContent = requireNotNull(placeholder.findTagged(AssistantBubbleContentTestTag))
                val referenceBubble = requireNotNull(reference.findTagged(AssistantBubbleTestTag))
                val referenceContent = requireNotNull(reference.findTagged(AssistantBubbleContentTestTag))
                assertEquals(placeholder.density, reference.density)
                assertTrue(
                    "placeholder content width must use the fixed one-line token: " +
                        "${placeholderContent.size.width / placeholder.density}",
                    kotlin.math.abs(
                        placeholderContent.size.width / placeholder.density - AssistantBubblePlaceholderContentWidth.value,
                    ) <= 1f,
                )
                assertTrue(
                    "placeholder bubble width must equal content token plus bubble padding: " +
                        "${placeholderBubble.size.width / placeholder.density}",
                    kotlin.math.abs(
                        placeholderBubble.size.width / placeholder.density -
                            (AssistantBubblePlaceholderContentWidth.value + 2f * chatBubbleHorizontalPadding(false).value),
                    ) <= 1.5f,
                )
                assertTrue(
                    "placeholder bubble height must match one-line text bubble: " +
                        "${placeholderBubble.size.height / placeholder.density} vs ${referenceBubble.size.height / reference.density}",
                    kotlin.math.abs(placeholderBubble.size.height - referenceBubble.size.height) <= 2,
                )
                assertTrue(
                    "placeholder content height must match one-line text content",
                    kotlin.math.abs(placeholderContent.size.height - referenceContent.size.height) <= 2,
                )
                assertTrue("placeholder bubble must not be a tiny capsule", placeholderBubble.size.width / placeholder.density > 100f)
                assertTrue(placeholder.texts().none { text -> text.contains(AssistantBubblePlaceholderReferenceText) })
                assertTrue(placeholder.texts().none { text -> text.contains("SECRET_THINKING") || text.contains("SECRET_TOOL_ARGS") })
                val dots = (0 until 3).map { index -> placeholder.findTagged(AITypingDotTestTagPrefix + index) }
                assertTrue(dots.all { dot -> dot != null })
                val bubbleWidthBefore = placeholderBubble.size.width
                val bubbleHeightBefore = placeholderBubble.size.height
                placeholder.pumpFrames()
                placeholder.pumpFrames()
                val bubbleAfter = requireNotNull(placeholder.findTagged(AssistantBubbleTestTag))
                assertEquals("dot bounce must not change bubble width", bubbleWidthBefore, bubbleAfter.size.width)
                assertEquals("dot bounce must not change bubble height", bubbleHeightBefore, bubbleAfter.size.height)
            }
        }

        val overlayPlaceholderFixture = mountFixture(width = 300.dp) {
            AgentAppTheme(
                appearance = AppearanceSettings(
                    themeMode = AppearanceThemeMode.DARK,
                    showThinkingProcess = false,
                    showAssistantBubble = true,
                ),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AgentConversationMessages(
                        visibleMessages = placeholderMessages,
                        scrollState = rememberLazyListState(),
                        isStreaming = true,
                        bottomInset = 0.dp,
                        keepBottomAnchored = true,
                        onBottomAnchorChanged = {},
                        assistantOverlay = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        overlayPlaceholderFixture.use { placeholder ->
            val referenceFixture = mountFixture(width = 300.dp) {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.DARK)) {
                    ChatMessageItem(
                        message = referenceMessage,
                        onSuggestionClick = {},
                        onRunTraceClick = {},
                        onOpenBrowser = {},
                        showBrowserShortcut = false,
                        showCopyAction = false,
                        assistantOverlay = true,
                    )
                }
            }
            referenceFixture.use { reference ->
                val placeholderBubble = requireNotNull(placeholder.findTagged(AssistantBubbleTestTag))
                val placeholderContent = requireNotNull(placeholder.findTagged(AssistantBubbleContentTestTag))
                val referenceBubble = requireNotNull(reference.findTagged(AssistantBubbleTestTag))
                assertTrue(
                    "overlay placeholder content width must use the same fixed one-line token",
                    kotlin.math.abs(
                        placeholderContent.size.width / placeholder.density - AssistantBubblePlaceholderContentWidth.value,
                    ) <= 1f,
                )
                assertTrue(
                    "overlay placeholder bubble width must equal content token plus overlay padding: " +
                        "${placeholderBubble.size.width / placeholder.density}",
                    kotlin.math.abs(
                        placeholderBubble.size.width / placeholder.density -
                            (AssistantBubblePlaceholderContentWidth.value + 2f * chatBubbleHorizontalPadding(true).value),
                    ) <= 1.5f,
                )
                assertTrue(
                    "overlay placeholder bubble height must match one-line text bubble",
                    kotlin.math.abs(placeholderBubble.size.height - referenceBubble.size.height) <= 2,
                )
                assertTrue(
                    "overlay placeholder bubble must stay compact",
                    placeholderBubble.size.width / placeholder.density <= 248.5f,
                )
            }
        }
    }

    @Test
    fun thinkingOffHidesThinkingAndToolsAndShowsBouncingDotsInsideBubble() {
        var appearance by mutableStateOf(
            AppearanceSettings(
                themeMode = AppearanceThemeMode.LIGHT,
                showThinkingProcess = false,
                showAssistantBubble = true,
            ),
        )
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "hello"),
            ThinkingMessageUi(id = "think-1", content = "SECRET_THINKING", isStreaming = true),
            ToolActivityMessageUi(
                id = "tool-1",
                toolName = "run_command",
                status = ToolActivityStatusUi.Running,
                argumentsSummary = "SECRET_TOOL_ARGS",
            ),
            ToolSummaryMessageUi(id = "summary-1", tools = listOf("read_file")),
        )
        val fixture = mountFixture {
            AgentAppTheme(appearance = appearance) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AgentConversationMessages(
                        visibleMessages = messages,
                        scrollState = rememberLazyListState(),
                        isStreaming = true,
                        bottomInset = 0.dp,
                        keepBottomAnchored = true,
                        onBottomAnchorChanged = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        fixture.use {
            val context = fixture.context
            val texts = it.texts()
            assertTrue(texts.contains("hello"))
            assertFalse(texts.any { text -> text.contains("SECRET_THINKING") })
            assertFalse(texts.any { text -> text.contains("SECRET_TOOL_ARGS") })
            assertFalse(texts.any { text -> text.contains("run_command") || text.contains("read_file") })
            assertFalse(texts.contains(context.getString(R.string.work_analyzing)))
            assertNull(it.findTagged(AgentWorkProcessTestTag))

            val bubble = requireNotNull(it.findTagged(AssistantBubbleTestTag))
            val indicator = requireNotNull(it.findTagged(AITypingIndicatorTestTag))
            val dots = (0 until 3).map { index -> it.findTagged(AITypingDotTestTagPrefix + index) }
            assertTrue(dots.all { dot -> dot != null })
            assertTrue(
                "indicator must be inside bubble: indicator=${indicator.boundsInRoot}, bubble=${bubble.boundsInRoot}",
                indicator.boundsInRoot.left >= bubble.boundsInRoot.left &&
                    indicator.boundsInRoot.right <= bubble.boundsInRoot.right &&
                    indicator.boundsInRoot.top >= bubble.boundsInRoot.top &&
                    indicator.boundsInRoot.bottom <= bubble.boundsInRoot.bottom,
            )

            appearance = appearance.copy(showAssistantBubble = false)
            it.pumpFrames()
            assertNull(it.findTagged(AssistantBubbleTestTag))
            assertNotNull(it.findTagged(AITypingIndicatorTestTag))
            val offContent = requireNotNull(it.findTagged(AssistantBubbleContentTestTag))
            assertTrue(
                "bubble-off placeholder keeps full-width one-line content area: width=${offContent.size.width / it.density}",
                offContent.size.width / it.density >= 300f,
            )
            assertTrue(
                "bubble-off placeholder keeps one-line height: height=${offContent.size.height / it.density}",
                offContent.size.height / it.density >= 20f,
            )
            assertFalse(it.texts().any { text -> text.contains("SECRET_THINKING") })
        }
    }

    @Test
    fun streamingTextReplacesPlaceholderAndHidesToolsWhenThinkingOff() {
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "hello"),
            ToolActivityMessageUi(
                id = "tool-1",
                toolName = "run_command",
                status = ToolActivityStatusUi.Running,
                argumentsSummary = "SECRET_TOOL_ARGS",
            ),
            AgentMessageUi(id = "answer-1", content = "Partial reply", isStreaming = true, renderMarkdown = false),
        )
        val fixture = mountFixture {
            AgentAppTheme(
                appearance = AppearanceSettings(
                    themeMode = AppearanceThemeMode.LIGHT,
                    showThinkingProcess = false,
                    showAssistantBubble = true,
                ),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AgentConversationMessages(
                        visibleMessages = messages,
                        scrollState = rememberLazyListState(),
                        isStreaming = true,
                        bottomInset = 0.dp,
                        keepBottomAnchored = true,
                        onBottomAnchorChanged = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        fixture.use {
            assertNull(it.findTagged(AITypingIndicatorTestTag))
            assertTrue(it.texts().contains("Partial reply"))
            assertFalse(it.texts().any { text -> text.contains("SECRET_TOOL_ARGS") })
            val bubble = requireNotNull(it.findTagged(AssistantBubbleTestTag))
            val content = requireNotNull(it.findTagged(AssistantBubbleContentTestTag))
            assertTrue(content.boundsInRoot.right <= bubble.boundsInRoot.right + 1f)
        }
    }

    @Test
    fun thinkingToggleImmediatelyFiltersAndRestoresHistoricalWorkProcess() {
        var appearance by mutableStateOf(
            AppearanceSettings(
                themeMode = AppearanceThemeMode.LIGHT,
                showThinkingProcess = true,
                showAssistantBubble = true,
            ),
        )
        val messages = listOf(
            UserMessageUi(id = "user-1", content = "question"),
            ThinkingMessageUi(id = "think-1", content = "SECRET_THINKING", isStreaming = false),
            ToolActivityMessageUi(
                id = "tool-1",
                toolName = "run_command",
                status = ToolActivityStatusUi.Success,
                argumentsSummary = "SECRET_TOOL_ARGS",
            ),
            AgentMessageUi(id = "answer-1", content = "Final answer", renderMarkdown = false),
        )
        val fixture = mountFixture {
            AgentAppTheme(appearance = appearance) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AgentConversationMessages(
                        visibleMessages = messages,
                        scrollState = rememberLazyListState(),
                        isStreaming = false,
                        bottomInset = 0.dp,
                        keepBottomAnchored = true,
                        onBottomAnchorChanged = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        fixture.use {
            assertNotNull(it.findTagged(AgentWorkProcessTestTag))
            assertTrue(it.texts().contains("Final answer"))
            assertNull(it.findTagged(AITypingIndicatorTestTag))
            assertNotNull(it.findTagged(AssistantBubbleTestTag))

            appearance = appearance.copy(showThinkingProcess = false)
            it.pumpFrames()
            assertNull("work process must disappear without leaving an empty card", it.findTagged(AgentWorkProcessTestTag))
            val filteredTexts = it.texts()
            assertTrue(filteredTexts.contains("Final answer"))
            assertFalse(filteredTexts.any { text -> text.contains("SECRET_THINKING") })
            assertFalse(filteredTexts.any { text -> text.contains("SECRET_TOOL_ARGS") })
            assertFalse(filteredTexts.any { text -> text.contains("run_command") })
            assertNull(it.findTagged(AITypingIndicatorTestTag))
            assertNotNull(it.findTagged(AssistantBubbleTestTag))

            appearance = appearance.copy(showThinkingProcess = true)
            it.pumpFrames()
            assertNotNull("re-enabling must restore historical work process", it.findTagged(AgentWorkProcessTestTag))
            assertTrue(it.texts().contains("Final answer"))
        }
    }

    @Test
    @Config(application = EtaApp::class, sdk = [36])
    fun appearanceScreenExposesConversationDisplayGroupAndSwitches() {
        val fixture = mountFixture(width = 360.dp, height = 1200.dp) {
            AgentAppTheme(
                appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT),
                provideGlassHost = true,
            ) {
                AppearanceSettingsScreen(onBack = {})
            }
        }
        fixture.use {
            val texts = it.texts()
            val context = fixture.context
            assertTrue(texts.any { text -> text.contains(context.getString(R.string.appearance_group_conversation)) })
            assertTrue(texts.any { text -> text.contains(context.getString(R.string.appearance_assistant_bubble)) })
            assertTrue(texts.any { text -> text.contains(context.getString(R.string.appearance_assistant_bubble_summary)) })
            assertTrue(texts.any { text -> text.contains(context.getString(R.string.appearance_thinking_process)) })
            assertTrue(texts.any { text -> text.contains(context.getString(R.string.appearance_thinking_process_summary)) })
        }
    }

    @Test
    fun pureThinkingStreamingShowsWorkProcessWhenThinkingEnabled() {
        val fixture = mountFixture {
            AgentAppTheme(
                appearance = AppearanceSettings(
                    themeMode = AppearanceThemeMode.LIGHT,
                    showThinkingProcess = true,
                    showAssistantBubble = true,
                ),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AgentConversationMessages(
                        visibleMessages = listOf(
                            UserMessageUi(id = "user-1", content = "question"),
                            ThinkingMessageUi(id = "think-1", content = "SECRET_THINKING", isStreaming = true),
                        ),
                        scrollState = rememberLazyListState(),
                        isStreaming = true,
                        bottomInset = 0.dp,
                        keepBottomAnchored = true,
                        onBottomAnchorChanged = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        fixture.use {
            assertNotNull(it.findTagged(AgentWorkProcessTestTag))
            assertNull(it.findTagged(AITypingIndicatorTestTag))
        }
    }

    private fun mountFixture(
        width: Dp = 360.dp,
        height: Dp = 640.dp,
        content: @Composable () -> Unit,
    ): UiFixture {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val frameClock = BroadcastFrameClock()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        val composeView = ComposeView(activity).apply {
            setParentCompositionContext(recomposer)
            setContent {
                Box(
                    modifier = Modifier
                        .testTag(TestRootTestTag)
                        .requiredWidth(width)
                        .requiredHeight(height),
                ) {
                    content()
                }
            }
        }
        activity.setContentView(composeView)
        val fixture = UiFixture(controller, activity, recomposer, scope, frameClock)
        fixture.pumpFrames()
        return fixture
    }

    private inner class UiFixture(
        private val controller: org.robolectric.android.controller.ActivityController<ComponentActivity>,
        private val activity: ComponentActivity,
        private val recomposer: Recomposer,
        private val scope: CoroutineScope,
        private val frameClock: BroadcastFrameClock,
    ) : AutoCloseable {
        val context: Context get() = activity
        val density: Float get() = activity.resources.displayMetrics.density

        fun pumpFrames() {
            val looper = shadowOf(Looper.getMainLooper())
            repeat(8) {
                Snapshot.sendApplyNotifications()
                looper.idle()
                ShadowLooper.idleMainLooper(16, TimeUnit.MILLISECONDS)
                frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
                measureAndLayoutActivity(activity)
                looper.idle()
            }
        }

        fun pumpUntil(predicate: (UiFixture) -> Boolean) {
            val deadline = System.currentTimeMillis() + 2_000L
            while (System.currentTimeMillis() < deadline) {
                pumpFrames()
                if (predicate(this)) return
                Thread.sleep(16)
            }
            pumpFrames()
        }

        fun nodes(): List<SemanticsNode> = collectSemanticsNodes(activity.window.decorView)

        fun findTagged(tag: String): SemanticsNode? =
            nodes().firstOrNull { node -> node.config.getOrNull(SemanticsProperties.TestTag) == tag }

        fun allTagged(tag: String): List<SemanticsNode> =
            nodes().filter { node -> node.config.getOrNull(SemanticsProperties.TestTag) == tag }

        fun findByText(text: String): SemanticsNode? =
            nodes().firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
            }

        fun findByContentDescription(description: String): SemanticsNode? =
            nodes().firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == description }
            }

        fun texts(): List<String> =
            nodes().flatMap { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            }

        override fun close() {
            recomposer.cancel()
            scope.cancel()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            controller.pause().stop().destroy()
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
        }
    }

    private fun measureAndLayoutActivity(activity: ComponentActivity) {
        val decor = activity.window.decorView
        forceLayoutTree(decor)
        val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        decor.measure(widthSpec, heightSpec)
        decor.layout(0, 0, 1080, 2400)
    }

    private fun forceLayoutTree(view: View) {
        view.forceLayout()
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) forceLayoutTree(view.getChildAt(index))
        }
    }

    private fun collectSemanticsNodes(root: View): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun visitView(view: View) {
            if (view is AbstractComposeView) {
                val child = view.getChildAt(0)
                if (child != null) {
                    runCatching {
                        val ownerField = child.javaClass.getMethod("getSemanticsOwner")
                        val semanticsOwner = ownerField.invoke(child)
                        val rootNode = semanticsOwner.javaClass
                            .getMethod("getUnmergedRootSemanticsNode")
                            .invoke(semanticsOwner) as SemanticsNode
                        fun collect(node: SemanticsNode) {
                            result.add(node)
                            node.children.forEach(::collect)
                        }
                        collect(rootNode)
                    }
                }
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) visitView(view.getChildAt(index))
            }
        }
        visitView(root)
        return result
    }
}
