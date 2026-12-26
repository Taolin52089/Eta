package io.github.qilaiwing.eta.ui.components.chat

import android.app.Application
import android.graphics.Insets
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets as AndroidWindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.browser.AgentBrowserSession
import io.github.qilaiwing.eta.agent.browser.BrowserSessionSnapshot
import io.github.qilaiwing.eta.agent.userform.PendingInputBroker
import io.github.qilaiwing.eta.agent.userform.UserFormActivityPayload
import io.github.qilaiwing.eta.agent.userform.UserFormCodec
import io.github.qilaiwing.eta.data.datastore.SettingsDataStore
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.model.AgentContextUsageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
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
 * 浏览器舞台/微缩胶囊 + 候选表单 + IME 的底部输入甲板回归：
 * - 微缩胶囊完整位于顶栏安全区 y>=294px 之下，并与展开表单保持 8dp 间距；
 * - 表单拖到最大高度时浏览器舞台/表单头不被裁出屏幕或压入顶栏；
 * - 折叠表单 + 多行输入 + IME 的原有堆叠不回归。
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    application = Application::class,
    qualifiers = "zh-rCN-w411dp-h914dp-420dpi",
)
@LooperMode(LooperMode.Mode.PAUSED)
class ChatBottomBarBrowserFormLayoutTest {
    private val context = RuntimeEnvironment.getApplication()
    private val density: Float
        get() = context.resources.displayMetrics.density
    private val topBarSafeInset = 112.dp
    private val expectedTopBarSafeY: Float
        get() = 294f
    private val imeHeightPx = 780

    @Before
    fun setUp() {
        SettingsDataStore.init(context)
    }

    @Test
    fun microBrowserCapsuleStaysBelowTopBarAndKeepsEightDpGapToExpandedFormUnderIme() {
        val fixture = formFixture(title = "浏览器布局表单")
        val session = AgentBrowserSession()
        val snapshot = BrowserSessionSnapshot(
            available = true,
            url = "https://example.com/",
            displayUrl = "example.com",
            host = "example.com",
            title = "Example",
            isAgentActive = true,
        )
        val harness = LayoutHarness()
        try {
            harness.setContent {
                BottomBarUnderTest(
                    input = "",
                    browserSession = session,
                    browserSnapshot = snapshot,
                    keyboardVisible = true,
                    formMessage = fixture.message,
                    broker = fixture.broker,
                    topInset = topBarSafeInset,
                )
            }
            harness.settle()
            harness.setImeBottom(imeHeightPx)
            harness.settle()

            val header = harness.byDescription(fixture.headerSummary)
            assertNotNull("expected candidate form header", header)
            harness.click(header!!)
            harness.settle()

            val handle = harness.byDescription(context.getString(R.string.user_form_resize_handle))
            assertNotNull("expanded form must expose resize handle", handle)
            val micro = harness.microBrowserCapsuleBounds()
            val formHeader = harness.byDescription(fixture.headerSummary)!!
            val editable = harness.editableNode()!!
            val rootHeight = harness.rootHeightPx

            assertTrue(
                "micro browser capsule top ${micro.top} must stay below top bar safe area $expectedTopBarSafeY",
                micro.top >= expectedTopBarSafeY - 0.5f,
            )
            assertEquals(
                "micro browser capsule must keep 8dp gap to expanded form",
                8f * density,
                formHeader.boundsInRoot.top - micro.bottom,
                1.5f,
            )
            assertTrue(
                "form header must stay below top bar safe area",
                formHeader.boundsInRoot.top >= expectedTopBarSafeY - 0.5f,
            )
            assertTrue(
                "expanded form must stay above the input capsule",
                formHeader.boundsInRoot.bottom <= editable.boundsInRoot.top + 1f,
            )
            assertTrue(
                "input capsule must stay above IME: editableBottom=${editable.boundsInRoot.bottom}, " +
                    "imeTop=${rootHeight - imeHeightPx}",
                editable.boundsInRoot.bottom <= rootHeight - imeHeightPx + 1f,
            )
        } finally {
            harness.close()
        }
    }

    @Test
    fun draggingFormToMaximumHeightDoesNotPushBrowserHeaderOrFormHeaderIntoTopBar() {
        val fixture = formFixture(title = "最大高度表单", optionCount = 8)
        val session = AgentBrowserSession()
        val snapshot = BrowserSessionSnapshot(
            available = true,
            url = "https://example.com/",
            displayUrl = "example.com",
            host = "example.com",
            title = "Example",
            isAgentActive = true,
        )
        val harness = LayoutHarness()
        try {
            harness.setContent {
                BottomBarUnderTest(
                    input = "",
                    browserSession = session,
                    browserSnapshot = snapshot,
                    keyboardVisible = true,
                    formMessage = fixture.message,
                    broker = fixture.broker,
                    topInset = topBarSafeInset,
                )
            }
            val smallerImePx = 300
            harness.settle()
            harness.setImeBottom(smallerImePx)
            harness.settle()

            val header = harness.byDescription(fixture.headerSummary)!!
            harness.click(header)
            harness.settle()
            val handle = harness.byDescription(context.getString(R.string.user_form_resize_handle))
            assertNotNull("expanded form must expose resize handle", handle)
            val heightBeforeDrag = harness.byDescription(fixture.headerSummary)!!.boundsInRoot.top
            val microBefore = harness.microBrowserCapsuleBounds()

            // 向上拖到最大高度：应被 maxHeight 钳制，不能把浏览器或表单头推出顶栏。
            harness.drag(handle!!, deltaY = -3_000f * density)

            val micro = harness.microBrowserCapsuleBounds()
            val formHeader = harness.byDescription(fixture.headerSummary)!!
            val handleAfter = harness.byDescription(context.getString(R.string.user_form_resize_handle))
            assertNotNull("form resize handle must remain visible after drag", handleAfter)
            val editable = harness.editableNode()!!

            assertTrue(
                "form should grow after dragging up: beforeTop=$heightBeforeDrag afterTop=${formHeader.boundsInRoot.top}",
                formHeader.boundsInRoot.top < heightBeforeDrag - density,
            )
            assertTrue(
                "micro browser capsule top ${micro.top} must stay below top bar safe area $expectedTopBarSafeY",
                micro.top >= expectedTopBarSafeY - 0.5f,
            )
            assertTrue(
                "form header top ${formHeader.boundsInRoot.top} must stay below top bar safe area",
                formHeader.boundsInRoot.top >= expectedTopBarSafeY - 0.5f,
            )
            assertTrue(
                "resize handle must not be clipped above top bar safe area: ${handleAfter!!.boundsInRoot}",
                handleAfter.boundsInRoot.top >= expectedTopBarSafeY - 0.5f,
            )
            assertEquals(
                "micro browser capsule must keep 8dp gap to the maximized form",
                8f * density,
                formHeader.boundsInRoot.top - micro.bottom,
                1.5f,
            )
            assertTrue(
                "form must remain scrollable when clamped at max height",
                harness.nodes().any { it.config.getOrNull(SemanticsActions.ScrollBy) != null },
            )
            assertNotNull("submit action must remain visible", harness.byDescription("提交"))
            assertTrue(
                "input capsule must stay above IME",
                editable.boundsInRoot.bottom <= harness.rootHeightPx - smallerImePx + 1f,
            )
            assertTrue(
                "micro browser capsule must remain compactly above the maximized form; before=$microBefore after=$micro",
                micro.top <= expectedTopBarSafeY + 80f * density,
            )
        } finally {
            harness.close()
        }
    }

    @Test
    fun expandedBrowserStageAndFormHeaderStayBelowTopBarAtMaximumDrag() {
        val fixture = formFixture(title = "展开舞台表单", optionCount = 8)
        val session = AgentBrowserSession()
        val snapshot = BrowserSessionSnapshot(
            available = true,
            url = "https://example.com/",
            displayUrl = "example.com",
            host = "example.com",
            title = "Example",
            isAgentActive = true,
        )
        val harness = LayoutHarness()
        try {
            harness.setContent {
                BottomBarUnderTest(
                    input = "",
                    browserSession = session,
                    browserSnapshot = snapshot,
                    keyboardVisible = false,
                    formMessage = fixture.message,
                    broker = fixture.broker,
                    topInset = topBarSafeInset,
                )
            }
            harness.settle()
            assertNotNull(
                "browser dock should render expanded stage without keyboard",
                harness.byDescription(context.getString(R.string.browser_stage_collapse)),
            )
            harness.click(harness.byDescription(fixture.headerSummary)!!)
            harness.settle()
            val handle = harness.byDescription(context.getString(R.string.user_form_resize_handle))
            assertNotNull("expanded form must expose resize handle", handle)
            harness.drag(handle!!, deltaY = -3_000f * density)

            val canvas = harness.browserCanvasBounds()
            val formHeader = harness.byDescription(fixture.headerSummary)!!
            val stageTop = canvas.top - 6f * density
            val stageBottom = canvas.bottom + (6f + 34f + 6f) * density
            assertTrue(
                "expanded browser stage top $stageTop must stay below top bar safe area $expectedTopBarSafeY",
                stageTop >= expectedTopBarSafeY - 0.5f,
            )
            assertTrue(
                "form header must stay below expanded browser stage",
                formHeader.boundsInRoot.top >= stageBottom - 0.5f,
            )
            assertEquals(
                "expanded browser stage must keep 8dp gap to maximized form",
                8f * density,
                formHeader.boundsInRoot.top - stageBottom,
                1.5f,
            )
            assertTrue(
                "form header must stay below top bar safe area",
                formHeader.boundsInRoot.top >= expectedTopBarSafeY - 0.5f,
            )
            assertNotNull("submit action must remain visible", harness.byDescription("提交"))
            assertTrue(
                "browser stage must fit inside screen",
                stageBottom <= harness.rootHeightPx + 0.5f,
            )
        } finally {
            harness.close()
        }
    }

    @Test
    fun collapsedFormWithMultilineInputAndImeKeepsOriginalStacking() {
        val fixture = formFixture(title = "折叠多行表单")
        val multiline = "第一行内容\n第二行内容\n第三行内容\n第四行内容"
        val harness = LayoutHarness()
        try {
            harness.setContent {
                BottomBarUnderTest(
                    input = multiline,
                    browserSession = null,
                    browserSnapshot = BrowserSessionSnapshot(),
                    keyboardVisible = true,
                    formMessage = fixture.message,
                    broker = fixture.broker,
                    topInset = topBarSafeInset,
                )
            }
            harness.settle()
            harness.setImeBottom(imeHeightPx)
            harness.settle()

            val header = harness.byDescription(fixture.headerSummary)
            assertNotNull("collapsed form header should be visible", header)
            assertNull(
                "form must start collapsed",
                harness.byDescription(context.getString(R.string.user_form_resize_handle)),
            )
            val editable = harness.editableNode()
            assertNotNull("multiline chat input should be visible", editable)
            assertEquals(
                multiline,
                editable!!.config.getOrNull(SemanticsProperties.EditableText)?.text,
            )
            val headerBounds = header!!.boundsInRoot
            val inputBounds = editable.boundsInRoot
            assertTrue(
                "collapsed form must sit above multiline input: formBottom=${headerBounds.bottom}, inputTop=${inputBounds.top}",
                headerBounds.bottom <= inputBounds.top + 1f,
            )
            assertTrue(
                "collapsed form must stay below top bar safe area",
                headerBounds.top >= expectedTopBarSafeY - 0.5f,
            )
            assertTrue(
                "multiline input must stay above IME: inputBottom=${inputBounds.bottom}, imeTop=${harness.rootHeightPx - imeHeightPx}",
                inputBounds.bottom <= harness.rootHeightPx - imeHeightPx + 1f,
            )
            assertTrue(
                "multiline input should be taller than single-line minimum",
                inputBounds.height >= 50f * density,
            )
        } finally {
            harness.close()
        }
    }

    @Composable
    private fun BottomBarUnderTest(
        input: String,
        browserSession: AgentBrowserSession?,
        browserSnapshot: BrowserSessionSnapshot,
        keyboardVisible: Boolean,
        formMessage: ToolActivityMessageUi?,
        broker: PendingInputBroker,
        topInset: Dp,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.ime),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
            ) {
                AgentChatBottomBar(
                    imeAvoidanceEnabled = true,
                    input = input,
                    isCompacting = false,
                    contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                    showContextUsage = false,
                    isStreaming = false,
                    activeUserFormMessage = formMessage,
                    userFormBroker = broker,
                    pendingImages = emptyList(),
                    pendingFileReferences = emptyList(),
                    queuedMessages = emptyList(),
                    inputSyncVersion = 0,
                    focusInputOnSync = false,
                    messageEdit = null,
                    onSubmit = {},
                    onInterruptAndSubmit = {},
                    onSteerQueuedMessage = {},
                    onRecallQueuedMessage = { _, _ -> },
                    onRemoveQueuedMessage = {},
                    onCompactContext = {},
                    canCompactContext = false,
                    onStop = {},
                    onAttachImage = {},
                    onRemoveImage = {},
                    onAttachFiles = {},
                    onAttachFolder = {},
                    onAttachFilePath = {},
                    onRemoveFileReference = {},
                    onCancelMessageEdit = {},
                    browserSession = browserSession,
                    browserSnapshot = browserSnapshot,
                    isKeyboardVisible = keyboardVisible,
                    topInset = topInset,
                )
            }
        }
    }

    private data class FormFixture(
        val broker: PendingInputBroker,
        val message: ToolActivityMessageUi,
        val headerSummary: String,
    )

    private fun formFixture(title: String, optionCount: Int = 1): FormFixture {
        val options = (1..optionCount).joinToString(",") { index ->
            """{"id":"o$index","label":"方案 $index","description":"用于撑开可滚动内容高度的方案说明 $index"}"""
        }
        val spec = UserFormCodec.parseSpec(
            """
            {
              "title": "$title",
              "questions": [{
                "id": "q1",
                "question": "请选择一个方案？",
                "options": [$options]
              }]
            }
            """.trimIndent(),
        )
        val payload = UserFormActivityPayload.pending(
            requestId = "run-browser-form:call",
            runId = "run-browser-form",
            toolCallId = "call",
            spec = spec,
        )
        val broker = PendingInputBroker()
        broker.open(payload.requestId, "run-browser-form", "call", spec)
        val message = ToolActivityMessageUi(
            id = "tool-browser-form",
            toolName = "ask_user_question",
            status = ToolActivityStatusUi.Success,
            argumentsSummary = "等待选择 · 1 个问题",
            command = payload.encodeBounded(),
        )
        val countText = context.resources.getQuantityString(
            R.plurals.trace_arg_ask_user_question_questions,
            1,
            1,
        )
        val headerSummary = context.getString(R.string.user_form_header_summary, title, countText)
        return FormFixture(broker, message, headerSummary)
    }

    private inner class LayoutHarness {
        private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        private val activity = controller.get()
        private val looper = shadowOf(Looper.getMainLooper())
        private val frameClock = BroadcastFrameClock()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        private val recomposer = Recomposer(scope.coroutineContext)
        private var composeView: ComposeView? = null

        val rootHeightPx: Int
            get() = activity.window.decorView.height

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

        fun setImeBottom(bottom: Int) {
            val composeRoot = findComposeRoot(activity.window.decorView)
                ?: error("Compose root not found")
            composeRoot.dispatchApplyWindowInsets(
                AndroidWindowInsets.Builder()
                    .setInsets(AndroidWindowInsets.Type.ime(), Insets.of(0, 0, 0, bottom))
                    .setVisible(AndroidWindowInsets.Type.ime(), bottom > 0)
                    .build(),
            )
        }

        fun settle() {
            repeat(48) { stepFrame(16L) }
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

        fun byDescription(description: String): SemanticsNode? =
            nodes().firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription)
                    ?.any { it == description } == true
            }

        fun editableNode(): SemanticsNode? =
            nodes().firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.EditableText) != null
            }

        fun click(node: SemanticsNode) {
            val action = node.config.getOrNull(SemanticsActions.OnClick)?.action
            assertTrue("Expected clickable semantics node", action != null && action.invoke())
        }

        fun microBrowserCapsuleBounds(): androidx.compose.ui.geometry.Rect {
            val expandIcon = byDescription(context.getString(R.string.browser_stage_expand))
                ?: error("Micro browser capsule expand icon not found")
            val icon = expandIcon.boundsInRoot
            val halfCapsule = 20f * density
            return androidx.compose.ui.geometry.Rect(
                left = icon.center.x - halfCapsule,
                top = icon.center.y - halfCapsule,
                right = icon.center.x + halfCapsule,
                bottom = icon.center.y + halfCapsule,
            )
        }

        fun browserCanvasBounds(): androidx.compose.ui.geometry.Rect =
            nodes().firstOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.boundsInRoot.height >= 160f * density &&
                    node.boundsInRoot.width >= 240f * density
            }?.boundsInRoot ?: error("Expanded browser canvas clickable bounds not found")

        fun drag(node: SemanticsNode, deltaY: Float) {
            val view = composeView ?: return
            val bounds = node.boundsInRoot
            val startX = bounds.center.x
            val startY = bounds.center.y
            val downTime = SystemClock.uptimeMillis()
            fun dispatch(action: Int, y: Float, eventTime: Long) {
                val event = MotionEvent.obtain(downTime, eventTime, action, startX, y, 0)
                try {
                    view.dispatchTouchEvent(event)
                } finally {
                    event.recycle()
                }
            }
            dispatch(MotionEvent.ACTION_DOWN, startY, downTime)
            val steps = 16
            for (step in 1..steps) {
                val eventTime = downTime + step * 16L
                dispatch(MotionEvent.ACTION_MOVE, startY + deltaY * step / steps, eventTime)
                looper.idleFor(Duration.ofMillis(16))
                frameClock.sendFrame(eventTime * 1_000_000L)
            }
            dispatch(MotionEvent.ACTION_UP, startY + deltaY, downTime + (steps + 1) * 16L)
            settle()
        }

        fun close() {
            recomposer.cancel()
            scope.cancel()
            looper.idle()
            controller.pause().stop().destroy()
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

        private fun findComposeRoot(view: View): View? {
            if (view is AbstractComposeView) return view.getChildAt(0)
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) {
                    findComposeRoot(view.getChildAt(index))?.let { return it }
                }
            }
            return null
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
                        // 某些 Compose 语义宿主视图在遍历中跳过。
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
