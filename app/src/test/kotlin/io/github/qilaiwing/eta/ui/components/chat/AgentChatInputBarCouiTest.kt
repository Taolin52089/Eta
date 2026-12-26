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
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.model.AgentFileReference
import io.github.qilaiwing.eta.agent.model.AgentFileReferenceKind
import io.github.qilaiwing.eta.data.datastore.SettingsDataStore
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.data.model.ReasoningEffort
import io.github.qilaiwing.eta.data.model.SpeechSettings
import io.github.qilaiwing.eta.data.repository.SpeechSettingsRepository
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.components.LocalRoleplayChat
import io.github.qilaiwing.eta.ui.components.RoleplayChatUi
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
 * Robolectric 下走纯色回退（不创建 RuntimeShader），覆盖草稿同步、焦点、发送/停止/长按中断、
 * 编辑态、动态占位、附件/队列条、语音入口与输入法发送语义。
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

    @Test
    fun robolectricSelectsPureColorFallbackAndPrimaryBoundsMatchCouiGeometry() {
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
    }

    @Test
    fun draftSyncSendClearsDraftAndRestoresPlaceholder() = withHarness { harness ->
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
                reasoningEffort = ReasoningEffort.OFF,
                availableReasoningEfforts = listOf(ReasoningEffort.OFF),
                pendingImages = emptyList(),
                pendingFileReferences = emptyList(),
                isEditingMessage = false,
                editHasLaterTurns = false,
                preserveFollowingMessages = false,
                onReasoningEffortChange = {},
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
        val disabledSend = harness.byDescription(context.getString(R.string.chat_send))
        assertNotNull(disabledSend)
        assertNotNull("send must expose disabled semantics without draft/attachments", harness.disabledOrNull(disabledSend!!))

        input = "  第一条消息  "
        syncVersion += 1
        harness.settle()
        assertEquals("  第一条消息  ", harness.editableText())
        assertFalse("placeholder hides once draft has text", harness.hasText("自定义占位"))
        val send = harness.byDescription(context.getString(R.string.chat_send))!!
        assertNull(harness.disabledOrNull(send))
        harness.click(send)
        harness.settle()
        assertEquals(listOf("  第一条消息  "), submitted)
        assertEquals("", harness.editableText())
        assertTrue(harness.hasText("自定义占位"))
    }

    @Test
    fun externalSyncFocusesInputAndEditingStateRoundTrips() = withHarness { harness ->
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
                reasoningEffort = ReasoningEffort.OFF,
                availableReasoningEfforts = listOf(ReasoningEffort.OFF),
                pendingImages = emptyList(),
                pendingFileReferences = emptyList(),
                isEditingMessage = editing,
                editHasLaterTurns = laterTurns,
                preserveFollowingMessages = preserveFollowing,
                onReasoningEffortChange = {},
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
                reasoningEffort = ReasoningEffort.HIGH,
                availableReasoningEfforts = listOf(ReasoningEffort.OFF, ReasoningEffort.HIGH),
                pendingImages = emptyList(),
                pendingFileReferences = emptyList(),
                isEditingMessage = false,
                editHasLaterTurns = false,
                preserveFollowingMessages = false,
                onReasoningEffortChange = {},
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
        harness.click(stopsAfterClear.single())
        harness.settle()
        assertEquals(2, stops)
    }

    @Test
    fun placeholderFollowsRoleplayStreamingAndOverride() = withHarness { harness ->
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
                    reasoningEffort = ReasoningEffort.OFF,
                    availableReasoningEfforts = emptyList(),
                    pendingImages = emptyList(),
                    pendingFileReferences = emptyList(),
                    isEditingMessage = false,
                    editHasLaterTurns = false,
                    preserveFollowingMessages = false,
                    onReasoningEffortChange = {},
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
                reasoningEffort = ReasoningEffort.OFF,
                availableReasoningEfforts = emptyList(),
                pendingImages = images,
                pendingFileReferences = files,
                queuedMessages = queued,
                isEditingMessage = false,
                editHasLaterTurns = false,
                preserveFollowingMessages = false,
                onReasoningEffortChange = {},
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
        assertNotNull(harness.disabledOrNull(harness.byDescription(context.getString(R.string.chat_send))!!))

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
    fun keyboardExposesSendImeActionAndSubmitsTypedDraft() = withHarness { harness ->
        val submitted = mutableListOf<String>()
        harness.setContent {
            AgentChatInputBar(
                input = "",
                isCompacting = false,
                contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                showContextUsage = false,
                isStreaming = false,
                reasoningEffort = ReasoningEffort.OFF,
                availableReasoningEfforts = emptyList(),
                pendingImages = emptyList(),
                pendingFileReferences = emptyList(),
                isEditingMessage = false,
                editHasLaterTurns = false,
                preserveFollowingMessages = false,
                onReasoningEffortChange = {},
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
        io.github.qilaiwing.eta.ui.coui.ComposeTestHarness().use { h ->
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    Box(Modifier.fillMaxSize()) {
                        AgentChatInputBar(
                            input = "",
                            isCompacting = false,
                            contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                            showContextUsage = false,
                            isStreaming = false,
                            reasoningEffort = ReasoningEffort.OFF,
                            availableReasoningEfforts = emptyList(),
                            pendingImages = emptyList(),
                            pendingFileReferences = emptyList(),
                            isEditingMessage = false,
                            editHasLaterTurns = false,
                            preserveFollowingMessages = false,
                            onReasoningEffortChange = {},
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
        runBlocking { SpeechSettingsRepository.save(SpeechSettings(recognitionEnabled = true)) }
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
                            reasoningEffort = ReasoningEffort.OFF,
                            availableReasoningEfforts = emptyList(),
                            pendingImages = emptyList(),
                            pendingFileReferences = emptyList(),
                            isEditingMessage = false,
                            editHasLaterTurns = false,
                            preserveFollowingMessages = false,
                            onReasoningEffortChange = {},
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
        assertNotNull("voice input entry should appear when speech recognition is enabled", harness.byDescription(context.getString(R.string.speech_dictation)))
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
