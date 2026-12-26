package io.github.qilaiwing.eta.ui.components

import android.Manifest
import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.voice.ui.EtaSpeechPhase
import io.github.qilaiwing.eta.agent.voice.audio.SpeechAudioCapture
import io.github.qilaiwing.eta.agent.voice.asr.SpeechInputController
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.SpeechCredentials
import io.github.qilaiwing.eta.data.model.SpeechSettings
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w411dp-h896dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class SpeechDictationGestureTest {
    @Test
    fun holdCancelZoneRequiresLeavingSafetyMargin() {
        assertFalse(isInHoldCancelZone(Offset(50f, 50f), width = 100f, height = 100f, cancelMarginPx = 90f))
        assertFalse(isInHoldCancelZone(Offset(50f, -80f), width = 100f, height = 100f, cancelMarginPx = 90f))
        assertTrue(isInHoldCancelZone(Offset(50f, -95f), width = 100f, height = 100f, cancelMarginPx = 90f))
        assertTrue(isInHoldCancelZone(Offset(-95f, 50f), width = 100f, height = 100f, cancelMarginPx = 90f))
        assertTrue(isInHoldCancelZone(Offset(195f, 50f), width = 100f, height = 100f, cancelMarginPx = 90f))
        assertTrue(isInHoldCancelZone(Offset(50f, 195f), width = 100f, height = 100f, cancelMarginPx = 90f))
    }

    @Test
    fun speechVisualMetricsStayWithinFortyEightDpSlotAndNeverEnlargeGlyph() {
        assertEquals(48.dp, SpeechDictationSlotSize)
        assertEquals(24.dp, SpeechDictationGlyphSize)
        assertEquals(40.dp, SpeechDictationHoldFillSize)
        assertEquals(40.dp, SpeechDictationTapContainerSize)
        assertEquals(40.dp, SpeechDictationRecognizingContainerSize)
        assertEquals(36.dp, SpeechDictationRecognizingRingSize)
        assertTrue("halo max must stay inside the 48dp slot", SpeechDictationHoldHaloMaxSize <= SpeechDictationSlotSize)
        assertEquals(42.dp, SpeechDictationHoldHaloMaxSize)

        // 普通按压缩放落在温和区间 0.92–0.96，绝不放大。
        assertEquals(1f, speechDictationPressedScale(0f), 0.0001f)
        val pressedScale = speechDictationPressedScale(1f)
        assertTrue("press scale=$pressedScale must be in 0.92..0.96", pressedScale in 0.92f..0.96f)
        assertEquals(SpeechDictationPressScale, pressedScale, 0.0001f)
        assertEquals(1f, speechDictationPressedScale(-1f), 0.0001f)
        assertEquals(pressedScale, speechDictationPressedScale(2f), 0.0001f)

        var maxHalo = 0f
        var maxFill = 0f
        val levels = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)
        for (hold in levels) {
            for (pulse in levels) {
                for (wave in levels) {
                    for (cancel in levels) {
                        val halo = speechDictationHoldHaloOuterDiameterDp(hold, pulse, wave, cancel)
                        val fill = speechDictationHoldFillDiameterDp(hold, cancel)
                        maxHalo = maxOf(maxHalo, halo)
                        maxFill = maxOf(maxFill, fill)
                        assertTrue("halo=$halo must stay within 48dp slot", halo <= SpeechDictationSlotSize.value)
                        assertTrue("fill=$fill must stay within 48dp slot", fill <= SpeechDictationSlotSize.value)
                        assertTrue("halo=$halo must never exceed 42dp", halo <= SpeechDictationHoldHaloMaxSize.value + 0.0001f)
                        assertTrue("fill=$fill must never exceed 40dp", fill <= SpeechDictationHoldFillSize.value + 0.0001f)
                    }
                }
            }
        }
        assertEquals(42f, maxHalo, 0.0001f)
        assertEquals(40f, maxFill, 0.0001f)

        // 移出取消：实心圆收缩、外环收缩淡出，不放大。
        assertTrue(speechDictationHoldFillDiameterDp(1f, 1f) < speechDictationHoldFillDiameterDp(1f, 0f))
        assertEquals(36f, speechDictationHoldFillDiameterDp(1f, 1f), 0.0001f)
        assertTrue(
            speechDictationHoldHaloOuterDiameterDp(1f, 1f, 1f, 1f) <
                speechDictationHoldHaloOuterDiameterDp(1f, 1f, 1f, 0f),
        )

        // 轻点激活圆底 36dp → 40dp，不超过 40dp 上限。
        assertEquals(40f, speechDictationTapContainerDiameterDp(1f), 0.0001f)
        assertTrue(speechDictationTapContainerDiameterDp(0.5f) in 36f..40f)
        assertTrue(speechDictationTapContainerDiameterDp(1f) <= SpeechDictationSlotSize.value)

        // 磁吸位移 3dp + 外环半径 21dp = 24dp = 48dp 槽位半径：拖到最远也不溢出槽位。
        assertEquals(SpeechDictationSlotSize.value / 2f, SpeechDictationHoldHaloMaxSize.value / 2f + 3f, 0.0001f)
    }

    @Test
    fun speechVisualStateMappingAndTintFollowInputIconLanguage() {
        assertEquals(MicGlyphState.HOLD_CANCEL, speechDictationGlyphState(true, true, false, false))
        assertEquals(MicGlyphState.HOLD_TALKING, speechDictationGlyphState(true, false, false, false))
        assertEquals(MicGlyphState.RECOGNIZING, speechDictationGlyphState(false, false, true, false))
        assertEquals(MicGlyphState.RECOGNIZING, speechDictationGlyphState(false, false, true, true))
        assertEquals(MicGlyphState.TAP_FINISH, speechDictationGlyphState(false, false, false, true))
        assertEquals(MicGlyphState.IDLE, speechDictationGlyphState(false, false, false, false))

        val content = Color(0xFF202020)
        val primary = Color(0xFF3482FF)
        val onPrimary = Color(0xFFFFFFFF)
        assertEquals(onPrimary, speechDictationGlyphTint(MicGlyphState.HOLD_TALKING, content, primary, onPrimary, true))
        assertEquals(onPrimary, speechDictationGlyphTint(MicGlyphState.HOLD_CANCEL, content, primary, onPrimary, true))
        assertEquals(primary, speechDictationGlyphTint(MicGlyphState.TAP_FINISH, content, primary, onPrimary, true))
        val recognizing = speechDictationGlyphTint(MicGlyphState.RECOGNIZING, content, primary, onPrimary, true)
        assertEquals(0.56f, recognizing.alpha, 0.01f)
        assertEquals(primary.red, recognizing.red, 0.0001f)
        assertEquals(content, speechDictationGlyphTint(MicGlyphState.IDLE, content, primary, onPrimary, true))
        val disabled = speechDictationGlyphTint(MicGlyphState.IDLE, content, primary, onPrimary, false)
        assertEquals(content.red, disabled.red, 0.0001f)
        assertEquals(0.38f, disabled.alpha, 0.01f)
    }

    @Test
    fun tapStartsTwoStepDictationAndRoutesToDraftCallback() = withHarness { harness ->
        val initialBounds = harness.micBounds()
        assertEquals("speech button must fill the 48dp action slot", harness.dp(48f), initialBounds.width, 1f)
        assertEquals("speech button must fill the 48dp action slot", harness.dp(48f), initialBounds.height, 1f)
        val center = initialBounds.center
        val downTime = SystemClock.uptimeMillis()
        harness.dispatchTouch(MotionEvent.ACTION_DOWN, downTime, center.x, center.y)
        harness.advance(2) // ~32ms < 150ms
        harness.dispatchTouch(MotionEvent.ACTION_UP, downTime, center.x, center.y)
        harness.advance(6)

        val session = harness.sessions.last()
        assertTrue(harness.controller.state.value.active)
        assertFalse(harness.controller.state.value.holdToTalk)
        assertEquals(EtaSpeechPhase.LISTENING, harness.controller.state.value.phase)

        // 轻点激活态：同一 48dp 槽位内切换为完成（speech_dictation_finish）语义，尺寸不变。
        val finishBounds = harness.micBounds(R.string.speech_dictation_finish)
        assertEquals(harness.dp(48f), finishBounds.width, 1f)
        assertEquals(harness.dp(48f), finishBounds.height, 1f)
        val finishCenter = finishBounds.center
        val finishDownTime = SystemClock.uptimeMillis()
        harness.dispatchTouch(MotionEvent.ACTION_DOWN, finishDownTime, finishCenter.x, finishCenter.y)
        harness.advance(2)
        harness.dispatchTouch(MotionEvent.ACTION_UP, finishDownTime, finishCenter.x, finishCenter.y)
        harness.advance(4)

        assertTrue(session.finished)
        // 识别中：禁用语义 + 保持 48dp 布局尺寸，不放大。
        val recognizingNode = harness.speechNode()
        assertNotNull("speech button must remain mounted while recognizing", recognizingNode)
        assertEquals(EtaSpeechPhase.RECOGNIZING, harness.controller.state.value.phase)
        assertNotNull(
            "recognizing speech button must advertise disabled state",
            recognizingNode!!.config.getOrNull(SemanticsProperties.Disabled),
        )
        assertEquals(harness.dp(48f), recognizingNode.boundsInRoot.width, 1f)
        assertEquals(harness.dp(48f), recognizingNode.boundsInRoot.height, 1f)
        session.complete("草稿文字")
        harness.advance(6)

        assertEquals(listOf("草稿文字"), harness.tapResults)
        assertTrue(harness.holdResults.isEmpty())
        val restored = harness.speechNode()
        assertNotNull(restored)
        assertNull("recognizing completes back to enabled idle entry", restored!!.config.getOrNull(SemanticsProperties.Disabled))
        assertEquals(harness.dp(48f), restored.boundsInRoot.width, 1f)
    }

    @Test
    fun holdSpeakAndReleaseInsideSafetyZoneSendsAutomatically() = withHarness { harness ->
        val center = harness.micBounds().center
        val downTime = SystemClock.uptimeMillis()
        harness.dispatchTouch(MotionEvent.ACTION_DOWN, downTime, center.x, center.y)
        harness.advance(14) // ~224ms > 150ms

        val session = harness.sessions.last()
        assertTrue(harness.controller.state.value.active)
        assertTrue(harness.controller.state.value.holdToTalk)
        assertFalse(harness.holdCancelling)
        assertEquals(EtaSpeechPhase.LISTENING, harness.controller.state.value.phase)

        harness.dispatchTouch(MotionEvent.ACTION_UP, downTime, center.x, center.y)
        harness.advance(4)

        assertTrue(session.finished)
        assertEquals(EtaSpeechPhase.RECOGNIZING, harness.controller.state.value.phase)
        session.complete("按住直接发送")
        harness.advance(6)

        assertEquals(listOf("按住直接发送"), harness.holdResults)
        assertTrue(harness.tapResults.isEmpty())
        assertFalse(harness.controller.state.value.active)
    }

    @Test
    fun holdDragOutToCancelZoneAndReleaseAbortsWithoutSending() = withHarness { harness ->
        val center = harness.micBounds().center
        val downTime = SystemClock.uptimeMillis()
        harness.dispatchTouch(MotionEvent.ACTION_DOWN, downTime, center.x, center.y)
        harness.advance(14)
        val session = harness.sessions.last()
        assertTrue(harness.controller.state.value.holdToTalk)

        // 向上滑动 80dp（超过 36dp 取消阈值）进入取消区
        val cancelY = center.y - harness.dp(80f)
        harness.dispatchTouch(MotionEvent.ACTION_MOVE, downTime, center.x, cancelY)
        harness.advance(6)
        assertTrue(harness.holdCancelling)
        assertTrue(harness.hasText(harness.activity.getString(R.string.speech_hold_release_to_cancel)))
        val cancelNode = harness.speechNode()
        assertNotNull(cancelNode)
        assertEquals(harness.dp(48f), cancelNode!!.boundsInRoot.width, 1f)
        assertEquals(harness.dp(48f), cancelNode.boundsInRoot.height, 1f)

        harness.dispatchTouch(MotionEvent.ACTION_UP, downTime, center.x, cancelY)
        harness.advance(6)

        assertTrue(session.canceled)
        assertFalse(harness.holdCancelling)
        assertFalse(harness.controller.state.value.active)
        assertTrue(harness.holdResults.isEmpty())
        assertTrue(harness.tapResults.isEmpty())
        assertEquals(R.string.speech_dictation, harness.speechDescriptionRes())
    }

    @Test
    fun speechEntryWithoutMicPermissionDoesNotStartSessionOnTapOrHold() = withHarness(grantMicPermission = false) { harness ->
        val initial = harness.micBounds()
        assertEquals(harness.dp(48f), initial.width, 1f)
        assertEquals(harness.dp(48f), initial.height, 1f)
        val center = initial.center

        // 轻点：无权限时只发权限请求，不建立录音会话。
        val tapTime = SystemClock.uptimeMillis()
        harness.dispatchTouch(MotionEvent.ACTION_DOWN, tapTime, center.x, center.y)
        harness.advance(2)
        harness.dispatchTouch(MotionEvent.ACTION_UP, tapTime, center.x, center.y)
        harness.advance(6)
        assertTrue("tap without permission must not start dictation", harness.sessions.isEmpty())
        assertFalse(harness.controller.state.value.active)

        // 按住超过阈值：同样只请求权限，不进入按住说话。
        val holdTime = SystemClock.uptimeMillis()
        harness.dispatchTouch(MotionEvent.ACTION_DOWN, holdTime, center.x, center.y)
        harness.advance(14)
        harness.dispatchTouch(MotionEvent.ACTION_UP, holdTime, center.x, center.y)
        harness.advance(6)
        assertTrue("hold without permission must not start dictation", harness.sessions.isEmpty())
        assertFalse(harness.controller.state.value.active)
        assertFalse(harness.holdCancelling)
        assertEquals(R.string.speech_dictation, harness.speechDescriptionRes())
    }

    @Test
    fun holdDragOutThenReturnToSafetyZoneStillSendsOnRelease() = withHarness { harness ->
        val center = harness.micBounds().center
        val downTime = SystemClock.uptimeMillis()
        harness.dispatchTouch(MotionEvent.ACTION_DOWN, downTime, center.x, center.y)
        harness.advance(14)
        val session = harness.sessions.last()

        val cancelY = center.y - harness.dp(80f)
        harness.dispatchTouch(MotionEvent.ACTION_MOVE, downTime, center.x, cancelY)
        harness.advance(4)
        assertTrue(harness.holdCancelling)

        harness.dispatchTouch(MotionEvent.ACTION_MOVE, downTime, center.x, center.y)
        harness.advance(4)
        assertFalse(harness.holdCancelling)

        harness.dispatchTouch(MotionEvent.ACTION_UP, downTime, center.x, center.y)
        harness.advance(4)

        assertTrue(session.finished)
        assertFalse(session.canceled)
        session.complete("滑回后再发送")
        harness.advance(6)

        assertEquals(listOf("滑回后再发送"), harness.holdResults)
    }

    private fun withHarness(grantMicPermission: Boolean = true, block: (Harness) -> Unit) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        if (grantMicPermission) {
            shadowOf(activity.application).grantPermissions(Manifest.permission.RECORD_AUDIO)
            shadowOf(activity).grantPermissions(Manifest.permission.RECORD_AUDIO)
        }
        val harness = Harness(activity)
        try {
            harness.advance(20)
            block(harness)
        } finally {
            harness.close()
            controller.pause().stop().destroy()
        }
    }

    private class Harness(val activity: ComponentActivity) {
        val tapResults = mutableListOf<String>()
        val holdResults = mutableListOf<String>()
        val sessions = mutableListOf<FakeStreamSession>()
        var holdCancelling by mutableStateOf(false)
        private val frameClock = BroadcastFrameClock()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        private val recomposer = Recomposer(scope.coroutineContext)

        val controller = run {
            var pending: FakeStreamSession? = null
            SpeechInputController(
                context = activity,
                scope = scope,
                createRecorder = { FakeStreamSession().also { pending = it; sessions += it } },
                recognizeStream = { _, _, _, onReady, onPreview, onEndpoint, _ ->
                    val session = checkNotNull(pending)
                    pending = null
                    session.attach(onReady, onPreview, onEndpoint)
                    session.awaitTranscript()
                },
                loadSettings = { SpeechSettings(recognitionEnabled = true) },
                loadCredentials = { SpeechCredentials(qwenAsr = "test-key", doubaoAsr = "test-key") },
                onHoldResult = holdResults::add,
                onResult = tapResults::add,
            )
        }

        init {
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            val view = ComposeView(activity)
            view.setParentCompositionContext(recomposer)
            view.setContent {
                AgentAppTheme(AppearanceSettings()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.BottomEnd,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.End,
                        ) {
                            SpeechInputFeedback(controller, holdCancelling = holdCancelling)
                            SpeechDictationButton(
                                controller = controller,
                                enabled = true,
                                holdCancelling = holdCancelling,
                                onHoldCancellingChange = { holdCancelling = it },
                            )
                        }
                    }
                }
            }
            activity.setContentView(view)
        }

        fun close() {
            controller.cancel()
            recomposer.cancel()
            scope.cancel()
            shadowOf(Looper.getMainLooper()).idle()
        }

        fun advance(frames: Int) {
            repeat(frames) {
                Snapshot.sendApplyNotifications()
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
                frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
                root().measureAndLayoutForTest()
            }
        }

        fun dp(value: Float): Float = value * root().density.density

        fun dispatchTouch(action: Int, downTime: Long, x: Float, y: Float) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            try {
                root().view.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
            advance(1)
        }

        fun micBounds(descRes: Int = R.string.speech_dictation) =
            requireNotNull(findByDescription(activity.getString(descRes))) {
                "未找到描述为 ${activity.getString(descRes)} 的麦克风节点"
            }.boundsInRoot

        fun speechNode(): SemanticsNode? {
            val descriptions = listOf(
                R.string.speech_dictation,
                R.string.speech_dictation_finish,
                R.string.voice_release_to_send,
                R.string.speech_hold_release_to_cancel,
            ).map(activity::getString)
            return descriptions.firstNotNullOfOrNull { findByDescription(it) }
        }

        fun speechDescriptionRes(): Int {
            val descriptions = listOf(
                R.string.speech_dictation,
                R.string.speech_dictation_finish,
                R.string.voice_release_to_send,
                R.string.speech_hold_release_to_cancel,
            )
            return descriptions.first { findByDescription(activity.getString(it)) != null }
        }

        fun hasText(text: String): Boolean {
            fun find(node: SemanticsNode): Boolean {
                if (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true) {
                    return true
                }
                return node.children.any(::find)
            }
            return find(root().semanticsOwner.unmergedRootSemanticsNode)
        }

        private fun findByDescription(desc: String): SemanticsNode? {
            fun find(node: SemanticsNode): SemanticsNode? {
                if (node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(desc) == true) {
                    return node
                }
                return node.children.firstNotNullOfOrNull(::find)
            }
            return find(root().semanticsOwner.unmergedRootSemanticsNode)
        }

        private fun root(): ViewRootForTest = findRoot(activity.window.decorView) ?: error("未找到 Compose Root")

        private fun findRoot(view: View): ViewRootForTest? {
            if (view is ViewRootForTest) return view
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) {
                    findRoot(view.getChildAt(index))?.let { return it }
                }
            }
            return null
        }
    }

    private class FakeStreamSession : SpeechAudioCapture {
        override val frames = Channel<ByteArray>(Channel.UNLIMITED)
        private val stopSignal = CompletableDeferred<Unit>()
        private val transcript = CompletableDeferred<String>()
        var finished = false
            private set
        var canceled = false
            private set

        fun attach(
            onReady: () -> Unit,
            @Suppress("UNUSED_PARAMETER") onPreview: (String) -> Unit,
            @Suppress("UNUSED_PARAMETER") onEndpoint: () -> Unit,
        ) {
            onReady()
        }

        override suspend fun record(onReady: () -> Unit, onLevel: (Float) -> Unit) {
            onReady()
            try {
                stopSignal.await()
            } finally {
                frames.close()
            }
        }

        fun complete(text: String) {
            if (!canceled) transcript.complete(text)
        }

        suspend fun awaitTranscript(): String = transcript.await()

        override fun finish() {
            finished = true
            stopSignal.complete(Unit)
        }

        override fun cancel() {
            canceled = true
            finish()
            frames.cancel()
        }
    }
}
