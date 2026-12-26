package io.github.qilaiwing.eta.ui.components.chat

import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.agent.userform.UserFormActivityPayload
import io.github.qilaiwing.eta.agent.userform.UserFormAnswer
import io.github.qilaiwing.eta.agent.userform.UserFormCodec
import io.github.qilaiwing.eta.agent.userform.UserFormLiveState
import io.github.qilaiwing.eta.agent.userform.UserFormState
import io.github.qilaiwing.eta.ui.model.AgentChatMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserQuestionOverlayLogicTest {
    private val spec = UserFormCodec.parseSpec(
        """{"title":"选择","questions":[{"id":"q1","question":"选一个","options":[{"id":"a","label":"A"}]}]}""",
    )

    @Test
    fun activeFormOnlyMatchesLatestAwaitingQuestionAndHidesWhileStreamingOrTerminal() {
        val pending = message("run1:call1", spec, status = ToolActivityStatusUi.Success)
        val otherTool = pending.copy(id = "other-tool", toolName = "observe_screen")
        val completed = message(
            "run1:call0",
            spec,
            status = ToolActivityStatusUi.Success,
            payload = UserFormActivityPayload.terminal(
                requestId = "run1:call0",
                state = UserFormState.ANSWERED,
                spec = spec,
                answers = listOf(UserFormAnswer("q1", listOf("a"))),
            ),
        )
        val pendingLive = mapOf("run1:call1" to liveState("run1:call1", UserFormState.PENDING))

        // 非阻塞工具以 Success + pending 载荷表示待填写；展示依据是消息载荷，不要求 Broker 有实时条目。
        assertEquals(
            pending,
            findActiveUserFormMessage(listOf<AgentChatMessageUi>(completed, otherTool, pending), pendingLive),
        )
        assertEquals(
            pending,
            findActiveUserFormMessage(
                listOf<AgentChatMessageUi>(completed, otherTool, pending),
                emptyMap(),
            ),
        )
        // 运行中/思考流式期间绝不弹出可交互表单。
        assertNull(
            findActiveUserFormMessage(
                listOf<AgentChatMessageUi>(completed, otherTool, pending),
                pendingLive,
                isStreaming = true,
            ),
        )
        // 非当前会话的 pending 不传入列表时不会被选中。
        assertNull(findActiveUserFormMessage(listOf<AgentChatMessageUi>(completed, otherTool), pendingLive))
        // 最新一条候选表单已终态时，不回退显示更早的陈旧 pending。
        val olderPending = pending.copy(id = "tool-older", command = pending.command?.replace("run1:call1", "run1:call0"))
        assertNull(
            findActiveUserFormMessage(
                listOf<AgentChatMessageUi>(completed, otherTool, olderPending, completed.copy(id = "tool-newest")),
                emptyMap(),
            ),
        )
        // 表单没有自动超时：payload 仅靠 awaiting_user 状态决定可填写，不依赖时间字段。
        val restoredPending = UserFormActivityPayload.pending(
            requestId = "run1:call1",
            runId = "run1",
            toolCallId = "call1",
            spec = spec,
        )
        val restored = pending.copy(command = restoredPending.encodeBounded())
        assertEquals(restored, findActiveUserFormMessage(listOf(restored), emptyMap()))
        // 非 Success 状态（运行中或运行中断）不作为可交互表单。
        assertNull(findActiveUserFormMessage(listOf(pending.copy(status = ToolActivityStatusUi.Running)), emptyMap()))
        assertNull(findActiveUserFormMessage(listOf(pending.copy(status = ToolActivityStatusUi.Unknown)), emptyMap()))
    }

    @Test
    fun terminalCancelledOrStaleStatesHideFloatingForm() {
        val pending = message("run1:call1", spec, status = ToolActivityStatusUi.Success)
        listOf(
            UserFormState.ANSWERED,
            UserFormState.SKIPPED,
            UserFormState.CANCELLED,
            UserFormState.UNAVAILABLE,
        ).forEach { state ->
            val live = mapOf("run1:call1" to liveState("run1:call1", state))
            assertNull("$state must hide floating form", findActiveUserFormMessage(listOf<AgentChatMessageUi>(pending), live))
        }
        assertNull(
            findActiveUserFormMessage(
                listOf<AgentChatMessageUi>(pending.copy(status = ToolActivityStatusUi.Unknown)),
                mapOf("run1:call1" to liveState("run1:call1", UserFormState.PENDING)),
            ),
        )
        assertNull(
            findActiveUserFormMessage(
                listOf<AgentChatMessageUi>(pending.copy(status = ToolActivityStatusUi.Failed)),
                emptyMap(),
            ),
        )
        assertNull(
            findActiveUserFormMessage(
                listOf<AgentChatMessageUi>(
                    message(
                        "run1:call1",
                        spec,
                        status = ToolActivityStatusUi.Success,
                        payload = UserFormActivityPayload.terminal("run1:call1", UserFormState.ANSWERED, spec),
                    ),
                ),
                emptyMap(),
            ),
        )
    }

    @Test
    fun overlayMaxHeightReservesChromeImeAndWindowFraction() {
        val density = 3f
        // 800dp 高窗口、无 IME、200dp 底部输入区：剩余 800-200-16=584dp，小于 88% 窗口上限 704dp。
        val noIme = computeUserFormOverlayMaxHeight(
            windowHeightPx = 2400,
            imeBottomPx = 0,
            bottomChromeHeightPx = 600,
            density = density,
        )
        assertEquals(584.dp, noIme)

        // 300dp 键盘弹出后：剩余 800 - 300 - 200 - 16 = 284dp，必须收缩以免顶出输入栏。
        val withIme = computeUserFormOverlayMaxHeight(
            windowHeightPx = 2400,
            imeBottomPx = 900,
            bottomChromeHeightPx = 600,
            density = density,
        )
        assertEquals(284.dp, withIme)
        assertTrue(withIme < noIme)
        val totalDp = withIme.value + 900f / density + 600f / density + 16f
        assertTrue("form + ime + chrome must fit window: $totalDp", totalDp <= 800.01f)

        // 无底部 chrome/IME 时受 88% 窗口比例上限约束，保留顶部安全区。
        assertEquals(704.dp, computeUserFormOverlayMaxHeight(2400, 0, 0, density))

        // 极窄/可用空间不足时不产生负高度，也不超过剩余空间。
        val tiny = computeUserFormOverlayMaxHeight(
            windowHeightPx = 900,
            imeBottomPx = 600,
            bottomChromeHeightPx = 500,
            density = density,
        )
        assertEquals(0.dp, tiny)

        // 异常尺寸回退到默认上限，避免首帧测量为 0 时浮层消失。
        assertEquals(360.dp, computeUserFormOverlayMaxHeight(0, 0, 0, density))
        assertEquals(360.dp, computeUserFormOverlayMaxHeight(2400, 900, 600, 0f))
    }

    @Test
    fun overlayMaxHeightAndDragClampReserveMeasuredBrowserHeaderAndTopSafeInset() {
        // 模拟 1080x2400 @420dpi：顶栏安全区 112dp，微缩浏览器 header 48dp（40dp 胶囊 + 8dp 间距），
        // 输入栏净高 94dp，IME 297dp。
        val density = 2.625f
        val topReserveDp = 112f + 16f
        val browserHeaderPx = (48f * density).roundToInt()
        val maxHeight = computeUserFormOverlayMaxHeight(
            windowHeightPx = 2400,
            imeBottomPx = 780,
            bottomChromeHeightPx = 247,
            density = density,
            topReserveDp = topReserveDp,
            browserHeaderHeightPx = browserHeaderPx,
        )
        val expectedDp = (2400f - 780f - 247f - browserHeaderPx - topReserveDp * density) / density
        assertEquals(expectedDp, maxHeight.value, 0.001f)

        // 浏览器 header 必须从表单可用高度中扣除，而不是只靠表单自己覆盖。
        val withoutBrowser = computeUserFormOverlayMaxHeight(
            windowHeightPx = 2400,
            imeBottomPx = 780,
            bottomChromeHeightPx = 247,
            density = density,
            topReserveDp = topReserveDp,
        )
        assertEquals(48f, withoutBrowser.value - maxHeight.value, 0.001f)

        // 拖拽上限跟随同一个 maxHeight：即使继续向上拖也不会把浏览器/表单头压入顶栏安全区。
        val minHeight = computeUserFormMinHeight(maxHeight)
        assertEquals(
            maxHeight.value,
            resizeUserFormHeight(600.dp, -4_000f, density, minHeight, maxHeight).value,
            0.001f,
        )
        assertEquals(
            maxHeight.value,
            clampUserFormHeight(900.dp, minHeight, maxHeight).value,
            0.001f,
        )
    }

    @Test
    fun resizeHeightClampsBetweenMinAndAvailableMaxInDragDirection() {
        // 最小 200dp；可用空间不足时跟随最大高度钳制，保证不压坏标题/操作区。
        assertEquals(200.dp, computeUserFormMinHeight(584.dp))
        assertEquals(150.dp, computeUserFormMinHeight(150.dp))
        assertEquals(0.dp, computeUserFormMinHeight(0.dp))
        assertEquals(200.dp, clampUserFormHeight(60.dp, 200.dp, 584.dp))
        assertEquals(584.dp, clampUserFormHeight(900.dp, 200.dp, 584.dp))
        assertEquals(150.dp, clampUserFormHeight(300.dp, 200.dp, 150.dp))

        // 向上拖（负 delta）变高，向下拖变矮；density=3 时 300px = 100dp。
        assertEquals(300.dp, resizeUserFormHeight(200.dp, -300f, 3f, 200.dp, 584.dp))
        assertEquals(200.dp, resizeUserFormHeight(300.dp, 900f, 3f, 200.dp, 584.dp))
        assertEquals(584.dp, resizeUserFormHeight(500.dp, -900f, 3f, 200.dp, 584.dp))
        assertEquals(584.dp, resizeUserFormHeight(500.dp, -900f, 3f, 200.dp, 584.dp))
        // 键盘导致 maxHeight 小于 minHeight 时整体按 maxHeight 钳制，不把输入栏顶出。
        assertEquals(150.dp, resizeUserFormHeight(150.dp, -300f, 3f, 200.dp, 150.dp))
        // 异常 density 不除零。
        assertEquals(300.dp, resizeUserFormHeight(300.dp, -100f, 0f, 200.dp, 584.dp))
    }

    private fun liveState(requestId: String, state: UserFormState): UserFormLiveState =
        UserFormLiveState(
            requestId = requestId,
            runId = requestId.substringBefore(':'),
            toolCallId = requestId.substringAfter(':'),
            state = state,
            spec = spec,
            answers = if (state == UserFormState.ANSWERED) listOf(UserFormAnswer("q1", listOf("a"))) else emptyList(),
        )

    private fun message(
        requestId: String,
        spec: io.github.qilaiwing.eta.agent.userform.UserFormSpec,
        status: ToolActivityStatusUi,
        payload: UserFormActivityPayload = UserFormActivityPayload.pending(
            requestId = requestId,
            runId = requestId.substringBefore(':'),
            toolCallId = requestId.substringAfter(':'),
            spec = spec,
        ),
    ): ToolActivityMessageUi = ToolActivityMessageUi(
        id = "tool-$requestId",
        toolName = "ask_user_question",
        status = status,
        argumentsSummary = "等待选择 · 1 个问题",
        command = payload.encodeBounded(),
    )
}
