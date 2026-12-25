package io.github.qilaiwing.eta.ui.components.chat

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.userform.PendingInputBroker
import io.github.qilaiwing.eta.agent.userform.UserFormActivityPayload
import io.github.qilaiwing.eta.agent.userform.UserFormAnswer
import io.github.qilaiwing.eta.agent.userform.UserFormCodec
import io.github.qilaiwing.eta.agent.userform.UserFormLiveState
import io.github.qilaiwing.eta.agent.userform.UserFormSpec
import io.github.qilaiwing.eta.agent.userform.UserFormState
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.components.chat.shell.ChatGlassCornerRadius
import io.github.qilaiwing.eta.ui.model.ThinkingMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi
import java.io.File
import java.time.Duration
import kotlin.math.roundToInt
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN")
@LooperMode(LooperMode.Mode.PAUSED)
class UserQuestionCardUiTest {

    private val context = RuntimeEnvironment.getApplication()

    private fun questionCountText(count: Int): String =
        context.resources.getQuantityString(
            R.plurals.trace_arg_ask_user_question_questions,
            count,
            count,
        )

    private fun pendingHeaderSummary(title: String = "需要你的选择", count: Int = 1): String =
        context.getString(R.string.user_form_header_summary, title, questionCountText(count))

    private fun archivedSummary(stateLabel: String, count: Int = 1): String =
        context.getString(R.string.user_form_archived_summary, stateLabel, questionCountText(count))

    @Test
    fun pendingFormIsCollapsedByDefaultAndExpandsOnlyOnHeaderClick() {
        val spec = UserFormCodec.parseSpec(
            """
            {
              "questions": [{
                "id": "q1",
                "question": "早餐想吃什么？",
                "options": [{"id": "youtiao", "label": "油条", "description": "酥脆"}]
              }]
            }
            """.trimIndent(),
        )
        val broker = PendingInputBroker()
        val payload = pendingPayload("run-collapse:call", spec)
        broker.open(payload.requestId, "run-collapse", "call", spec)
        val harness = CardHarness()
        try {
            harness.setContent { CombinedFormContent(message(payload), broker) }
            harness.settle()

            val collapsed = harness.nodes()
            val header = collapsed.nodeWithDescription(pendingHeaderSummary())
            assertNotNull("expected collapsed header", header)
            assertEquals(Role.Button, header!!.role())
            assertEquals(context.getString(R.string.user_form_expand), header.stateDescription())
            assertTrue(collapsed.textValues().contains("需要你的选择 · 1 个问题"))
            assertTrue(collapsed.textValues().contains("待填写"))
            assertFalse(collapsed.textValues().contains("早餐想吃什么？"))
            assertNull(collapsed.nodeWithDescription("提交"))
            assertNull(collapsed.optionNodeOrNull("油条"))
            assertNull(collapsed.nodeWithDescription(context.getString(R.string.user_form_resize_handle)))
            assertEquals(1, collapsed.count { it.description() == context.getString(R.string.user_form_expand) })

            header.click()
            harness.settle()
            val expanded = harness.nodes()
            assertTrue(expanded.textValues().contains("早餐想吃什么？"))
            assertNotNull(expanded.nodeWithDescription("提交"))
            val resizeHandle = expanded.nodeWithDescription(context.getString(R.string.user_form_resize_handle))
            assertNotNull("expanded form must expose a resize drag handle", resizeHandle)
            assertTrue(resizeHandle!!.stateDescription().orEmpty().startsWith("高度 "))
            assertEquals(1, expanded.count { it.description() == "A · 油条 · 酥脆" })
            assertFalse(expanded.textValues().any { it.startsWith("推荐：") })
            assertFalse(expanded.any { it.description()?.contains("推荐") == true })
            assertEquals(1, expanded.count { it.description() == context.getString(R.string.user_form_collapse) })

            // 再次点击标题栏收起，回到一行折叠条。
            expanded.nodeWithDescription(pendingHeaderSummary())!!.click()
            harness.settle()
            val recollapsed = harness.nodes()
            assertFalse(recollapsed.textValues().contains("早餐想吃什么？"))
            assertNull(recollapsed.nodeWithDescription("提交"))
            assertNull(recollapsed.nodeWithDescription(context.getString(R.string.user_form_resize_handle)))
            assertEquals(1, recollapsed.count { it.description() == context.getString(R.string.user_form_expand) })
        } finally {
            harness.close()
        }
    }

    @Test
    fun notificationFocusRequestAutoExpandsOnlyMatchingFormAndReportsHandled() {
        val spec = UserFormCodec.parseSpec(
            """{"questions":[{"id":"q1","question":"早餐想吃什么？","options":[{"id":"a","label":"油条"}]}]}""",
        )
        val broker = PendingInputBroker()
        val payload = pendingPayload("run-focus:call", spec)
        broker.open(payload.requestId, "run-focus", "call", spec)
        var handled = 0
        val focusedHarness = CardHarness()
        try {
            focusedHarness.setContent {
                UserQuestionFormOverlay(
                    message = message(payload),
                    broker = broker,
                    focusRequestId = payload.requestId,
                    onFocusHandled = { handled += 1 },
                )
            }
            focusedHarness.settle()
            val expanded = focusedHarness.nodes()
            assertTrue(expanded.textValues().contains("早餐想吃什么？"))
            assertNotNull(expanded.nodeWithDescription("提交"))
            assertEquals(1, handled)
        } finally {
            focusedHarness.close()
        }

        var mismatchedHandled = 0
        val otherHarness = CardHarness()
        try {
            otherHarness.setContent {
                UserQuestionFormOverlay(
                    message = message(payload),
                    broker = broker,
                    focusRequestId = "run-other:call",
                    onFocusHandled = { mismatchedHandled += 1 },
                )
            }
            otherHarness.settle()
            val collapsed = otherHarness.nodes()
            assertNotNull(collapsed.nodeWithDescription(pendingHeaderSummary()))
            assertFalse(collapsed.textValues().contains("早餐想吃什么？"))
            assertNull(collapsed.nodeWithDescription("提交"))
            assertEquals(0, mismatchedHandled)
        } finally {
            otherHarness.close()
        }
    }

    @Test
    fun submitFoldsOverlayIntoCollapsedSummaryAndExpandsToAnswerDetails() {
        val spec = UserFormCodec.parseSpec(
            """
            {
              "questions": [{
                "id": "q1",
                "question": "早餐想吃什么？",
                "allow_note": false,
                "options": [
                  {"id": "youtiao", "label": "油条", "description": "酥脆"},
                  {"id": "baozi", "label": "包子", "description": "热乎"}
                ]
              }]
            }
            """.trimIndent(),
        )
        val broker = PendingInputBroker()
        val payload = pendingPayload("run-ui:call-ui", spec)
        broker.open(payload.requestId, "run-ui", "call-ui", spec)
        val harness = CardHarness()
        try {
            harness.setContent { CombinedFormContent(message(payload), broker) }
            harness.settle()
            harness.nodes().nodeWithDescription(pendingHeaderSummary())!!.click()
            harness.settle()

            val nodes = harness.nodes()
            assertEquals(1, nodes.textValues().count { it == "早餐想吃什么？" })
            assertTrue(nodes.textValues().contains("此题为必填"))
            assertTrue(nodes.nodeWithDescription("提交")!!.isDisabled())

            val youtiao = nodes.optionNode("油条")
            assertEquals(Role.RadioButton, youtiao.role())
            assertEquals(false, youtiao.selected())
            assertEquals("未选择", youtiao.stateDescription())
            assertEquals("A · 油条 · 酥脆", youtiao.description())
            youtiao.click()
            harness.settle()

            val afterSelect = harness.nodes()
            assertEquals(true, afterSelect.optionNode("油条").selected())
            assertEquals("已选择", afterSelect.optionNode("油条").stateDescription())
            assertFalse(afterSelect.textValues().contains("此题为必填"))
            assertFalse(afterSelect.nodeWithDescription("提交")!!.isDisabled())
            afterSelect.nodeWithDescription("提交")!!.click()
            harness.settle()

            assertFalse(broker.isPending(payload.requestId))
            val state = broker.stateOf(payload.requestId)
            assertEquals(UserFormState.ANSWERED, state?.state)
            assertEquals(listOf("youtiao"), state?.answers?.single()?.selected)

            val collapsed = harness.nodes()
            assertNull(collapsed.nodeWithDescription(pendingHeaderSummary()))
            assertNull(collapsed.nodeWithDescription("提交"))
            assertNull(collapsed.optionNodeOrNull("油条"))
            val summaryTitle = archivedSummary("已提交")
            val summaryHeader = collapsed.nodeWithDescription(summaryTitle)
            assertNotNull("expected collapsed summary header", summaryHeader)
            assertEquals(Role.Button, summaryHeader!!.role())
            assertFalse(collapsed.textValues().contains("油条"))

            // 点击摘要标题栏展开每个问题与答案详情。
            summaryHeader.click()
            harness.settle()
            val expandedSummary = harness.nodes()
            assertTrue(expandedSummary.textValues().contains("早餐想吃什么？"))
            assertTrue(expandedSummary.textValues().any { it.contains("A · 油条") })
            assertNull(expandedSummary.nodeWithDescription("提交"))
            assertNull(expandedSummary.optionNodeOrNull("油条"))

            expandedSummary.nodeWithDescription(summaryTitle)!!.click()
            harness.settle()
            assertFalse(harness.nodes().textValues().contains("油条"))
        } finally {
            harness.close()
        }
    }

    @Test
    fun pendingStreamEntryIsHiddenWhileOverlayCarriesInteraction() {
        val spec = UserFormCodec.parseSpec(
            """{"questions":[{"id":"q1","question":"选一个","options":[{"id":"a","label":"A"}]}]}""",
        )
        val broker = PendingInputBroker()
        val payload = pendingPayload("run-stream:call", spec)
        broker.open(payload.requestId, "run-stream", "call", spec)
        val harness = CardHarness()
        try {
            harness.setContent {
                UserQuestionMessageItem(message = message(payload), broker = broker)
            }
            harness.settle()
            val streamNodes = harness.nodes()
            assertTrue(streamNodes.none { it.hasClickAction() })
            assertFalse(streamNodes.textValues().contains("选一个"))
            assertFalse(streamNodes.textValues().any { it.contains("候选表单") })
        } finally {
            harness.close()
        }
        val harness2 = CardHarness()
        try {
            harness2.setContent {
                UserQuestionMessageItem(message = message(payload), broker = broker)
            }
            harness2.settle()
            broker.submit(payload.requestId, listOf(UserFormAnswer("q1", listOf("a"))))
            harness2.settle()
            val nodes = harness2.nodes()
            val summaryTitle = archivedSummary("已提交")
            assertNotNull(nodes.nodeWithDescription(summaryTitle))
            assertFalse(nodes.textValues().contains("A"))
            nodes.nodeWithDescription(summaryTitle)!!.click()
            harness2.settle()
            assertTrue(harness2.nodes().textValues().any { it.contains("A") })
        } finally {
            harness2.close()
        }
    }

    @Test
    fun multiSelectOtherInputNoteSurviveCollapseAndExpandThenSubmit() {
        val spec = UserFormCodec.parseSpec(
            """
            {
              "title": "点餐",
              "submit_label": "就这些",
              "questions": [{
                "id": "q1",
                "header": "主食",
                "question": "想吃什么？",
                "description": "最多选两样",
                "multi_select": true,
                "allow_other": true,
                "allow_note": true,
                "required": true,
                "max_selections": 2,
                "options": [
                  {"id": "a", "label": "拉面"},
                  {"id": "b", "label": "米饭"},
                  {"id": "c", "label": "饺子"}
                ]
              }]
            }
            """.trimIndent(),
        )
        val broker = PendingInputBroker()
        val payload = pendingPayload("run-multi:call-multi", spec)
        broker.open(payload.requestId, "run-multi", "call-multi", spec)
        val harness = CardHarness()
        try {
            harness.setContent { CombinedFormContent(message(payload), broker) }
            harness.settle()
            val headerSummary = pendingHeaderSummary("点餐", 1)
            harness.nodes().nodeWithDescription(headerSummary)!!.click()
            harness.settle()

            assertTrue(harness.nodes().textValues().contains("已选 0/2 项"))
            harness.nodes().optionNode("拉面").click()
            harness.settle()
            harness.nodes().optionNode("米饭").click()
            harness.settle()
            val nodes = harness.nodes()
            assertTrue(nodes.textValues().contains("已选 2/2 项"))
            val dumpling = nodes.optionNode("饺子")
            assertEquals(Role.Checkbox, dumpling.role())
            assertTrue(dumpling.isDisabled())
            assertEquals("已达到最多选择数", dumpling.stateDescription())

            nodes.nodeWithDescription("其他")!!.click()
            harness.settle()
            harness.nodes().inputNode("输入你的答案").setText("多加辣")
            harness.settle()
            harness.nodes().nodeWithDescription("添加备注")!!.click()
            harness.settle()
            harness.nodes().inputNode("备注（可选）").setText("不要香菜")
            harness.settle()

            // 编辑中收起再展开：已选、其他输入与备注必须完整保留。
            harness.nodes().nodeWithDescription(headerSummary)!!.click()
            harness.settle()
            val collapsedAfterEdit = harness.nodes()
            assertEquals(
                context.getString(R.string.user_form_expand),
                collapsedAfterEdit.nodeWithDescription(headerSummary)!!.stateDescription(),
            )
            assertNull(collapsedAfterEdit.nodeWithDescription("就这些"))
            assertNull(harness.nodes().inputNodeOrNull("输入你的答案"))
            assertFalse(harness.nodes().textValues().contains("想吃什么？"))

            harness.nodes().nodeWithDescription(headerSummary)!!.click()
            harness.settle()
            val restored = harness.nodes()
            assertEquals(true, restored.optionNode("拉面").selected())
            assertEquals(true, restored.optionNode("米饭").selected())
            assertEquals("多加辣", restored.inputNode("输入你的答案").editableText())
            assertEquals("不要香菜", restored.inputNode("备注（可选）").editableText())
            assertFalse(restored.nodeWithDescription("就这些")!!.isDisabled())

            restored.nodeWithDescription("就这些")!!.click()
            harness.settle()
            assertFalse(broker.isPending(payload.requestId))
            val answer = broker.stateOf(payload.requestId)?.answers?.single()
            assertEquals(listOf("a", "b"), answer?.selected)
            assertEquals("多加辣", answer?.otherText)
            assertEquals("不要香菜", answer?.note)

            // 抽样摘要默认折叠，展开后复用任务清单风格逐题展示答案。
            val collapsed = harness.nodes()
            val summaryTitle = archivedSummary("已提交")
            val summaryHeader = collapsed.nodeWithDescription(summaryTitle)
            assertNotNull(summaryHeader)
            assertFalse(collapsed.textValues().any { it.contains("多加辣") })
            summaryHeader!!.click()
            harness.settle()
            val detailTexts = harness.nodes().textValues()
            assertTrue(detailTexts.contains("想吃什么？"))
            assertTrue(
                detailTexts.any {
                    it.contains("A · 拉面") &&
                        it.contains("B · 米饭") &&
                        it.contains("其他：多加辣") &&
                        it.contains("备注：不要香菜")
                },
            )
            assertNull(harness.nodes().nodeWithDescription("就这些"))
        } finally {
            harness.close()
        }
    }

    @Test
    fun skipAndCancelCollapseToTaskListStyleSummaryAndStillExpandDetails() {
        val spec = UserFormCodec.parseSpec(
            """{"questions":[{"id":"q1","question":"继续吗？","options":[{"id":"a","label":"继续"}]}]}""",
        )
        val skipBroker = PendingInputBroker()
        val skipPayload = pendingPayload("run-skip:call", spec)
        skipBroker.open(skipPayload.requestId, "run-skip", "call", spec)
        val skipHarness = CardHarness()
        try {
            skipHarness.setContent { CombinedFormContent(message(skipPayload), skipBroker) }
            skipHarness.settle()
            skipHarness.nodes().nodeWithDescription(pendingHeaderSummary())!!.click()
            skipHarness.settle()
            skipHarness.nodes().nodeWithDescription("跳过")!!.click()
            skipHarness.settle()
            assertEquals(UserFormState.SKIPPED, skipBroker.stateOf(skipPayload.requestId)?.state)
            val nodes = skipHarness.nodes()
            assertNull(nodes.nodeWithDescription("提交"))
            assertNull(nodes.nodeWithDescription("跳过"))
            val summaryTitle = archivedSummary("已跳过")
            assertNotNull(nodes.nodeWithDescription(summaryTitle))
            assertFalse(nodes.textValues().contains("你跳过了这次提问"))
            nodes.nodeWithDescription(summaryTitle)!!.click()
            skipHarness.settle()
            val expanded = skipHarness.nodes()
            assertTrue(expanded.textValues().contains("继续吗？"))
            assertTrue(expanded.textValues().contains("你跳过了这次提问"))
            assertNull(expanded.nodeWithDescription("提交"))
            assertNull(expanded.optionNodeOrNull("继续"))
        } finally {
            skipHarness.close()
        }

        val cancelBroker = PendingInputBroker()
        val cancelPayload = pendingPayload("run-cancel:call", spec)
        cancelBroker.open(cancelPayload.requestId, "run-cancel", "call", spec)
        val cancelHarness = CardHarness()
        try {
            cancelHarness.setContent { CombinedFormContent(message(cancelPayload), cancelBroker) }
            cancelHarness.settle()
            cancelHarness.nodes().nodeWithDescription(pendingHeaderSummary())!!.click()
            cancelHarness.settle()
            cancelHarness.nodes().nodeWithDescription("停止追问，不停止任务")!!.click()
            cancelHarness.settle()
            assertEquals(UserFormState.CANCELLED, cancelBroker.stateOf(cancelPayload.requestId)?.state)
            val nodes = cancelHarness.nodes()
            val summaryTitle = archivedSummary("已取消")
            assertNotNull(nodes.nodeWithDescription(summaryTitle))
            nodes.nodeWithDescription(summaryTitle)!!.click()
            cancelHarness.settle()
            assertTrue(cancelHarness.nodes().textValues().contains("你取消了这次提问"))
            assertNull(cancelHarness.nodes().nodeWithDescription("提交"))
        } finally {
            cancelHarness.close()
        }
    }

    @Test
    fun interruptedRestartedPendingFormIsMutedSummaryExpandableAndNonInteractive() {
        val spec = UserFormCodec.parseSpec(
            """{"questions":[{"id":"q1","question":"选一个","options":[{"id":"a","label":"A"}]}]}""",
        )
        val payload = pendingPayload("run-restart:call", spec)
        val broker = PendingInputBroker()
        val harness = CardHarness()
        try {
            harness.setContent {
                CombinedFormContent(
                    message = message(payload, status = ToolActivityStatusUi.Unknown),
                    broker = broker,
                )
            }
            harness.settle()
            val nodes = harness.nodes()
            assertNull(nodes.nodeWithDescription(pendingHeaderSummary()))
            val summaryTitle = archivedSummary("不可用")
            assertNotNull(nodes.nodeWithDescription(summaryTitle))
            assertNull(nodes.nodeWithDescription("提交"))
            assertNull(nodes.nodeWithDescription("跳过"))
            assertNull(nodes.optionNodeOrNull("A"))
            nodes.nodeWithDescription(summaryTitle)!!.click()
            harness.settle()
            val expanded = harness.nodes()
            assertTrue(expanded.textValues().contains("选一个"))
            assertTrue(expanded.textValues().contains("此提问已中断或当前环境不可用"))
            assertNull(expanded.nodeWithDescription("提交"))
        } finally {
            harness.close()
        }
    }

    @Test
    fun restoredPendingFormWithoutBrokerCanStillBeFilledAndSubmitted() {
        val spec = UserFormCodec.parseSpec(
            """{"questions":[{"id":"q1","question":"选一个","options":[{"id":"a","label":"A"}]}]}""",
        )
        // 进程重启后 Broker 为空，仍可从消息 payload 恢复填写并提交。
        val payload = pendingPayload("run-restored:call", spec)
        val broker = PendingInputBroker()
        val harness = CardHarness()
        try {
            harness.setContent { CombinedFormContent(message(payload), broker) }
            harness.settle()
            assertNotNull(harness.nodes().nodeWithDescription(pendingHeaderSummary()))
            harness.nodes().nodeWithDescription(pendingHeaderSummary())!!.click()
            harness.settle()
            harness.nodes().optionNode("A").click()
            harness.settle()
            harness.nodes().nodeWithDescription("提交")!!.click()
            harness.settle()
            assertEquals(UserFormState.ANSWERED, broker.stateOf(payload.requestId)?.state)
            val summaryTitle = archivedSummary("已提交")
            assertNotNull(harness.nodes().nodeWithDescription(summaryTitle))
        } finally {
            harness.close()
        }
    }

    @Test
    fun unavailablePayloadStillRendersMutedExpandableSummary() {
        val spec = UserFormCodec.parseSpec(
            """{"questions":[{"id":"q1","question":"不可用问题","options":[{"id":"a","label":"A"}]}]}""",
        )
        val payload = UserFormActivityPayload.terminal(
            requestId = "run-unavailable:call",
            state = UserFormState.UNAVAILABLE,
            spec = spec,
            message = "当前环境无法向用户提问",
            runId = "run-unavailable",
            toolCallId = "call",
        )
        val broker = PendingInputBroker()
        val harness = CardHarness()
        try {
            harness.setContent { CombinedFormContent(message(payload), broker) }
            harness.settle()
            val nodes = harness.nodes()
            assertNull(nodes.nodeWithDescription(pendingHeaderSummary()))
            val summaryTitle = archivedSummary("不可用")
            val summaryHeader = nodes.nodeWithDescription(summaryTitle)
            assertNotNull(summaryHeader)
            assertNull(nodes.nodeWithDescription("提交"))
            summaryHeader!!.click()
            harness.settle()
            assertTrue(harness.nodes().textValues().contains("不可用问题"))
            assertTrue(harness.nodes().textValues().contains("此提问已中断或当前环境不可用"))
        } finally {
            harness.close()
        }
    }

    @Test
    fun accessibilitySemanticsCoverHeaderRolesStateDescriptionsAndButtons() {
        val spec = UserFormCodec.parseSpec(
            """
            {
              "questions": [
                {
                  "id": "q1",
                  "question": "单选",
                  "options": [{"id": "a", "label": "咖啡", "description": "现磨"}]
                },
                {
                  "id": "q2",
                  "question": "多选",
                  "required": false,
                  "multi_select": true,
                  "allow_note": true,
                  "options": [{"id": "b", "label": "茶"}]
                }
              ]
            }
            """.trimIndent(),
        )
        val broker = PendingInputBroker()
        val payload = pendingPayload("run-a11y:call", spec)
        broker.open(payload.requestId, "run-a11y", "call", spec)
        val harness = CardHarness()
        try {
            harness.setContent { CombinedFormContent(message(payload), broker) }
            harness.settle()
            val header = harness.nodes().nodeWithDescription(pendingHeaderSummary(count = 2))!!
            assertEquals(Role.Button, header.role())
            assertEquals(context.getString(R.string.user_form_expand), header.stateDescription())
            header.click()
            harness.settle()
            val nodes = harness.nodes()
            assertEquals(
                context.getString(R.string.user_form_collapse),
                nodes.nodeWithDescription(pendingHeaderSummary(count = 2))!!.stateDescription(),
            )
            val radio = nodes.optionNode("咖啡")
            assertEquals(Role.RadioButton, radio.role())
            assertEquals("A · 咖啡 · 现磨", radio.description())
            assertEquals("未选择", radio.stateDescription())
            val checkbox = nodes.optionNode("茶")
            assertEquals(Role.Checkbox, checkbox.role())
            assertEquals("A · 茶", checkbox.description())
            assertEquals("未选择", checkbox.stateDescription())

            val submit = nodes.nodeWithDescription("提交")!!
            assertEquals(Role.Button, submit.role())
            assertTrue(submit.isDisabled())
            val skip = nodes.nodeWithDescription("跳过")!!
            assertEquals(Role.Button, skip.role())
            val cancel = nodes.nodeWithDescription("停止追问，不停止任务")!!
            assertEquals(Role.Button, cancel.role())
            val addNote = nodes.nodeWithDescription("添加备注")!!
            assertEquals(Role.Button, addNote.role())
        } finally {
            harness.close()
        }
    }

    @Test
    fun malformedCommandFallsBackSafely() {
        val broker = PendingInputBroker()
        val harness = CardHarness()
        try {
            harness.setContent {
                Column(modifier = Modifier.fillMaxSize()) {
                    val malformed = ToolActivityMessageUi(
                        id = "malformed-1",
                        toolName = "ask_user_question",
                        status = ToolActivityStatusUi.Failed,
                        argumentsSummary = "等待选择",
                        command = "{broken-json",
                    )
                    UserQuestionMessageItem(message = malformed, broker = broker)
                    UserQuestionFormOverlay(message = malformed, broker = broker)
                }
            }
            harness.settle()
            val texts = harness.nodes().textValues()
            assertEquals(1, texts.count { it == "无法显示此提问" })
            assertEquals(1, texts.count { it == "问题数据缺失或无效。" })
        } finally {
            harness.close()
        }
    }

    @Test
    fun darkModeNarrowScreenAndLongTextExpandSubmitAndFold() {
        val longQuestion = "请问你更倾向于下面哪一种安排？".repeat(10).take(120)
        val longLabel = "非常长的选项名称".repeat(8).take(60)
        val longDescription = "这是一段很长的选项说明".repeat(12).take(180)
        val longReason = "长推荐理由说明".repeat(20).take(400)
        val spec = UserFormCodec.parseSpec(
            """
            {
              "title": "窄屏与长文本",
              "questions": [{
                "id": "q1",
                "question": "$longQuestion",
                "description": "请选择一个适合当前目标的方案。",
                "recommended_option_id": "a",
                "recommendation_reason": "$longReason",
                "options": [
                  {"id": "a", "label": "$longLabel", "description": "$longDescription"},
                  {"id": "b", "label": "短选项"}
                ]
              }]
            }
            """.trimIndent(),
        )
        val broker = PendingInputBroker()
        val payload = pendingPayload("run-narrow:call", spec)
        broker.open(payload.requestId, "run-narrow", "call", spec)
        val harness = CardHarness()
        try {
            harness.setContent(
                themeMode = AppearanceThemeMode.DARK,
                widthDp = 320,
            ) {
                CombinedFormContent(message(payload), broker)
            }
            harness.settle()
            val headerSummary = pendingHeaderSummary("窄屏与长文本", 1)
            harness.nodes().nodeWithDescription(headerSummary)!!.click()
            harness.settle()
            val nodes = harness.nodes()
            assertTrue(nodes.textValues().any { it.contains("请问你更倾向于") })
            assertTrue(nodes.textValues().any { it.contains("推荐理由：$longReason") })
            assertTrue(nodes.optionNode(longLabel).description().orEmpty().contains("推荐"))
            nodes.optionNode(longLabel).click()
            harness.settle()
            val submit = harness.nodes().nodeWithDescription("提交")
            assertNotNull(submit)
            assertFalse(submit!!.isDisabled())
            submit.click()
            harness.settle()
            assertEquals(UserFormState.ANSWERED, broker.stateOf(payload.requestId)?.state)
            assertEquals(listOf("a"), broker.stateOf(payload.requestId)?.answers?.single()?.selected)
            val summaryNodes = harness.nodes()
            val summaryTitle = archivedSummary("已提交", 1)
            assertNotNull(summaryNodes.nodeWithDescription(summaryTitle))
            summaryNodes.nodeWithDescription(summaryTitle)!!.click()
            harness.settle()
            assertTrue(harness.nodes().textValues().any { it.contains("A · $longLabel") })
        } finally {
            harness.close()
        }
    }

    @Test
    fun boundedOverlayCollapsedSmallExpandsWithinMaxHeightAndFocusStaysVisible() {
        val spec = UserFormCodec.parseSpec(
            """
            {
              "title": "滚动测试",
              "questions": [
                {
                  "id": "q1",
                  "question": "第一题",
                  "allow_other": false,
                  "options": [{"id": "a", "label": "选项 A"}]
                },
                {
                  "id": "q2",
                  "question": "第二题（可选）",
                  "required": false,
                  "allow_other": true
                }
              ]
            }
            """.trimIndent(),
        )
        val broker = PendingInputBroker()
        val payload = pendingPayload("run-scroll:call", spec)
        broker.open(payload.requestId, "run-scroll", "call", spec)
        val maxHeight = mutableStateOf(150.dp)
        val harness = CardHarness()
        try {
            harness.setContent {
                Box(
                    modifier = Modifier
                        .width(320.dp)
                        .onGloballyPositioned { coords ->
                            harness.overlayBounds = coords.boundsInRoot()
                            harness.overlayHeightPx = coords.size.height
                        },
                ) {
                    UserQuestionFormOverlay(
                        message = message(payload),
                        broker = broker,
                        maxHeight = maxHeight.value,
                    )
                }
            }
            harness.settle()
            val collapsedCapPx = (56f * harness.density).roundToInt()
            assertTrue(
                "collapsed overlay height ${harness.overlayHeightPx} should stay compact",
                harness.overlayHeightPx in 1..collapsedCapPx,
            )
            val headerSummary = pendingHeaderSummary("滚动测试", 2)
            assertNotNull(harness.nodes().nodeWithDescription(headerSummary))
            assertNull(harness.nodes().nodeWithDescription("提交"))

            harness.nodes().nodeWithDescription(headerSummary)!!.click()
            harness.settle()
            val maxPx = (maxHeight.value.value * harness.density).roundToInt()
            assertTrue("expanded overlay height ${harness.overlayHeightPx} should be bounded by $maxPx", harness.overlayHeightPx in 1..maxPx)
            assertNotNull(harness.nodes().nodeWithDescription("提交"))
            assertNotNull(harness.nodes().nodeWithDescription("跳过"))

            harness.nodes().optionNode("选项 A").click()
            harness.settle()
            harness.nodes().nodeWithDescription("其他")!!.click()
            harness.settle()
            val input = harness.nodes().inputNode("输入你的答案")
            input.setText("靠近键盘的输入")
            harness.settle()
            assertEquals(
                "靠近键盘的输入",
                harness.nodes().inputNode("输入你的答案").editableText(),
            )

            val bounds = harness.overlayBounds
            assertNotNull(bounds)
            val inputBounds = harness.nodes().inputNode("输入你的答案").boundsInRoot
            assertTrue(
                "input bottom ${inputBounds.bottom} should stay inside overlay ${bounds!!.bottom}",
                inputBounds.bottom <= bounds.bottom + 2f && inputBounds.top >= bounds.top - 2f,
            )

            // 模拟键盘弹出后可用高度骤减：展开表单收缩但仍保留操作区与输入内容。
            maxHeight.value = 96.dp
            harness.settle()
            val shrunkMaxPx = (maxHeight.value.value * harness.density).roundToInt()
            assertTrue(harness.overlayHeightPx in 1..shrunkMaxPx)
            assertNotNull(harness.nodes().nodeWithDescription("提交"))
            val inputAfterShrink = harness.nodes().inputNode("输入你的答案")
            assertEquals("靠近键盘的输入", inputAfterShrink.editableText())
            harness.nodes().nodeWithDescription("提交")!!.click()
            harness.settle()
            assertEquals(UserFormState.ANSWERED, broker.stateOf(payload.requestId)?.state)
            val answer = broker.stateOf(payload.requestId)?.answers
            assertEquals(
                "all=$answer",
                "靠近键盘的输入",
                answer?.firstOrNull { it.questionId == "q2" }?.otherText,
            )
        } finally {
            harness.close()
        }
    }

    @Test
    fun newPendingRequestDefaultsCollapsedWhileDraftSurvivesRecomposition() {
        val firstSpec = UserFormCodec.parseSpec(
            """{"title":"第一表单","questions":[{"id":"q1","question":"第一题"}]}""",
        )
        val secondSpec = UserFormCodec.parseSpec(
            """{"title":"第二表单","questions":[{"id":"q1","question":"第二题"}]}""",
        )
        val broker = PendingInputBroker()
        val firstPayload = pendingPayload("run-first:call", firstSpec)
        val secondPayload = pendingPayload("run-second:call", secondSpec)
        broker.open(firstPayload.requestId, "run-first", "call", firstSpec)
        broker.open(secondPayload.requestId, "run-second", "call", secondSpec)
        val currentMessage = mutableStateOf(message(firstPayload))
        val harness = CardHarness()
        try {
            harness.setContent {
                UserQuestionFormOverlay(
                    message = currentMessage.value,
                    broker = broker,
                )
            }
            harness.settle()
            harness.nodes().nodeWithDescription(pendingHeaderSummary("第一表单", 1))!!.click()
            harness.settle()
            harness.nodes().nodeWithDescription("其他")!!.click()
            harness.settle()
            harness.nodes().inputNode("输入你的答案").setText("草稿内容")
            harness.settle()
            // 外部重组（同 requestId）不丢失展开状态与草稿。
            currentMessage.value = message(firstPayload)
            harness.settle()
            assertEquals("草稿内容", harness.nodes().inputNode("输入你的答案").editableText())

            // 新 pending 请求使用新的 requestId，默认回到折叠态。
            currentMessage.value = message(secondPayload)
            harness.settle()
            val nodes = harness.nodes()
            val secondHeader = nodes.nodeWithDescription(pendingHeaderSummary("第二表单", 1))
            assertNotNull(secondHeader)
            assertEquals(context.getString(R.string.user_form_expand), secondHeader!!.stateDescription())
            assertFalse(nodes.textValues().contains("第二题"))
            assertNull(nodes.inputNodeOrNull("输入你的答案"))
        } finally {
            harness.close()
        }
    }

    @Test
    fun recommendationBadgesReasonLettersAndSelectionSemanticsDoNotAutoSelect() {
        val spec = UserFormCodec.parseSpec(
            """
            {
              "title": "方案选择",
              "questions": [{
                "id": "q1",
                "question": "采用哪个部署方案？",
                "description": "当前迭代时间有限，需要在上线速度与长期维护成本之间取舍。",
                "recommended_option_id": "b",
                "recommendation_reason": "当前迭代时间有限，B 在风险与交付速度之间最均衡。",
                "options": [
                  {"id": "a", "label": "方案 A 快速上线", "description": "改动小，但后续扩展成本高。"},
                  {"id": "b", "label": "方案 B 分阶段迁移", "description": "改动稍大，但风险和回滚更可控。"},
                  {"id": "c", "label": "方案 C 全面重写", "description": "长期最干净，但耗时最长。"}
                ]
              }]
            }
            """.trimIndent(),
        )
        val broker = PendingInputBroker()
        val payload = pendingPayload("run-recommend:call", spec)
        broker.open(payload.requestId, "run-recommend", "call", spec)
        val harness = CardHarness()
        try {
            harness.setContent { CombinedFormContent(message(payload), broker) }
            harness.settle()
            harness.nodes().nodeWithDescription(pendingHeaderSummary("方案选择"))!!.click()
            harness.settle()
            val nodes = harness.nodes()
            val optionA = nodes.optionNode("方案 A 快速上线")
            val optionB = nodes.optionNode("方案 B 分阶段迁移")
            val optionC = nodes.optionNode("方案 C 全面重写")
            assertEquals("A · 方案 A 快速上线 · 改动小，但后续扩展成本高。", optionA.description())
            assertEquals(
                "B · 方案 B 分阶段迁移 · 改动稍大，但风险和回滚更可控。 · 推荐",
                optionB.description(),
            )
            assertEquals("C · 方案 C 全面重写 · 长期最干净，但耗时最长。", optionC.description())
            assertEquals(
                1,
                nodes.count { it.description()?.contains(context.getString(R.string.user_form_recommended)) == true },
            )
            // 字母徽章纯视觉，不重复读出；字母已合并进选项 contentDescription（合并语义树验证读屏视图）。
            val mergedNodes = harness.mergedNodes()
            assertTrue(mergedNodes.textValues().none { it == "A" || it == "B" || it == "C" })
            assertTrue(
                mergedNodes.none { it.description() == "A" || it.description() == "B" || it.description() == "C" },
            )
            assertTrue(nodes.textValues().contains("推荐：B · 方案 B 分阶段迁移"))
            assertTrue(
                nodes.textValues().contains(
                    "推荐理由：当前迭代时间有限，B 在风险与交付速度之间最均衡。",
                ),
            )
            // 推荐只是提示，不自动替用户选中；初始仍为未选择且必填未满足不可提交。
            assertEquals(false, optionB.selected())
            assertEquals("未选择", optionB.stateDescription())
            assertTrue(nodes.nodeWithDescription("提交")!!.isDisabled())

            // 先选非推荐项，再改选推荐项；推荐标记始终保持。
            optionA.click()
            harness.settle()
            val afterA = harness.nodes()
            assertEquals(true, afterA.optionNode("方案 A 快速上线").selected())
            assertEquals(false, afterA.optionNode("方案 B 分阶段迁移").selected())
            assertTrue(afterA.optionNode("方案 B 分阶段迁移").description().orEmpty().contains("推荐"))
            afterA.optionNode("方案 B 分阶段迁移").click()
            harness.settle()
            val afterB = harness.nodes()
            assertEquals(false, afterB.optionNode("方案 A 快速上线").selected())
            assertEquals(true, afterB.optionNode("方案 B 分阶段迁移").selected())
            assertFalse(afterB.nodeWithDescription("提交")!!.isDisabled())
            afterB.nodeWithDescription("提交")!!.click()
            harness.settle()
            assertEquals(UserFormState.ANSWERED, broker.stateOf(payload.requestId)?.state)
            assertEquals(listOf("b"), broker.stateOf(payload.requestId)?.answers?.single()?.selected)

            val summaryTitle = archivedSummary("已提交")
            val summaryHeader = harness.nodes().nodeWithDescription(summaryTitle)
            assertNotNull(summaryHeader)
            summaryHeader!!.click()
            harness.settle()
            val detailTexts = harness.nodes().textValues()
            assertTrue(detailTexts.any { it.contains("B · 方案 B 分阶段迁移") })
            assertFalse(detailTexts.any { it.contains("A · 方案 A 快速上线") })
        } finally {
            harness.close()
        }
    }

    @Test
    fun pendingFormRestoresFromPersistedPayloadWithoutBrokerEntryAndNotifiesResolver() {
        val spec = UserFormCodec.parseSpec(
            """
            {
              "title": "重启恢复",
              "questions": [{
                "id": "q1",
                "question": "继续吗？",
                "options": [{"id": "a", "label": "继续"}, {"id": "b", "label": "暂停"}]
              }]
            }
            """.trimIndent(),
        )
        val payload = pendingPayload("run-restart-ok:call", spec)
        // 模拟进程重启/切换会话后 Broker 内存为空，仅持久化消息载荷仍在。
        val broker = PendingInputBroker()
        var resolved: UserFormLiveState? = null
        val harness = CardHarness()
        try {
            harness.setContent {
                Column(modifier = Modifier.fillMaxSize()) {
                    UserQuestionMessageItem(message = message(payload), broker = broker)
                    UserQuestionFormOverlay(
                        message = message(payload),
                        broker = broker,
                        onResolved = { resolved = it },
                    )
                }
            }
            harness.settle()
            assertTrue(broker.isPending(payload.requestId))
            val headerSummary = pendingHeaderSummary("重启恢复", 1)
            harness.nodes().nodeWithDescription(headerSummary)!!.click()
            harness.settle()
            harness.nodes().optionNode("继续").click()
            harness.settle()
            harness.nodes().nodeWithDescription("提交")!!.click()
            harness.settle()
            assertEquals(UserFormState.ANSWERED, resolved?.state)
            assertEquals(listOf("a"), resolved?.answers?.single()?.selected)
            assertEquals(UserFormState.ANSWERED, broker.stateOf(payload.requestId)?.state)
            val summaryTitle = archivedSummary("已提交", 1)
            assertNotNull(harness.nodes().nodeWithDescription(summaryTitle))
        } finally {
            harness.close()
        }
    }

    @Test
    fun expandedFormResizeHandleDragsClampsAndRemembersHeight() {
        val optionSpecs = (1..8).joinToString(",") { index ->
            """{"id":"o$index","label":"方案 $index","description":"这是第 $index 个方案的详细说明，用来撑开可滚动内容。"}"""
        }
        val spec = UserFormCodec.parseSpec(
            """
            {
              "title": "拉伸测试",
              "questions": [{
                "id": "q1",
                "question": "请选择一个方案？",
                "options": [$optionSpecs]
              }]
            }
            """.trimIndent(),
        )
        val payload = pendingPayload("run-resize:call", spec)
        val nextPayload = pendingPayload("run-resize-next:call", spec)
        val broker = PendingInputBroker()
        broker.open(payload.requestId, "run-resize", "call", spec)
        broker.open(nextPayload.requestId, "run-resize-next", "call", spec)
        val maxHeight = mutableStateOf(520.dp)
        val currentMessage = mutableStateOf(message(payload))
        val harness = CardHarness()
        try {
            harness.setContent {
                Box(
                    modifier = Modifier
                        .width(320.dp)
                        .onGloballyPositioned { coords ->
                            harness.overlayBounds = coords.boundsInRoot()
                            harness.overlayHeightPx = coords.size.height
                        },
                ) {
                    UserQuestionFormOverlay(
                        message = currentMessage.value,
                        broker = broker,
                        maxHeight = maxHeight.value,
                    )
                }
            }
            harness.settle()
            val headerSummary = pendingHeaderSummary("拉伸测试", 1)
            val handleDescription = context.getString(R.string.user_form_resize_handle)
            harness.nodes().nodeWithDescription(headerSummary)!!.click()
            harness.settle()

            val density = harness.density
            val defaultMaxPx = (UserFormCardStyle.DEFAULT_EXPANDED_MAX_HEIGHT.value * density).roundToInt()
            val maxPx = (maxHeight.value.value * density).roundToInt()
            assertTrue(
                "default expanded height ${harness.overlayHeightPx} should stay within default cap $defaultMaxPx",
                harness.overlayHeightPx in 1..(defaultMaxPx + 4),
            )
            val handle = harness.nodes().nodeWithDescription(handleDescription)
            assertNotNull("expected drag handle when expanded", handle)

            // 向上拖动变高（实时调整），内部问题区仍可滚动，操作区固定可见。
            val beforeDrag = harness.overlayHeightPx
            harness.drag(handle!!, deltaY = -80f * density)
            val afterUp = harness.overlayHeightPx
            assertTrue(
                "drag up should grow form height: before=$beforeDrag after=$afterUp",
                afterUp > beforeDrag + (40f * density).toInt(),
            )
            assertTrue("drag must stay bounded by maxHeight: $afterUp > $maxPx", afterUp <= maxPx + 4)
            assertNotNull(harness.nodes().nodeWithDescription("提交"))
            assertNotNull(harness.nodes().nodeWithDescription("跳过"))
            assertTrue(
                "question content area must remain vertically scrollable after resize",
                harness.nodes().any { it.config.getOrNull(SemanticsActions.ScrollBy) != null },
            )

            // 收起/再展开后记住用户拖拽高度；折叠条保持紧凑。
            harness.nodes().nodeWithDescription(headerSummary)!!.click()
            harness.settle()
            assertTrue(
                "collapsed bar should stay compact",
                harness.overlayHeightPx <= (56f * density).roundToInt(),
            )
            harness.nodes().nodeWithDescription(headerSummary)!!.click()
            harness.settle()
            assertTrue(
                "resized height should survive collapse/expand: expected~$afterUp got ${harness.overlayHeightPx}",
                kotlin.math.abs(harness.overlayHeightPx - afterUp) <= 6,
            )

            // 向下拖到底钳制到最小高度 200dp（不会压坏标题与操作区）。
            val handleAgain = harness.nodes().nodeWithDescription(handleDescription)!!
            harness.drag(handleAgain, deltaY = 2_000f)
            val minPx = (UserFormCardStyle.MIN_DRAG_HEIGHT.value * density).roundToInt()
            assertTrue(
                "drag down should clamp near min $minPx, got ${harness.overlayHeightPx}",
                kotlin.math.abs(harness.overlayHeightPx - minPx) <= 8,
            )
            assertNotNull(harness.nodes().nodeWithDescription("提交"))
            assertNotNull(harness.nodes().nodeWithDescription("跳过"))

            // 新 requestId 使用默认展开高度，不继承上一个表单的拖拽高度。
            currentMessage.value = message(nextPayload)
            harness.settle()
            val nextHeaderSummary = pendingHeaderSummary("拉伸测试", 1)
            assertNotNull(harness.nodes().nodeWithDescription(nextHeaderSummary))
            harness.nodes().nodeWithDescription(nextHeaderSummary)!!.click()
            harness.settle()
            assertTrue(
                "new request should reset to default height (got ${harness.overlayHeightPx})",
                harness.overlayHeightPx > defaultMaxPx - 8 && harness.overlayHeightPx <= defaultMaxPx + 4,
            )
        } finally {
            harness.close()
        }
    }

    @Test
    fun terminalSummaryLivesInsideCollapsibleWorkProcessWithoutDuplicateCard() {
        val spec = UserFormCodec.parseSpec(
            """
            {
              "title": "工作过程表单",
              "questions": [{
                "id": "q1",
                "question": "选一个方案？",
                "options": [{"id": "a", "label": "甲"}, {"id": "b", "label": "乙"}]
              }]
            }
            """.trimIndent(),
        )
        val payload = pendingPayload("run-work:call", spec)
        val terminalPayload = UserFormActivityPayload.terminal(
            requestId = payload.requestId,
            state = UserFormState.ANSWERED,
            spec = spec,
            answers = listOf(UserFormAnswer("q1", listOf("a"))),
            runId = "run-work",
            toolCallId = "call",
        )
        val askMessage = message(terminalPayload)
        val harness = CardHarness()
        try {
            harness.setContent {
                AgentWorkProcess(
                    id = "work-ask",
                    messages = listOf(
                        ThinkingMessageUi(id = "think-1", content = "思考分析", isStreaming = false),
                        askMessage,
                    ),
                    onOpenBrowser = {},
                    currentBrowserMessageId = null,
                    retainedStreamingStates = emptyMap(),
                    active = false,
                )
            }
            harness.settle()
            val summaryTitle = archivedSummary("已提交")
            val workExpand = context.getString(R.string.work_expand)
            val workCollapse = context.getString(R.string.work_collapse)
            fun workHeader(expanded: Boolean) = harness.mergedNodes().firstOrNull { node ->
                node.hasClickAction() &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription)?.any {
                        it == if (expanded) workCollapse else workExpand
                    } == true
            }

            // 工作过程/思考折叠时，候选表单摘要随之隐藏，不独立占一张卡片。
            val collapsedHeader = workHeader(expanded = false)
            assertNotNull("expected work process header", collapsedHeader)
            assertNull(harness.nodes().nodeWithDescription(summaryTitle))
            collapsedHeader!!.click()
            harness.settle()

            // 展开工作过程后仅出现一份任务清单同款可折叠摘要。
            assertEquals(1, harness.nodes().count { it.description() == summaryTitle })
            assertNotNull(harness.nodes().nodeWithDescription(summaryTitle))
            harness.nodes().nodeWithDescription(summaryTitle)!!.click()
            harness.settle()
            val expandedDetails = harness.nodes()
            assertTrue(expandedDetails.textValues().contains("选一个方案？"))
            assertTrue(expandedDetails.textValues().any { it.contains("A · 甲") })
            assertEquals(1, expandedDetails.count { it.description() == summaryTitle })

            // 再次折叠工作过程，摘要重新隐藏。
            val expandedHeader = workHeader(expanded = true)
            assertNotNull("expected expanded work process header", expandedHeader)
            expandedHeader!!.click()
            harness.settle()
            assertNull(harness.nodes().nodeWithDescription(summaryTitle))
        } finally {
            harness.close()
        }
    }

    @Test
    fun overlayUsesGlassMaterialWhileSummaryUsesWorkProcessTaskListCardStyle() {
        assertEquals(ChatGlassCornerRadius, UserFormCardStyle.CornerRadius)
        assertEquals(24.dp, UserFormCardStyle.CornerRadius)
        assertTrue(UserFormCardStyle.CornerRadius != WorkProcessCardStyle.CornerRadius)
        assertEquals(0.5.dp, UserFormCardStyle.BorderWidth)
        assertEquals(0.5f, UserFormCardStyle.BorderAlpha)
        assertEquals(0.55f, UserFormCardStyle.FallbackBorderAlpha)
        assertEquals("surfaceContainerHigh", UserFormCardStyle.FALLBACK_SURFACE_TOKEN)
        val probe = androidx.compose.ui.graphics.Color(0xFF123456)
        assertEquals(probe, userFormFallbackSurfaceColor(probe))
        assertTrue(UserFormCardStyle.OptionMinHeight >= 44.dp)
        assertTrue(UserFormSummaryStyle.FADED_ALPHA < 1f)
        assertEquals(200.dp, UserFormCardStyle.MIN_DRAG_HEIGHT)
        assertEquals(360.dp, UserFormCardStyle.DEFAULT_EXPANDED_MAX_HEIGHT)
        assertEquals(0.88f, UserFormCardStyle.MAX_WINDOW_FRACTION)
        assertTrue(UserFormCardStyle.ResizeHandleHeight >= 16.dp)
        assertTrue(UserFormCardStyle.ResizeHandleWidth >= 24.dp)
        // 提交红色主操作、跳过清晰中性、取消低调。
        assertEquals(UserFormActionTone.Danger, UserFormActionRoles.Submit)
        assertEquals(UserFormActionTone.Neutral, UserFormActionRoles.Skip)
        assertEquals(UserFormActionTone.Subtle, UserFormActionRoles.Cancel)
        assertEquals(UserFormActionTone.Subtle, UserFormActionRoles.Secondary)

        // 消息流终态摘要卡与任务清单同款 WorkProcessCardStyle。
        assertEquals(WorkProcessCardStyle.CornerRadius, UserFormSummaryStyle.CornerRadius)
        assertEquals(10.dp, UserFormSummaryStyle.CornerRadius)
        assertEquals(WorkProcessCardStyle.HeaderMinHeight, UserFormSummaryStyle.HeaderMinHeight)
        assertEquals(36.dp, UserFormSummaryStyle.HeaderMinHeight)
        assertEquals(WorkProcessCardStyle.ContentHorizontalPadding, UserFormSummaryStyle.ContentHorizontalPadding)
        assertEquals(12.dp, UserFormSummaryStyle.ContentHorizontalPadding)
        assertEquals(WorkProcessCardStyle.ContentVerticalPadding, UserFormSummaryStyle.ContentVerticalPadding)
        assertEquals(10.dp, UserFormSummaryStyle.ContentVerticalPadding)
        assertEquals(220.dp, UserFormSummaryStyle.MaxDetailHeight)
        assertTrue(UserFormSummaryStyle.FADED_ALPHA in 0.1f..0.99f)
        assertTrue(UserFormSummaryStyle.CornerRadius < UserFormCardStyle.CornerRadius)

        val sources = listOf(
            File("src/main/kotlin/io/github/qilaiwing/eta/ui/components/chat/UserQuestionCard.kt"),
            File("app/src/main/kotlin/io/github/qilaiwing/eta/ui/components/chat/UserQuestionCard.kt"),
            File("src/main/kotlin/io/github/qilaiwing/eta/ui/components/chat/UserFormComponents.kt"),
            File("app/src/main/kotlin/io/github/qilaiwing/eta/ui/components/chat/UserFormComponents.kt"),
        ).filter { it.isFile }
        assertTrue("expected to locate form UI sources", sources.isNotEmpty())
        val cardSource = sources.first { it.name == "UserQuestionCard.kt" }.readText()
        val componentsSource = sources.first { it.name == "UserFormComponents.kt" }.readText()
        // 摘要卡复用任务清单卡片与行组件；浮层走统一玻璃/主题材质。
        assertTrue(cardSource.contains("workProcessCardSurface()"))
        assertTrue(cardSource.contains("TaskListItemRow("))
        assertTrue(cardSource.contains("userFormGlassSurface("))
        assertTrue(cardSource.contains("WorkProcessCardStyle.HeaderMinHeight"))
        assertTrue(cardSource.contains("UserFormActionRoles.Submit"))
        assertTrue(cardSource.contains("UserFormActionRoles.Skip"))
        assertTrue(cardSource.contains("UserFormActionRoles.Cancel"))
        assertTrue(cardSource.contains("user_form_resize_handle"))
        assertFalse(componentsSource.contains("workProcessCardSurface("))
        assertFalse(Regex("""(colors|colorScheme)\.surfaceVariant""").containsMatchIn(componentsSource))
        // 配色实现：提交使用主题 error/onError 红色系，跳过使用中性 onSurface 文字。
        assertTrue(componentsSource.contains("UserFormActionTone.Danger -> if (enabled) colors.error"))
        assertTrue(componentsSource.contains("colors.onError"))
        assertTrue(componentsSource.contains("UserFormActionTone.Neutral -> if (enabled) colors.onSurface"))
    }

    @Composable
    private fun CombinedFormContent(
        message: ToolActivityMessageUi,
        broker: PendingInputBroker,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            UserQuestionMessageItem(message = message, broker = broker)
            UserQuestionFormOverlay(message = message, broker = broker)
        }
    }

    private fun pendingPayload(
        requestId: String,
        spec: UserFormSpec,
    ): UserFormActivityPayload =
        UserFormActivityPayload.pending(
            requestId = requestId,
            runId = requestId.substringBefore(':'),
            toolCallId = requestId.substringAfter(':'),
            spec = spec,
        )

    private fun message(
        payload: UserFormActivityPayload,
        status: ToolActivityStatusUi = ToolActivityStatusUi.Success,
    ): ToolActivityMessageUi = ToolActivityMessageUi(
        id = "tool-${payload.requestId}",
        toolName = "ask_user_question",
        status = status,
        argumentsSummary = "等待选择 · 1 个问题",
        command = payload.encodeBounded(),
    )

    private inner class CardHarness {
        private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        private val activity = controller.get()
        private val looper = shadowOf(Looper.getMainLooper())
        private val frameClock = BroadcastFrameClock()
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + frameClock)
        private val recomposer = Recomposer(scope.coroutineContext)
        val density = activity.resources.displayMetrics.density
        var overlayBounds: Rect? = null
        var overlayHeightPx: Int = 0
        private var composeView: ComposeView? = null

        init {
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
        }

        fun setContent(
            themeMode: AppearanceThemeMode = AppearanceThemeMode.LIGHT,
            widthDp: Int? = null,
            content: @Composable () -> Unit,
        ) {
            val view = ComposeView(activity)
            composeView = view
            view.setParentCompositionContext(recomposer)
            view.setContent {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = themeMode)) {
                    Box(
                        modifier = if (widthDp != null) {
                            Modifier.width(widthDp.dp)
                        } else {
                            Modifier.fillMaxSize()
                        },
                    ) {
                        content()
                    }
                }
            }
            activity.setContentView(view)
        }

        fun settle() {
            repeat(48) {
                Snapshot.sendApplyNotifications()
                looper.idleFor(Duration.ofMillis(16))
                frameClock.sendFrame(SystemClock.uptimeMillis() * 1_000_000L)
                forceLayoutTree(activity.window.decorView)
                measureAndLayoutActivity(activity)
                looper.idle()
            }
        }

        fun nodes(): List<SemanticsNode> = collectSemanticsNodes(activity.window.decorView, merged = false)

        fun mergedNodes(): List<SemanticsNode> = collectSemanticsNodes(activity.window.decorView, merged = true)

        /** 通过 ComposeView 派发真实触摸拖拽事件（Robolectric 下验证 draggable 手势）。 */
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
            val steps = 12
            for (step in 1..steps) {
                val eventTime = downTime + step * 16L
                dispatch(
                    MotionEvent.ACTION_MOVE,
                    startY + deltaY * step / steps,
                    eventTime,
                )
                looper.idleFor(Duration.ofMillis(16))
                frameClock.sendFrame(eventTime * 1_000_000L)
            }
            dispatch(MotionEvent.ACTION_UP, startY + deltaY, downTime + (steps + 1) * 16L)
            settle()
        }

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

    private fun collectSemanticsNodes(root: View, merged: Boolean = false): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun visitView(view: View) {
            if (view is AbstractComposeView) {
                val child = view.getChildAt(0)
                if (child != null) {
                    try {
                        val ownerField = child.javaClass.getMethod("getSemanticsOwner")
                        val semanticsOwner = ownerField.invoke(child)
                        val rootMethod = if (merged) "getRootSemanticsNode" else "getUnmergedRootSemanticsNode"
                        val rootNode = semanticsOwner.javaClass
                            .getMethod(rootMethod)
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
                for (i in 0 until view.childCount) {
                    visitView(view.getChildAt(i))
                }
            }
        }
        visitView(root)
        return result
    }

    private fun List<SemanticsNode>.textValues(): List<String> = flatMap { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
    }

    private fun SemanticsNode.description(): String? =
        config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()

    private fun SemanticsNode.stateDescription(): String? =
        config.getOrNull(SemanticsProperties.StateDescription)

    private fun SemanticsNode.role(): Role? = config.getOrNull(SemanticsProperties.Role)

    private fun SemanticsNode.selected(): Boolean? = config.getOrNull(SemanticsProperties.Selected)

    private fun SemanticsNode.isDisabled(): Boolean = config.getOrNull(SemanticsProperties.Disabled) != null

    private fun SemanticsNode.hasClickAction(): Boolean = config.getOrNull(SemanticsActions.OnClick) != null

    private fun SemanticsNode.click() {
        val action = config.getOrNull(SemanticsActions.OnClick)?.action
        assertTrue("Expected clickable semantics node", action != null && action.invoke())
    }

    private fun SemanticsNode.setText(value: String) {
        val action = config.getOrNull(SemanticsActions.SetText)?.action
        assertNotNull("Expected SetText action", action)
        assertTrue(action!!.invoke(AnnotatedString(value)))
    }

    private fun SemanticsNode.editableText(): String? =
        config.getOrNull(SemanticsProperties.EditableText)?.text

    private fun List<SemanticsNode>.optionNode(labelPrefix: String): SemanticsNode {
        val node = optionNodeOrNull(labelPrefix)
        assertNotNull("Expected option node starting with $labelPrefix, got ${map { it.description() }}", node)
        return node!!
    }

    private fun List<SemanticsNode>.optionNodeOrNull(labelPrefix: String): SemanticsNode? =
        firstOrNull { node ->
            val description = node.description() ?: return@firstOrNull false
            description == labelPrefix ||
                description.startsWith("$labelPrefix · ") ||
                Regex("^[A-H] · ${Regex.escape(labelPrefix)}(?: · |$)").containsMatchIn(description)
        }

    private fun List<SemanticsNode>.nodeWithDescription(label: String): SemanticsNode? =
        firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)
                ?.any { it == label || it.startsWith("$label · ") } == true
        }

    private fun List<SemanticsNode>.inputNode(placeholder: String): SemanticsNode {
        val node = inputNodeOrNull(placeholder)
        assertNotNull("Expected input node $placeholder", node)
        return node!!
    }

    private fun List<SemanticsNode>.inputNodeOrNull(placeholder: String): SemanticsNode? =
        firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == placeholder } == true &&
                node.config.getOrNull(SemanticsActions.SetText) != null
        }
}
