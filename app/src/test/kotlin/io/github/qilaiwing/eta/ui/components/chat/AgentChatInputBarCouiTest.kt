package io.github.qilaiwing.eta.ui.components.chat

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.model.AgentFileReference
import io.github.qilaiwing.eta.agent.model.AgentFileReferenceKind
import io.github.qilaiwing.eta.data.datastore.SettingsDataStore
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.data.model.SpeechSettings
import io.github.qilaiwing.eta.data.repository.SpeechSettingsRepository
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.components.LocalRoleplayChat
import io.github.qilaiwing.eta.ui.components.MicGlyphState
import io.github.qilaiwing.eta.ui.components.RoleplayChatUi
import io.github.qilaiwing.eta.ui.components.SpeechDictationGlyphSize
import io.github.qilaiwing.eta.ui.components.SpeechDictationHoldFillSize
import io.github.qilaiwing.eta.ui.components.SpeechDictationHoldHaloMaxSize
import io.github.qilaiwing.eta.ui.components.SpeechDictationPressScale
import io.github.qilaiwing.eta.ui.components.SpeechDictationRecognizingContainerSize
import io.github.qilaiwing.eta.ui.components.SpeechDictationRecognizingRingSize
import io.github.qilaiwing.eta.ui.components.SpeechDictationSlotSize
import io.github.qilaiwing.eta.ui.components.SpeechDictationTapContainerSize
import io.github.qilaiwing.eta.ui.components.speechDictationGlyphState
import io.github.qilaiwing.eta.ui.components.speechDictationGlyphTint
import io.github.qilaiwing.eta.ui.components.speechDictationHoldFillDiameterDp
import io.github.qilaiwing.eta.ui.components.speechDictationHoldHaloOuterDiameterDp
import io.github.qilaiwing.eta.ui.components.speechDictationPressedScale
import io.github.qilaiwing.eta.ui.components.speechDictationTapContainerDiameterDp
import io.github.qilaiwing.eta.ui.coui.ComposeTestHarness
import io.github.qilaiwing.eta.ui.layout.MaxChatContentWidth
import io.github.qilaiwing.eta.ui.model.AgentContextUsageUi
import io.github.qilaiwing.eta.ui.model.PendingFileReferenceUi
import io.github.qilaiwing.eta.ui.model.PendingImageUi
import io.github.qilaiwing.eta.ui.model.QueuedMessageUi
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * 会话底部 COUI MessageInputBar 接入回归：
 * Robolectric 下走纯色回退（不创建 RuntimeShader），覆盖草稿同步、焦点、主操作位语音/发送切换、
 * 上下文用量圆环回归胶囊 trailing 位、发送/停止/长按中断、编辑态、动态占位、附件/队列条与输入法发送语义。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN")
@LooperMode(LooperMode.Mode.PAUSED)
class AgentChatInputBarCouiTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        SettingsDataStore.init(context)
    }

    private fun setSpeechRecognition(enabled: Boolean) {
        runBlocking { SpeechSettingsRepository.save(SpeechSettings(recognitionEnabled = enabled)) }
    }

    @Test
    fun robolectricSelectsPureColorFallbackAndActionBoundsMatchCouiGeometry() {
        assertFalse(etaChatInputUsesCouiMessageInputBar(robolectric = true))
        assertTrue(etaChatInputUsesCouiMessageInputBar(robolectric = false))
        val bounds = computeChatInputPrimaryActionBounds(
            barWidthPx = 400f,
            barHeightPx = 200f,
            remainingNavBottomPx = 0f,
            density = 2f,
        )
        assertEquals(400f - 36f, bounds.right, 0.01f)
        assertEquals(200f - 34f, bounds.bottom, 0.01f)
        assertEquals(96f, bounds.width, 0.01f)
        assertEquals(96f, bounds.height, 0.01f)
        val withNav = computeChatInputPrimaryActionBounds(400f, 200f, 48f, 2f)
        assertEquals(bounds.top - 48f, withNav.top, 0.01f)

        val trailing = computeChatInputTrailingActionBounds(400f, 200f, 0f, 2f)
        assertEquals(400f - 112f, trailing.right, 0.01f)
        assertEquals(bounds.bottom, trailing.bottom, 0.01f)
        assertEquals(96f, trailing.width, 0.01f)
        assertTrue("trailing slot sits to the left of primary slot", trailing.left < bounds.left)

        val leading = computeChatInputLeadingActionBounds(400f, 200f, 0f, 2f)
        assertEquals(44f, leading.left, 0.01f)
        assertEquals(200f - 42f, leading.bottom, 0.01f)
        assertEquals(80f, leading.width, 0.01f)
        assertEquals(80f, leading.height, 0.01f)
    }

    @Test
    fun emptyDraftShowsSpeechThenSwitchesToSendAndBackWhenCleared() = withHarness { harness ->
        setSpeechRecognition(true)
        var input by mutableStateOf("")
        var syncVersion by mutableIntStateOf(0)
        val submitted = mutableListOf<String>()
        harness.setContent {
            AgentChatInputBar(
                input = input,
                inputSyncVersion = syncVersion,
                focusInputOnSync = true,
                isCompacting = false,
                contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                showContextUsage = false,
                isStreaming = false,
                pendingImages = emptyList(),
                pendingFileReferences = emptyList(),
                isEditingMessage = false,
                editHasLaterTurns = false,
                preserveFollowingMessages = false,
                onCompactContext = {},
                canCompactContext = false,
                onSubmit = submitted::add,
                onStop = {},
                onAttachImage = {},
                onRemoveImage = {},
                onAttachFiles = {},
                onAttachFolder = {},
                onAttachFilePath = {},
                onRemoveFileReference = {},
                onCancelMessageEdit = {},
                placeholderOverride = "自定义占位",
            )
        }
        harness.settle()

        assertNotNull("expected COUI-style input field", harness.editableNode())
        assertTrue("placeholder should render when draft is empty", harness.hasText("自定义占位"))
        val speechDesc = context.getString(R.string.speech_dictation)
        val sendDesc = context.getString(R.string.chat_send)
        val speechNode = harness.byDescription(speechDesc)
        assertNotNull("empty draft with recognition enabled shows voice primary", speechNode)
        assertNull("empty draft must not show send", harness.byDescription(sendDesc))
        assertEquals("speech primary must expose a single accessible node", 1, harness.nodes().count { it.description() == speechDesc })
        val density = context.resources.displayMetrics.density
        assertEquals("speech primary hit area fills the 48dp slot", 48f * density, speechNode!!.boundsInRoot.width, 1.5f)
        assertEquals("speech primary hit area fills the 48dp slot", 48f * density, speechNode.boundsInRoot.height, 1.5f)
        val attachNode = harness.byDescription(context.getString(R.string.ui_add_attachment_dba9e8))
        assertNotNull("leading attachment slot remains available", attachNode)
        assertEquals("leading action keeps COUI 40dp slot", 40f * density, attachNode!!.boundsInRoot.width, 1.5f)

        input = "  第一条消息  "
        syncVersion += 1
        harness.settle()
        assertEquals("  第一条消息  ", harness.editableText())
        assertFalse("placeholder hides once draft has text", harness.hasText("自定义占位"))
        assertNull("text draft hides voice primary", harness.byDescription(speechDesc))
        val send = harness.byDescription(sendDesc)!!
        assertNull(harness.disabledOrNull(send))
        assertEquals("send primary hit area fills the 48dp slot", 48f * density, send.boundsInRoot.width, 1.5f)
        assertEquals("send primary hit area fills the 48dp slot", 48f * density, send.boundsInRoot.height, 1.5f)
        harness.click(send)
        harness.settle()
        assertEquals(listOf("  第一条消息  "), submitted)
        assertEquals("", harness.editableText())
        assertTrue(harness.hasText("自定义占位"))
        assertNotNull("clearing draft restores voice primary", harness.byDescription(speechDesc))
        assertNull(harness.byDescription(sendDesc))
    }

    @Test
    fun emptyDraftWithoutRecognitionHidesPrimaryUntilDraftHasText() = withHarness { harness ->
        setSpeechRecognition(false)
        var input by mutableStateOf("")
        var syncVersion by mutableIntStateOf(0)
        val submitted = mutableListOf<String>()
        harness.setContent {
            AgentChatInputBar(
                input = input,
                inputSyncVersion = syncVersion,
                focusInputOnSync = true,
                isCompacting = false,
                contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                showContextUsage = false,
                isStreaming = false,
                pendingImages = emptyList(),
                pendingFileReferences = emptyList(),
                isEditingMessage = false,
                editHasLaterTurns = false,
                preserveFollowingMessages = false,
                onCompactContext = {},
                canCompactContext = false,
                onSubmit = submitted::add,
                onStop = {},
                onAttachImage = {},
                onRemoveImage = {},
                onAttachFiles = {},
                onAttachFolder = {},
                onAttachFilePath = {},
                onRemoveFileReference = {},
                onCancelMessageEdit = {},
                placeholderOverride = "自定义占位",
            )
        }
        harness.settle()

        assertTrue(harness.hasText("自定义占位"))
        assertNull("empty draft with recognition disabled hides send", harness.byDescription(context.getString(R.string.chat_send)))
        assertNull("recognition disabled hides voice primary", harness.byDescription(context.getString(R.string.speech_dictation)))

        input = "有内容了"
        syncVersion += 1
        harness.settle()
        val send = harness.byDescription(context.getString(R.string.chat_send))!!
        assertNull(harness.disabledOrNull(send))
        harness.click(send)
        harness.settle()
        assertEquals(listOf("有内容了"), submitted)
        assertNull("clearing draft hides primary again", harness.byDescription(context.getString(R.string.chat_send)))
        assertTrue(harness.hasText("自定义占位"))
    }

    @Test
    fun externalSyncFocusesInputAndEditingStateRoundTrips() = withHarness { harness ->
        setSpeechRecognition(false)
        var input by mutableStateOf("")
        var syncVersion by mutableIntStateOf(0)
        var editing by mutableStateOf(false)
        var preserveFollowing by mutableStateOf(false)
        var laterTurns by mutableStateOf(false)
        val submitted = mutableListOf<String>()
        var cancelCount = 0
        harness.setContent {
            AgentChatInputBar(
                input = input,
                inputSyncVersion = syncVersion,
                focusInputOnSync = true,
                isCompacting = false,
                contextUsage = AgentContextUsageUi(contextTokens = 1200, contextWindow = 8000),
                showContextUsage = true,
                isStreaming = false,
                pendingImages = emptyList(),
                pendingFileReferences = emptyList(),
                isEditingMessage = editing,
                editHasLaterTurns = laterTurns,
                preserveFollowingMessages = preserveFollowing,
                onCompactContext = {},
                canCompactContext = true,
                onSubmit = submitted::add,
                onStop = {},
                onAttachImage = {},
                onRemoveImage = {},
                onAttachFiles = {},
                onAttachFolder = {},
                onAttachFilePath = {},
                onRemoveFileReference = {},
                onCancelMessageEdit = { cancelCount += 1 },
            )
        }
        harness.settle()

        input = "撤回的草稿"
        syncVersion += 1
        harness.settle()
        assertEquals("撤回的草稿", harness.editableText())
        assertEquals(
            "external sync with non-empty draft must focus the COUI input field",
            true,
            harness.editableNode()?.config?.getOrNull(SemanticsProperties.Focused),
        )

        editing = true
        preserveFollowing = true
        input = "编辑中的消息"
        harness.settle()
        assertEquals("编辑中的消息", harness.editableText())
        assertTrue(harness.hasText(context.getString(R.string.chat_edit_preserve_following)))
        assertNotNull(harness.byDescription(context.getString(R.string.ui_cancel_edit_c698df)))
        assertNull(harness.byDescription(context.getString(R.string.ui_add_attachment_dba9e8)))
        assertNotNull(
            "editing with preserved following messages uses save description",
            harness.byDescription(context.getString(R.string.chat_save_message)),
        )
        harness.click(harness.byDescription(context.getString(R.string.ui_cancel_edit_c698df))!!)
        harness.settle()
        assertEquals(1, cancelCount)

        preserveFollowing = false
        laterTurns = true
        harness.settle()
        assertTrue(harness.hasText(context.getString(R.string.chat_edit_replace_later)))
        assertNotNull(harness.byDescription(context.getString(R.string.chat_send)))

        val save = harness.byDescription(context.getString(R.string.chat_send))!!
        harness.click(save)
        harness.settle()
        assertEquals(listOf("编辑中的消息"), submitted)
        assertEquals("", harness.editableText())
    }

    @Test
    fun streamingExposesStopTrailingSendPrimaryAndLongPressInterrupt() = withHarness { harness ->
        setSpeechRecognition(false)
        var input by mutableStateOf("继续执行")
        var streaming by mutableStateOf(true)
        var compacting by mutableStateOf(false)
        val submitted = mutableListOf<String>()
        val interrupted = mutableListOf<String>()
        var stops = 0
        harness.setContent {
            AgentChatInputBar(
                input = input,
                isCompacting = compacting,
                contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                showContextUsage = false,
                isStreaming = streaming,
                pendingImages = emptyList(),
                pendingFileReferences = emptyList(),
                isEditingMessage = false,
                editHasLaterTurns = false,
                preserveFollowingMessages = false,
                onCompactContext = {},
                canCompactContext = false,
                onSubmit = submitted::add,
                onInterruptAndSubmit = interrupted::add,
                onStop = { stops += 1 },
                onAttachImage = {},
                onRemoveImage = {},
                onAttachFiles = {},
                onAttachFolder = {},
                onAttachFilePath = {},
                onRemoveFileReference = {},
                onCancelMessageEdit = {},
            )
        }
        harness.settle()

        val stopDesc = context.getString(R.string.chat_stop)
        val sendDesc = context.getString(R.string.chat_send)
        assertNotNull("streaming + draft should show trailing stop", harness.byDescription(stopDesc))
        val send = harness.byDescription(sendDesc)
        assertNotNull("streaming + draft should keep primary send", send)
        assertTrue(
            "streaming send must expose discoverable interrupt-and-send entry",
            harness.hasText(context.getString(R.string.chat_queue_steer_now)),
        )

        // 轻点尾部停止：只停止，不提交草稿。
        harness.click(harness.byDescription(stopDesc)!!)
        harness.settle()
        assertEquals(1, stops)
        assertTrue(submitted.isEmpty())
        assertTrue(interrupted.isEmpty())
        assertEquals("继续执行", harness.editableText())

        // 长按主发送位：中断并提交当前草稿，抬手不得误触切换后的停止按钮。
        val sendNode = harness.byDescription(sendDesc)!!
        val center = sendNode.boundsInRoot.center
        val downTime = SystemClock.uptimeMillis()
        harness.dispatchTouch(MotionEvent.ACTION_DOWN, downTime, center.x, center.y)
        harness.advanceTime(700L)
        harness.dispatchTouch(MotionEvent.ACTION_UP, downTime, center.x, center.y)
        harness.settle()
        assertEquals(listOf("继续执行"), interrupted)
        assertTrue(submitted.isEmpty())
        assertEquals("long press must not leak into stop click", 1, stops)
        assertEquals("", harness.editableText())

        // 流式且无可发送内容：主操作位直接是停止，且不重复出现第二个停止。
        streaming = true
        compacting = false
        harness.settle()
        assertNull(harness.byDescription(sendDesc))
        val stopsAfterClear = harness.nodes().filter { it.description() == stopDesc }
        assertEquals(1, stopsAfterClear.size)
        assertNull("streaming empty draft never shows speech", harness.byDescription(context.getString(R.string.speech_dictation)))
        harness.click(stopsAfterClear.single())
        harness.settle()
        assertEquals(2, stops)
    }

    @Test
    fun placeholderFollowsRoleplayStreamingAndOverride() = withHarness { harness ->
        setSpeechRecognition(false)
        var streaming by mutableStateOf(false)
        var character by mutableStateOf<RoleplayChatUi?>(null)
        harness.setContent {
            CompositionLocalProvider(LocalRoleplayChat provides character) {
                AgentChatInputBar(
                    input = "",
                    isCompacting = false,
                    contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                    showContextUsage = false,
                    isStreaming = streaming,
                    pendingImages = emptyList(),
                    pendingFileReferences = emptyList(),
                    isEditingMessage = false,
                    editHasLaterTurns = false,
                    preserveFollowingMessages = false,
                    onCompactContext = {},
                    canCompactContext = false,
                    onSubmit = {},
                    onStop = {},
                    onAttachImage = {},
                    onRemoveImage = {},
                    onAttachFiles = {},
                    onAttachFolder = {},
                    onAttachFilePath = {},
                    onRemoveFileReference = {},
                    onCancelMessageEdit = {},
                    placeholderOverride = "项目占位",
                )
            }
        }
        harness.settle()
        assertTrue(harness.hasText("项目占位"))

        streaming = true
        harness.settle()
        assertTrue(harness.hasText(context.getString(R.string.chat_eta_working)))

        character = RoleplayChatUi(characterName = "米拉", avatarPath = null, userName = "我")
        harness.settle()
        assertTrue(harness.hasText(context.getString(R.string.chat_character_typing, "米拉")))

        streaming = false
        harness.settle()
        assertTrue(harness.hasText(context.getString(R.string.chat_character_input_hint, "米拉")))
    }

    @Test
    fun pendingStripsQueuedMessagesAndAttachmentActionPreserveCanSend() = withHarness { harness ->
        setSpeechRecognition(false)
        var images by mutableStateOf<List<PendingImageUi>>(emptyList())
        var files by mutableStateOf<List<PendingFileReferenceUi>>(emptyList())
        val queued = listOf(QueuedMessageUi(id = "q1", content = "排队中的消息"))
        val submitted = mutableListOf<String>()
        harness.setContent {
            AgentChatInputBar(
                input = "",
                isCompacting = false,
                contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                showContextUsage = false,
                isStreaming = false,
                pendingImages = images,
                pendingFileReferences = files,
                queuedMessages = queued,
                isEditingMessage = false,
                editHasLaterTurns = false,
                preserveFollowingMessages = false,
                onCompactContext = {},
                canCompactContext = false,
                onSubmit = submitted::add,
                onStop = {},
                onAttachImage = {},
                onRemoveImage = {},
                onAttachFiles = {},
                onAttachFolder = {},
                onAttachFilePath = {},
                onRemoveFileReference = {},
                onCancelMessageEdit = {},
            )
        }
        harness.settle()
        assertNotNull("attachment leading action must remain available", harness.byDescription(context.getString(R.string.ui_add_attachment_dba9e8)))
        assertTrue(harness.hasText("排队中的消息"))
        assertNull(
            "empty draft without attachments hides send",
            harness.byDescription(context.getString(R.string.chat_send)),
        )

        files = listOf(
            PendingFileReferenceUi(
                id = "file-1",
                reference = AgentFileReference(
                    displayName = "notes.txt",
                    absolutePath = "/sdcard/notes.txt",
                    kind = AgentFileReferenceKind.File,
                ),
            ),
        )
        harness.settle()
        assertTrue(harness.hasText("notes.txt"))
        val sendWithFile = harness.byDescription(context.getString(R.string.chat_send))!!
        assertNull("pending file reference must enable send without text", harness.disabledOrNull(sendWithFile))
        harness.click(sendWithFile)
        harness.settle()
        assertEquals(listOf(""), submitted)

        files = emptyList()
        images = listOf(PendingImageUi(id = "img-1", uri = "content://img/1", dataUrl = "data:image/png;base64,AAAA", mimeType = "image/png"))
        harness.settle()
        val sendWithImage = harness.byDescription(context.getString(R.string.chat_send))!!
        assertNull("pending image must enable send without text", harness.disabledOrNull(sendWithImage))
    }

    @Test
    fun pendingAttachmentReplacesSpeechPrimaryWithSend() = withHarness { harness ->
        setSpeechRecognition(true)
        var files by mutableStateOf<List<PendingFileReferenceUi>>(emptyList())
        val speechDesc = context.getString(R.string.speech_dictation)
        val sendDesc = context.getString(R.string.chat_send)
        harness.setContent {
            AgentChatInputBar(
                input = "",
                isCompacting = false,
                contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                showContextUsage = false,
                isStreaming = false,
                pendingImages = emptyList(),
                pendingFileReferences = files,
                isEditingMessage = false,
                editHasLaterTurns = false,
                preserveFollowingMessages = false,
                onCompactContext = {},
                canCompactContext = false,
                onSubmit = {},
                onStop = {},
                onAttachImage = {},
                onRemoveImage = {},
                onAttachFiles = {},
                onAttachFolder = {},
                onAttachFilePath = {},
                onRemoveFileReference = {},
                onCancelMessageEdit = {},
            )
        }
        harness.settle()
        assertNotNull("empty draft shows speech primary", harness.byDescription(speechDesc))
        assertNull(harness.byDescription(sendDesc))

        files = listOf(
            PendingFileReferenceUi(
                id = "file-1",
                reference = AgentFileReference(
                    displayName = "notes.txt",
                    absolutePath = "/sdcard/notes.txt",
                    kind = AgentFileReferenceKind.File,
                ),
            ),
        )
        harness.settle()
        assertNotNull("pending attachment turns primary into send", harness.byDescription(sendDesc))
        assertNull("pending attachment hides speech primary", harness.byDescription(speechDesc))

        files = emptyList()
        harness.settle()
        assertNotNull("removing attachments restores speech primary", harness.byDescription(speechDesc))
        assertNull(harness.byDescription(sendDesc))
    }

    @Test
    fun keyboardExposesSendImeActionAndSubmitsTypedDraft() = withHarness { harness ->
        setSpeechRecognition(false)
        val submitted = mutableListOf<String>()
        harness.setContent {
            AgentChatInputBar(
                input = "",
                isCompacting = false,
                contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                showContextUsage = false,
                isStreaming = false,
                pendingImages = emptyList(),
                pendingFileReferences = emptyList(),
                isEditingMessage = false,
                editHasLaterTurns = false,
                preserveFollowingMessages = false,
                onCompactContext = {},
                canCompactContext = false,
                onSubmit = submitted::add,
                onStop = {},
                onAttachImage = {},
                onRemoveImage = {},
                onAttachFiles = {},
                onAttachFolder = {},
                onAttachFilePath = {},
                onRemoveFileReference = {},
                onCancelMessageEdit = {},
            )
        }
        harness.settle()
        val editable = harness.editableNode()!!
        assertEquals(ImeAction.Send, editable.config.getOrNull(SemanticsProperties.ImeAction))
        val setText = editable.config.getOrNull(SemanticsActions.SetText)?.action
        assertNotNull("input field should expose SetText semantics", setText)
        assertTrue(setText!!.invoke(AnnotatedString("键盘输入")))
        harness.settle()
        assertEquals("键盘输入", harness.editableText())
        val ime = editable.config.getOrNull(SemanticsActions.OnImeAction)?.action
        assertNotNull("COUI input should expose IME send action", ime)
        ime!!.invoke()
        harness.settle()
        assertEquals(listOf("键盘输入"), submitted)
        assertEquals("", harness.editableText())
    }

    @Test
    fun attachmentLeadingActionOpensMenuViaTouchHitTest() {
        setSpeechRecognition(false)
        ComposeTestHarness().use { h ->
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    Box(Modifier.fillMaxSize()) {
                        AgentChatInputBar(
                            input = "",
                            isCompacting = false,
                            contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                            showContextUsage = false,
                            isStreaming = false,
                            pendingImages = emptyList(),
                            pendingFileReferences = emptyList(),
                            isEditingMessage = false,
                            editHasLaterTurns = false,
                            preserveFollowingMessages = false,
                            onCompactContext = {},
                            canCompactContext = false,
                            onSubmit = {},
                            onStop = {},
                            onAttachImage = {},
                            onRemoveImage = {},
                            onAttachFiles = {},
                            onAttachFolder = {},
                            onAttachFilePath = {},
                            onRemoveFileReference = {},
                            onCancelMessageEdit = {},
                        )
                    }
                }
            }
            h.pump()
            val attachDesc = context.getString(R.string.ui_add_attachment_dba9e8)
            val attach = h.allNodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(attachDesc) == true
            }
            assertNotNull("attachment leading action must be rendered", attach)
            val center = attach!!.boundsInRoot.center
            fun findComposeRoot(view: View): View? {
                if (view is AbstractComposeView) return view.getChildAt(0)
                if (view is ViewGroup) {
                    for (index in 0 until view.childCount) findComposeRoot(view.getChildAt(index))?.let { return it }
                }
                return null
            }
            val composeRoot = requireNotNull(findComposeRoot(h.activity.window.decorView)) {
                "Compose root not found in activity window"
            }
            val downTime = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, center.x, center.y, 0)
            val up = MotionEvent.obtain(downTime, downTime + 20, MotionEvent.ACTION_UP, center.x, center.y, 0)
            try {
                composeRoot.dispatchTouchEvent(down)
                h.pump(frames = 1)
                composeRoot.dispatchTouchEvent(up)
                h.pump()
            } finally {
                down.recycle()
                up.recycle()
            }
            val texts = h.allTexts
            assertTrue(
                "touch on COUI leading attachment action must open menu without anchor interception; texts=$texts",
                texts.contains(context.getString(R.string.attachment_image)),
            )
            assertTrue(texts.contains(context.getString(R.string.attachment_file)))
            assertTrue(texts.contains(context.getString(R.string.attachment_folder)))
            assertTrue(texts.contains(context.getString(R.string.attachment_enter_path)))
        }
    }

    @Test
    fun darkThemeBackdropAndSpeechEntryRenderWithoutFloatingRenderer() = withHarness { harness ->
        setSpeechRecognition(true)
        harness.setContent {
            AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.DARK)) {
                val backdrop = rememberCouiBackdrop()
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().couiBackdrop(backdrop).background(Color.Black))
                    Column(
                        modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
                    ) {
                        AgentChatInputBar(
                            input = "",
                            isCompacting = false,
                            contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                            showContextUsage = false,
                            isStreaming = false,
                            pendingImages = emptyList(),
                            pendingFileReferences = emptyList(),
                            isEditingMessage = false,
                            editHasLaterTurns = false,
                            preserveFollowingMessages = false,
                            onCompactContext = {},
                            canCompactContext = false,
                            onSubmit = {},
                            onStop = {},
                            onAttachImage = {},
                            onRemoveImage = {},
                            onAttachFiles = {},
                            onAttachFolder = {},
                            onAttachFilePath = {},
                            onRemoveFileReference = {},
                            onCancelMessageEdit = {},
                            placeholderOverride = "深色占位",
                            backdrop = backdrop,
                        )
                    }
                }
            }
        }
        harness.settle()
        assertTrue(harness.hasText("深色占位"))
        val speech = harness.byDescription(context.getString(R.string.speech_dictation))
        assertNotNull("empty draft voice primary should appear when speech recognition is enabled", speech)
        assertNull("send should stay hidden on empty draft", harness.byDescription(context.getString(R.string.chat_send)))
        val editable = harness.editableNode()!!
        assertTrue("voice primary sits to the right of the text area", speech!!.boundsInRoot.center.x > editable.boundsInRoot.center.x)
    }

    @Test
    fun contextUsageRingLivesInsideCapsuleOpensPopoverAndCompacts() {
        setSpeechRecognition(true)
        ComposeTestHarness().use { h ->
            var showContext by mutableStateOf(true)
            var streaming by mutableStateOf(false)
            var compactCount = 0
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    Box(Modifier.fillMaxSize()) {
                        AgentChatInputBar(
                            input = "",
                            isCompacting = false,
                            contextUsage = AgentContextUsageUi(contextTokens = 1200, contextWindow = 8000),
                            showContextUsage = showContext,
                            isStreaming = streaming,
                            pendingImages = emptyList(),
                            pendingFileReferences = emptyList(),
                            isEditingMessage = false,
                            editHasLaterTurns = false,
                            preserveFollowingMessages = false,
                            onCompactContext = { compactCount += 1 },
                            canCompactContext = true,
                            onSubmit = {},
                            onStop = {},
                            onAttachImage = {},
                            onRemoveImage = {},
                            onAttachFiles = {},
                            onAttachFolder = {},
                            onAttachFilePath = {},
                            onRemoveFileReference = {},
                            onCancelMessageEdit = {},
                        )
                    }
                }
            }
            h.pump()
            h.settle()

            val descriptionPrefix = context.getString(R.string.context_usage_description).substringBefore("%1\$s")
            fun ringNode(): SemanticsNode? = h.allNodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)
                    ?.any { it.startsWith(descriptionPrefix) } == true
            }
            val ring = ringNode()
            assertNotNull("context usage ring should render inside the capsule", ring)
            assertEquals("context usage ring exposes exactly one accessible node", 1, h.allNodes.count { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)
                    ?.any { it.startsWith(descriptionPrefix) } == true
            })
            val speech = h.allNodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)
                    ?.contains(context.getString(R.string.speech_dictation)) == true
            }
            assertNotNull("speech primary should render next to the ring", speech)
            val editable = h.allNodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.EditableText) != null
            }
            assertNotNull(editable)
            val density = context.resources.displayMetrics.density
            assertTrue(
                "context ring must sit left of the primary speech button",
                ring!!.boundsInRoot.center.x < speech!!.boundsInRoot.center.x,
            )
            assertTrue(
                "context ring must not overlap the input text area",
                editable!!.boundsInRoot.right <= ring.boundsInRoot.left + density,
            )
            assertTrue(
                "context ring must stay inside the capsule vertical band",
                ring.boundsInRoot.center.y in editable.boundsInRoot.top..editable.boundsInRoot.bottom,
            )

            assertTrue("ring click should open popover", h.onClick(ring))
            h.pump()
            h.settle()
            val compactLabel = context.getString(R.string.context_compact_action)
            assertTrue("popover should expose compact action; texts=${h.allTexts}", h.allTexts.contains(compactLabel))
            h.clickByText(compactLabel)
            h.pump()
            h.settle()
            assertEquals(1, compactCount)
            assertFalse("popover should close after compact", h.allTexts.contains(compactLabel))

            // 流式期间保留圆环但禁用压缩入口。
            streaming = true
            h.pump()
            h.settle()
            val ringWhileStreaming = ringNode()
            assertNotNull("context ring remains visible while streaming", ringWhileStreaming)
            assertTrue(h.onClick(ringWhileStreaming!!))
            h.pump()
            h.settle()
            assertFalse(
                "compact action should be hidden while streaming",
                h.allTexts.contains(compactLabel),
            )

            streaming = false
            showContext = false
            h.pump()
            h.settle()
            assertNull("ring hides when showContextUsage is false", ringNode())
        }
    }

    @Test
    fun contextUsageRingHidesWhenContextTokensMissing() {
        setSpeechRecognition(false)
        ComposeTestHarness().use { h ->
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    Box(Modifier.fillMaxSize()) {
                        AgentChatInputBar(
                            input = "",
                            isCompacting = false,
                            contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = 8000),
                            showContextUsage = true,
                            isStreaming = false,
                            pendingImages = emptyList(),
                            pendingFileReferences = emptyList(),
                            isEditingMessage = false,
                            editHasLaterTurns = false,
                            preserveFollowingMessages = false,
                            onCompactContext = {},
                            canCompactContext = true,
                            onSubmit = {},
                            onStop = {},
                            onAttachImage = {},
                            onRemoveImage = {},
                            onAttachFiles = {},
                            onAttachFolder = {},
                            onAttachFilePath = {},
                            onRemoveFileReference = {},
                            onCancelMessageEdit = {},
                        )
                    }
                }
            }
            h.pump()
            h.settle()
            val descriptionPrefix = context.getString(R.string.context_usage_description).substringBefore("%1\$s")
            assertNull(
                "ring must hide until contextTokens is measured",
                h.allNodes.firstOrNull { node ->
                    node.config.getOrNull(SemanticsProperties.ContentDescription)
                        ?.any { it.startsWith(descriptionPrefix) } == true
                },
            )
        }
    }

    @Test
    fun streamingWithDraftAndContextUsageKeepsStopSendRingWithoutOverlap() {
        setSpeechRecognition(false)
        ComposeTestHarness().use { h ->
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    Box(Modifier.fillMaxSize()) {
                        AgentChatInputBar(
                            input = "继续执行",
                            isCompacting = false,
                            contextUsage = AgentContextUsageUi(contextTokens = 1200, contextWindow = 8000),
                            showContextUsage = true,
                            isStreaming = true,
                            pendingImages = emptyList(),
                            pendingFileReferences = emptyList(),
                            isEditingMessage = false,
                            editHasLaterTurns = false,
                            preserveFollowingMessages = false,
                            onCompactContext = {},
                            canCompactContext = true,
                            onSubmit = {},
                            onInterruptAndSubmit = {},
                            onStop = {},
                            onAttachImage = {},
                            onRemoveImage = {},
                            onAttachFiles = {},
                            onAttachFolder = {},
                            onAttachFilePath = {},
                            onRemoveFileReference = {},
                            onCancelMessageEdit = {},
                        )
                    }
                }
            }
            h.pump()
            h.settle()

            val descriptionPrefix = context.getString(R.string.context_usage_description).substringBefore("%1\$s")
            fun byDesc(desc: String): SemanticsNode? = h.allNodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(desc) == true
            }
            val ring = h.allNodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)
                    ?.any { it.startsWith(descriptionPrefix) } == true
            }
            val stop = byDesc(context.getString(R.string.chat_stop))
            val send = byDesc(context.getString(R.string.chat_send))
            val editable = h.allNodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.EditableText) != null
            }
            assertNotNull("context ring should render during streaming", ring)
            assertNotNull("streaming + draft keeps stop", stop)
            assertNotNull("streaming + draft keeps send", send)
            assertNotNull(editable)
            assertNull("streaming never shows speech primary", byDesc(context.getString(R.string.speech_dictation)))
            assertTrue(
                "streaming ring must not overlap the input text area",
                editable!!.boundsInRoot.right <= ring!!.boundsInRoot.left + 1f ||
                    editable.boundsInRoot.left >= ring.boundsInRoot.right - 1f,
            )
            assertTrue(
                "stop button must not overlap the input text area",
                editable.boundsInRoot.right <= stop!!.boundsInRoot.left + 1f,
            )
            assertTrue(
                "send button must stay right of stop button",
                stop.boundsInRoot.center.x < send!!.boundsInRoot.center.x,
            )
            assertTrue(
                "streaming interrupt chip stays above the capsule",
                h.allTexts.contains(context.getString(R.string.chat_queue_steer_now)),
            )
            val reasoningPrefix = context.getString(R.string.chat_reasoning_effort).substringBefore("%1\$s")
            assertNull(
                "reasoning effort chip must be removed from the input bar",
                h.allNodes.firstOrNull { node ->
                    node.config.getOrNull(SemanticsProperties.ContentDescription)
                        ?.any { it.startsWith(reasoningPrefix) } == true
                },
            )
        }
    }

    @Test
    fun couiCapsuleGeometryConstantsAndMotionHelpersMatchDefaults() {
        assertEquals(16.dp, ChatInputCapsuleHorizontalMargin)
        assertEquals(28.dp, ChatInputSurfaceTopInset)
        assertEquals(16.dp, ChatInputSurfaceBottomInset)
        assertEquals(50.dp, ChatInputCapsuleMinHeight)
        assertEquals(24.dp, ChatInputCapsuleCornerRadius)
        assertEquals(48.dp, ChatCapsuleActionSize)
        assertEquals(40.dp, ChatInputLeadingActionSize)
        assertEquals(16.dp, ChatInputAboveCapsuleHorizontalPadding)
        assertEquals(8.dp, ChatInputAboveCapsuleGap)
        assertEquals(16.dp, chatInputTextStart(0f))
        assertEquals(46.dp, chatInputTextStart(1f))
        assertEquals(16.dp, chatInputTextEnd(hasTrailingAction = false, hasPrimaryAction = false))
        assertEquals(58.dp, chatInputTextEnd(hasTrailingAction = true, hasPrimaryAction = false))
        assertEquals(58.dp, chatInputTextEnd(hasTrailingAction = false, hasPrimaryAction = true))
        assertEquals(96.dp, chatInputTextEnd(hasTrailingAction = true, hasPrimaryAction = true))
        assertEquals(0.8f, chatInputActionIconScale(0f), 0.0001f)
        assertEquals(1f, chatInputActionIconScale(1f), 0.0001f)
        assertEquals((-38).dp, chatInputTrailingActionOffsetX(1f))
        assertEquals(0.dp, chatInputTrailingActionOffsetX(0f))
        assertEquals(280, ChatInputActionAnimationMillis)
        assertEquals(0.8f, ChatInputHiddenActionScale, 0.0001f)
        // 真机 COUI 路径与 fallback 共用同一套推导值：16dp 横向 / 28dp 顶部 / 50dp 最小高度。
        assertEquals(ChatInputCapsuleHorizontalMargin, ChatInputAboveCapsuleHorizontalPadding)
    }

    @Test
    fun inputActionIconsUnifyAt24DpAndPressFeedbackStaysInsideSlot() {
        // 24dp 图标体系：Add/Close1/Send/Stop/Mic/Ok 与 COUI MessageInputBar iconSize 一致；上下文环绕 20dp。
        assertEquals(24.dp, ChatInputActionIconSize)
        assertEquals(20.dp, ChatInputContextRingSize)
        assertTrue("context ring stays in the 18–20dp optical band", ChatInputContextRingSize.value in 18f..20f)

        // 普通按压：0.92–0.96 轻微缩放 + 40dp 以内中性圆底，绝不放大、不溢出槽位。
        assertTrue("pressed scale must be gentle", ChatInputActionPressScale in 0.92f..0.96f)
        assertEquals(ChatInputActionPressScale, chatInputPressedScale(1f), 0.0001f)
        assertEquals(1f, chatInputPressedScale(0f), 0.0001f)
        assertEquals(1f, chatInputPressedScale(-4f), 0.0001f)
        assertEquals(ChatInputActionPressScale, chatInputPressedScale(4f), 0.0001f)
        assertEquals(40.dp, ChatInputActionPressFeedbackSize)
        assertTrue(ChatInputActionPressFeedbackSize <= ChatInputLeadingActionSize)
        assertTrue(ChatInputActionPressFeedbackSize <= ChatCapsuleActionSize)
        assertEquals(40f, chatInputPressFeedbackDiameterDp(1f), 0.0001f)
        assertTrue(chatInputPressFeedbackDiameterDp(0f) < 40f)
        assertTrue(chatInputPressFeedbackDiameterDp(1f) <= ChatCapsuleActionSize.value)
        assertEquals(0.08f, ChatInputActionPressFeedbackAlpha, 0.0001f)
        assertEquals(90, ChatInputActionPressDownMillis)

        // COUI 禁用态 38% 不透明度。
        val base = Color(0xFF112233)
        val disabled = chatInputDisabledTint(base)
        assertEquals(0.38f, disabled.alpha, 0.01f)
        assertEquals(base.red, disabled.red, 0.0001f)
        assertEquals(base.green, disabled.green, 0.0001f)
        assertEquals(base.blue, disabled.blue, 0.0001f)

        // 语音按钮与相邻操作图标共用 48dp 槽位 / 24dp glyph 体系，内部视觉全部 ≤ 槽位。
        assertEquals(ChatCapsuleActionSize, SpeechDictationSlotSize)
        assertEquals(ChatInputActionIconSize, SpeechDictationGlyphSize)
        assertEquals(40.dp, SpeechDictationHoldFillSize)
        assertEquals(42.dp, SpeechDictationHoldHaloMaxSize)
        assertTrue(SpeechDictationHoldHaloMaxSize <= SpeechDictationSlotSize)
        assertEquals(40.dp, SpeechDictationTapContainerSize)
        assertTrue(SpeechDictationTapContainerSize <= SpeechDictationSlotSize)
        assertTrue(SpeechDictationRecognizingContainerSize <= SpeechDictationSlotSize)
        assertTrue(SpeechDictationRecognizingRingSize <= SpeechDictationSlotSize)
        assertEquals(0.94f, SpeechDictationPressScale, 0.0001f)
        assertEquals(0.94f, speechDictationPressedScale(1f), 0.0001f)
        assertEquals(40f, speechDictationHoldFillDiameterDp(1f, 0f), 0.0001f)
        assertEquals(42f, speechDictationHoldHaloOuterDiameterDp(1f, 1f, 1f, 0f), 0.0001f)
        assertEquals(40f, speechDictationTapContainerDiameterDp(1f), 0.0001f)

        // 轻点/按住/取消/识别中状态映射：按住取消 > 按住说话 > 识别中 > 轻点完成 > 空闲。
        assertEquals(MicGlyphState.HOLD_CANCEL, speechDictationGlyphState(true, true, false, false))
        assertEquals(MicGlyphState.HOLD_TALKING, speechDictationGlyphState(true, false, false, false))
        assertEquals(MicGlyphState.RECOGNIZING, speechDictationGlyphState(false, false, true, false))
        assertEquals(MicGlyphState.TAP_FINISH, speechDictationGlyphState(false, false, false, true))
        assertEquals(MicGlyphState.IDLE, speechDictationGlyphState(false, false, false, false))
        val primary = Color(0xFF3482FF)
        val onPrimary = Color(0xFFFFFFFF)
        val content = Color(0xFF202020)
        assertEquals(primary, speechDictationGlyphTint(MicGlyphState.TAP_FINISH, content, primary, onPrimary, true))
        assertEquals(onPrimary, speechDictationGlyphTint(MicGlyphState.HOLD_TALKING, content, primary, onPrimary, true))
        assertEquals(0.56f, speechDictationGlyphTint(MicGlyphState.RECOGNIZING, content, primary, onPrimary, true).alpha, 0.01f)
    }

    @Test
    fun slotPressVisualObserversDoNotBlockFallbackTouchClicksOrDuplicateNodes() = withHarness { harness ->
        setSpeechRecognition(false)
        val submitted = mutableListOf<String>()
        harness.setContent {
            AgentChatInputBar(
                input = "按住看看",
                isCompacting = false,
                contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                showContextUsage = false,
                isStreaming = false,
                pendingImages = emptyList(),
                pendingFileReferences = emptyList(),
                isEditingMessage = false,
                editHasLaterTurns = false,
                preserveFollowingMessages = false,
                onCompactContext = {},
                canCompactContext = false,
                onSubmit = submitted::add,
                onStop = {},
                onAttachImage = {},
                onRemoveImage = {},
                onAttachFiles = {},
                onAttachFolder = {},
                onAttachFilePath = {},
                onRemoveFileReference = {},
                onCancelMessageEdit = {},
            )
        }
        harness.settle()
        val sendDesc = context.getString(R.string.chat_send)
        val sendNode = harness.byDescription(sendDesc)
        assertNotNull("draft text exposes send primary", sendNode)
        assertEquals("overlay press observer must not add accessible nodes", 1, harness.nodes().count { it.description() == sendDesc })
        val center = sendNode!!.boundsInRoot.center
        val downTime = SystemClock.uptimeMillis()
        harness.dispatchTouch(MotionEvent.ACTION_DOWN, downTime, center.x, center.y)
        // 在按压反馈（缩放 0.94 + 40dp 圆底）动画进行中抬手，点击仍须由 fallback 透明槽位正常触发。
        harness.advanceTime(112L)
        harness.dispatchTouch(MotionEvent.ACTION_UP, downTime, center.x, center.y)
        harness.settle()
        assertEquals(listOf("按住看看"), submitted)
        assertEquals("", harness.editableText())
        assertNull("clearing draft hides send after touch submit", harness.byDescription(sendDesc))
    }

    @Test
    fun headerCapsulesAlignWithCouiCapsuleEdgesAndKeepCompactGap() {
        setSpeechRecognition(false)
        var chromeHeightPx = 0
        val headerDescription = "test_above_capsule_header"
        val harness = Harness()
        try {
            harness.setContent {
                Box(modifier = Modifier.fillMaxSize()) {
                    AgentChatInputBar(
                        input = "",
                        isCompacting = false,
                        contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                        showContextUsage = false,
                        isStreaming = false,
                        pendingImages = emptyList(),
                        pendingFileReferences = emptyList(),
                        isEditingMessage = false,
                        editHasLaterTurns = false,
                        preserveFollowingMessages = false,
                        onCompactContext = {},
                        canCompactContext = false,
                        onSubmit = {},
                        onStop = {},
                        onAttachImage = {},
                        onRemoveImage = {},
                        onAttachFiles = {},
                        onAttachFolder = {},
                        onAttachFilePath = {},
                        onRemoveFileReference = {},
                        onCancelMessageEdit = {},
                        header = {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            start = ChatInputAboveCapsuleHorizontalPadding,
                                            end = ChatInputAboveCapsuleHorizontalPadding,
                                            bottom = ChatInputAboveCapsuleGap,
                                        ),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(40.dp)
                                            .semantics { contentDescription = headerDescription },
                                    )
                                }
                            }
                        },
                        onInputChromeHeightChanged = { chromeHeightPx = it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .widthIn(max = MaxChatContentWidth)
                            .fillMaxWidth(),
                    )
                }
            }
            harness.settle()
            val density = context.resources.displayMetrics.density
            val attach = harness.byDescription(context.getString(R.string.ui_add_attachment_dba9e8))
            val header = harness.byDescription(headerDescription)
            assertNotNull("expected leading attachment slot", attach)
            assertNotNull("expected above-capsule header card", header)
            assertTrue("input chrome height callback must report measured bar height", chromeHeightPx > 0)
            val attachBounds = attach!!.boundsInRoot
            val headerBounds = header!!.boundsInRoot
            // leading 操作位距胶囊左缘 6dp：反推胶囊左缘后，上方 header 卡片左缘应与之相等（16dp 对齐）。
            val capsuleLeft = attachBounds.left - 6f * density
            assertEquals(
                "above-capsule header must align with COUI capsule start edge",
                capsuleLeft,
                headerBounds.left,
                1.5f,
            )
            // 输入栏贴底（2400px 测试窗口），胶囊顶边 = 输入栏顶边 + 28dp 顶部留白；
            // header 卡片自带 8dp 底部间距，因此应位于胶囊顶边上方 8dp，而不是被 28dp 留白推远。
            val capsuleTop = 2400f - chromeHeightPx + 28f * density
            assertEquals(
                "above-capsule header must sit 8dp above the COUI capsule top edge",
                capsuleTop - 8f * density,
                headerBounds.bottom,
                2f,
            )
        } finally {
            harness.close()
        }
    }

    private fun withHarness(block: (Harness) -> Unit) {
        val harness = Harness()
        try {
            harness.settle()
            block(harness)
        } finally {
            harness.close()
        }
    }

    private inner class Harness {
        private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        private val activity = controller.get()
        private val looper = shadowOf(Looper.getMainLooper())
        private val frameClock = BroadcastFrameClock()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        private val recomposer = Recomposer(scope.coroutineContext)
        private var composeView: ComposeView? = null

        init {
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
        }

        fun setContent(content: @Composable () -> Unit) {
            val view = ComposeView(activity)
            view.setParentCompositionContext(recomposer)
            view.setContent {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        content()
                    }
                }
            }
            composeView = view
            activity.setContentView(view)
        }

        fun settle() {
            repeat(12) { stepFrame(16L) }
        }

        fun advanceTime(millis: Long) {
            var remaining = millis
            while (remaining > 0L) {
                val step = minOf(16L, remaining)
                stepFrame(step)
                remaining -= step
            }
        }

        private fun stepFrame(millis: Long) {
            Snapshot.sendApplyNotifications()
            looper.idleFor(Duration.ofMillis(millis))
            frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
            forceLayoutTree(activity.window.decorView)
            measureAndLayoutActivity(activity)
            looper.idle()
        }

        fun nodes(): List<SemanticsNode> = collectSemanticsNodes(activity.window.decorView)

        fun editableNode(): SemanticsNode? =
            nodes().firstOrNull { node -> node.config.getOrNull(SemanticsProperties.EditableText) != null }

        fun editableText(): String? =
            editableNode()?.config?.getOrNull(SemanticsProperties.EditableText)?.text

        fun byDescription(description: String): SemanticsNode? =
            nodes().firstOrNull { node -> node.description() == description }

        fun disabledOrNull(node: SemanticsNode): Any? =
            node.config.getOrNull(SemanticsProperties.Disabled)

        fun hasText(text: String): Boolean {
            fun find(node: SemanticsNode): Boolean {
                if (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true) return true
                return node.children.any(::find)
            }
            return find(rootSemanticsNode())
        }

        fun click(node: SemanticsNode) {
            val action = node.config.getOrNull(SemanticsActions.OnClick)?.action
            assertTrue("Expected clickable semantics node", action != null && action.invoke())
        }

        fun dispatchTouch(action: Int, downTime: Long, x: Float, y: Float) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            try {
                activity.window.decorView.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
            stepFrame(16L)
        }

        fun close() {
            recomposer.cancel()
            scope.cancel()
            looper.idle()
            controller.pause().stop().destroy()
        }

        private fun rootSemanticsNode(): SemanticsNode {
            val view = composeView ?: error("Compose content not set")
            val child = view.getChildAt(0) ?: error("ComposeView has no AndroidComposeView child")
            val semanticsOwner = child.javaClass.getMethod("getSemanticsOwner").invoke(child)
            return semanticsOwner.javaClass
                .getMethod("getUnmergedRootSemanticsNode")
                .invoke(semanticsOwner) as SemanticsNode
        }

        private fun forceLayoutTree(view: View) {
            view.forceLayout()
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) forceLayoutTree(view.getChildAt(index))
            }
        }

        private fun measureAndLayoutActivity(activity: ComponentActivity) {
            val decor = activity.window.decorView
            val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
            decor.measure(widthSpec, heightSpec)
            decor.layout(0, 0, 1080, 2400)
        }
    }

    private fun collectSemanticsNodes(root: View): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun visitView(view: View) {
            if (view is AbstractComposeView) {
                val child = view.getChildAt(0)
                if (child != null) {
                    try {
                        val semanticsOwner = child.javaClass.getMethod("getSemanticsOwner").invoke(child)
                        val rootNode = semanticsOwner.javaClass
                            .getMethod("getUnmergedRootSemanticsNode")
                            .invoke(semanticsOwner) as SemanticsNode
                        fun collect(node: SemanticsNode) {
                            result.add(node)
                            node.children.forEach(::collect)
                        }
                        collect(rootNode)
                    } catch (_: Throwable) {
                        // 非 Compose 语义宿主视图在遍历中跳过。
                    }
                }
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) visitView(view.getChildAt(i))
            }
        }
        visitView(root)
        return result
    }

    private fun SemanticsNode.description(): String? =
        config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
}
