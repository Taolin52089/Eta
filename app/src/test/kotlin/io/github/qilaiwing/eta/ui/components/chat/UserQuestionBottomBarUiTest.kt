package io.github.qilaiwing.eta.ui.components.chat

import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.qilaiwing.eta.agent.userform.PendingInputBroker
import io.github.qilaiwing.eta.agent.userform.UserFormActivityPayload
import io.github.qilaiwing.eta.agent.userform.UserFormCodec
import io.github.qilaiwing.eta.agent.userform.UserFormLiveState
import io.github.qilaiwing.eta.agent.userform.UserFormState
import io.github.qilaiwing.eta.data.datastore.SettingsDataStore
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.data.model.ReasoningEffort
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

/** 底部输入栏集成：候选表单纯粹浮在输入栏上方，提交后立即收起且不影响输入栏。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN")
@LooperMode(LooperMode.Mode.PAUSED)
class UserQuestionBottomBarUiTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        SettingsDataStore.init(context)
    }

    @Test
    fun pendingFormRendersAboveInputBarAndDisappearsOnSubmit() {
        val spec = UserFormCodec.parseSpec(
            """{"title":"底部表单","questions":[{"id":"q1","question":"选一个","options":[{"id":"a","label":"A"}]}]}""",
        )
        val broker = PendingInputBroker()
        val payload = UserFormActivityPayload.pending(
            requestId = "run-bottom:call",
            runId = "run-bottom",
            toolCallId = "call",
            spec = spec,
        )
        broker.open(payload.requestId, "run-bottom", "call", spec)
        val message = ToolActivityMessageUi(
            id = "tool-bottom",
            toolName = "ask_user_question",
            status = ToolActivityStatusUi.Success,
            argumentsSummary = "等待选择 · 1 个问题",
            command = payload.encodeBounded(),
        )
        val streaming = mutableStateOf(true)
        var resolved: UserFormLiveState? = null
        val harness = BottomHarness()
        try {
            harness.setContent {
                AgentChatBottomBar(
                    imeAvoidanceEnabled = true,
                    input = "",
                    isCompacting = false,
                    contextUsage = AgentContextUsageUi(contextTokens = null, contextWindow = null),
                    showContextUsage = false,
                    isStreaming = streaming.value,
                    activeUserFormMessage = message,
                    userFormBroker = broker,
                    onUserFormResolved = { resolved = it },
                    reasoningEffort = ReasoningEffort.OFF,
                    availableReasoningEfforts = listOf(ReasoningEffort.OFF),
                    pendingImages = emptyList(),
                    pendingFileReferences = emptyList(),
                    queuedMessages = emptyList(),
                    inputSyncVersion = 0,
                    focusInputOnSync = false,
                    messageEdit = null,
                    glassBackdrop = null,
                    onSubmit = {},
                    onInterruptAndSubmit = {},
                    onSteerQueuedMessage = {},
                    onRecallQueuedMessage = { _, _ -> },
                    onRemoveQueuedMessage = {},
                    onReasoningEffortChange = {},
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
                )
            }
            harness.settle()

            val countText = context.resources.getQuantityString(
                io.github.qilaiwing.eta.R.plurals.trace_arg_ask_user_question_questions,
                1,
                1,
            )
            val headerSummary = context.getString(
                io.github.qilaiwing.eta.R.string.user_form_header_summary,
                "底部表单",
                countText,
            )
            // 运行中/思考中不展示可交互表单，避免打断模型。
            assertNull(
                "form must stay hidden while streaming",
                harness.nodes().firstOrNull { it.description() == headerSummary },
            )
            streaming.value = false
            harness.settle()

            val nodes = harness.nodes()
            val header = nodes.firstOrNull { it.description() == headerSummary }
            assertNotNull("expected collapsed form header after run finishes", header)
            assertNull("form must start collapsed", nodes.firstOrNull { it.description() == "提交" })
            assertNull(nodes.firstOrNull { it.description()?.startsWith("A · ") == true && it.config.getOrNull(SemanticsActions.OnClick) != null })
            val inputField = nodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.EditableText) != null
            }
            assertNotNull("expected chat input field", inputField)
            assertTrue(
                "collapsed form must be placed above the chat input bar " +
                    "(headerBottom=${header!!.boundsInRoot.bottom}, inputTop=${inputField!!.boundsInRoot.top})",
                header.boundsInRoot.bottom <= inputField.boundsInRoot.top + 1f,
            )

            header.click()
            harness.settle()
            val expandedNodes = harness.nodes()
            val submit = expandedNodes.firstOrNull { it.description() == "提交" }
            assertNotNull("expected form submit button after expanding", submit)
            assertTrue(
                "expanded form must stay above the chat input bar " +
                    "(formBottom=${submit!!.boundsInRoot.bottom}, inputTop=${inputField.boundsInRoot.top})",
                submit.boundsInRoot.bottom <= inputField.boundsInRoot.top + 1f,
            )
            expandedNodes.firstOrNull { it.description()?.startsWith("A · A") == true && it.config.getOrNull(SemanticsActions.OnClick) != null }!!.click()
            harness.settle()
            harness.nodes().firstOrNull { it.description() == "提交" }!!.click()
            harness.settle()

            assertEquals(UserFormState.ANSWERED, broker.stateOf(payload.requestId)?.state)
            assertEquals(UserFormState.ANSWERED, resolved?.state)
            val after = harness.nodes()
            assertNull("form must be removed after submit", after.firstOrNull { it.description() == "提交" })
            assertNull(after.firstOrNull { it.description() == "跳过" })
            assertNull("collapsed form header must be removed after submit", after.firstOrNull { it.description() == headerSummary })
            assertTrue("chat input bar remains available", after.any { it.config.getOrNull(SemanticsProperties.EditableText) != null })
            assertFalse(
                after.flatMap { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
                }.contains("底部表单"),
            )
        } finally {
            harness.close()
        }
    }

    private inner class BottomHarness {
        private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        private val activity = controller.get()
        private val looper = shadowOf(Looper.getMainLooper())
        private val frameClock = BroadcastFrameClock()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        private val recomposer = Recomposer(scope.coroutineContext)

        init {
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
        }

        fun setContent(content: @Composable () -> Unit) {
            val view = ComposeView(activity)
            view.setParentCompositionContext(recomposer)
            view.setContent {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
                        content()
                    }
                }
            }
            activity.setContentView(view)
        }

        fun settle() {
            repeat(12) {
                Snapshot.sendApplyNotifications()
                looper.idleFor(Duration.ofMillis(16))
                frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
                forceLayoutTree(activity.window.decorView)
                measureAndLayoutActivity(activity)
                looper.idle()
            }
        }

        fun nodes(): List<SemanticsNode> = collectSemanticsNodes(activity.window.decorView)

        fun close() {
            recomposer.cancel()
            scope.cancel()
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
    }

    private fun collectSemanticsNodes(root: View): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun visitView(view: View) {
            if (view is AbstractComposeView) {
                val child = view.getChildAt(0)
                if (child != null) {
                    try {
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

    private fun SemanticsNode.click() {
        val action = config.getOrNull(SemanticsActions.OnClick)?.action
        assertTrue("Expected clickable semantics node", action != null && action.invoke())
    }
}
