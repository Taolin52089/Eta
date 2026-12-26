package io.github.qilaiwing.eta.ui.components

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.ReasoningEffort
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.coui.ComposeTestHarness
import io.github.qilaiwing.eta.ui.model.AgentModelOptionUi
import io.github.qilaiwing.eta.ui.model.AgentModelPickerUiState
import io.github.qilaiwing.eta.ui.model.AgentModelProviderGroupUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/**
 * 思考强度移入模型选择弹层后的 Robolectric 渲染回归：
 * - BottomSheet 正文（模型 >8 时入口）与顶栏模型 Popup（模型 <=8 时入口）都提供滑块；
 * - 滑块档位与 availableReasoningEfforts 映射、回调 ReasoningEffort、外部状态同步；
 * - OptionalModelPickerContent 不传思考参数时保持隐藏，原有模型点选/筛选交互不回归。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "zh-rCN")
@LooperMode(LooperMode.Mode.PAUSED)
class AgentModelPickerReasoningUiTest {
    private val context = RuntimeEnvironment.getApplication()

    private val reasoningOptions = listOf(
        ReasoningEffort.OFF,
        ReasoningEffort.DEFAULT,
        ReasoningEffort.LOW,
        ReasoningEffort.HIGH,
    )

    @Test
    fun modelSheetContent_rendersReasoningSliderSyncsExternalStateAndKeepsModelSelection() {
        ComposeTestHarness().use { h ->
            val models = listOf(
                option(id = "gpt-a", displayName = "GPT A"),
                option(id = "gpt-b", displayName = "GPT B"),
                option(id = "gpt-c", displayName = "GPT C"),
            )
            val state = pickerState(models)
            var effort by mutableStateOf(ReasoningEffort.OFF)
            val reasoningChanges = mutableListOf<ReasoningEffort>()
            val selectedModels = mutableListOf<String?>()
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    ModelPickerSheetContent(
                        pickerState = state,
                        selectedModelId = null,
                        followOption = null,
                        onSelectModel = { selectedModels += it },
                        reasoningEffort = effort,
                        availableReasoningEfforts = reasoningOptions,
                        onReasoningEffortChange = {
                            reasoningChanges += it
                            effort = it
                        },
                    )
                }
            }
            h.pump()

            val effortTitle = context.getString(R.string.conversation_title_settings_reasoning_effort)
            val offLabel = context.getString(R.string.reasoning_chip_off)
            val defaultLabel = context.getString(R.string.reasoning_chip_default)
            assertTrue("sheet 应显示本地化思考强度标签", h.allTexts.contains(effortTitle))
            assertTrue("OFF 档位复用现有本地化文案", h.allTexts.contains(offLabel))
            // LazyColumn 在测试窗口中只保证首项可见；列表其余项由滚动承载。
            assertTrue(h.allTexts.contains("GPT A"))

            val slider = h.sliderNode()
            val initial = slider.rangeInfo()
            assertEquals(0f, initial.current, 0.001f)
            assertEquals(0f, initial.range.start, 0.001f)
            assertEquals(3f, initial.range.endInclusive, 0.001f)

            // 滑动到索引 2 -> LOW
            assertTrue(slider.setProgress(2f))
            h.pump()
            assertEquals(listOf(ReasoningEffort.LOW), reasoningChanges)
            assertEquals(ReasoningEffort.LOW, effort)
            assertEquals(2f, h.sliderNode().rangeInfo().current, 0.001f)
            assertTrue(h.allTexts.contains(ReasoningEffort.LOW.displayName))

            // 同一档位重复回调不重复派发
            h.sliderNode().setProgress(2f)
            h.pump()
            assertEquals(1, reasoningChanges.size)

            // 外部状态变化时滑块与档位名同步
            effort = ReasoningEffort.HIGH
            h.pump()
            assertEquals(3f, h.sliderNode().rangeInfo().current, 0.001f)
            assertTrue(h.allTexts.contains(ReasoningEffort.HIGH.displayName))

            // 外部回到 DEFAULT -> 复用本地化文案
            effort = ReasoningEffort.DEFAULT
            h.pump()
            assertEquals(1f, h.sliderNode().rangeInfo().current, 0.001f)
            assertTrue(h.allTexts.contains(defaultLabel))

            // 原有模型点选 + 确认延迟逻辑不回归
            h.clickByText("GPT A")
            h.pump()
            assertTrue("确认延迟期间不应立即回调", selectedModels.isEmpty())
            h.settle()
            assertEquals(listOf("gpt-a"), selectedModels)
        }
    }

    @Test
    fun modelSheetContent_singleOptionShowsDisabledSliderWithoutCallbacks() {
        ComposeTestHarness().use { h ->
            val state = pickerState(listOf(option(id = "gpt-a", displayName = "GPT A")))
            val reasoningChanges = mutableListOf<ReasoningEffort>()
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    ModelPickerSheetContent(
                        pickerState = state,
                        selectedModelId = "gpt-a",
                        followOption = null,
                        onSelectModel = {},
                        reasoningEffort = ReasoningEffort.OFF,
                        availableReasoningEfforts = listOf(ReasoningEffort.OFF),
                        onReasoningEffortChange = { reasoningChanges += it },
                    )
                }
            }
            h.pump()

            val slider = h.sliderNode()
            assertTrue(slider.config.contains(SemanticsProperties.Disabled))
            assertFalse(slider.setProgress(1f))
            h.pump()
            assertTrue(reasoningChanges.isEmpty())
            assertTrue(h.allTexts.contains("GPT A"))
        }
    }

    @Test
    fun optionalModelPickerContent_hidesReasoningSliderAndKeepsFollowOption() {
        ComposeTestHarness().use { h ->
            val models = listOf(
                option(id = "gpt-a", displayName = "GPT A"),
                option(id = "gpt-b", displayName = "GPT B"),
            )
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    OptionalModelPickerContent(
                        pickerState = pickerState(models),
                        selectedSecondaryModelId = "gpt-b",
                        followTitle = "FOLLOW_PRIMARY",
                        followSubtitle = "Follows current chat",
                        onSelectModel = {},
                    )
                }
            }
            h.pump()

            assertTrue(h.allTexts.contains("FOLLOW_PRIMARY"))
            assertTrue(h.allTexts.contains("GPT A"))
            assertTrue(
                "未传思考参数的可选模型入口不应显示滑块",
                h.allNodes.none { it.config.contains(SemanticsActions.SetProgress) },
            )
        }
    }

    @Test
    fun topBarModelPopup_containsReasoningSliderMapsEffortAndKeepsDelayedModelSelection() {
        ComposeTestHarness().use { h ->
            val options = listOf(ReasoningEffort.OFF, ReasoningEffort.DEFAULT, ReasoningEffort.MEDIUM)
            val models = listOf(
                option(id = "gpt-a", displayName = "GPT A"),
                option(id = "gpt-b", displayName = "GPT B"),
            )
            val state = pickerState(models, selected = models.first())
            var effort by mutableStateOf(ReasoningEffort.DEFAULT)
            val reasoningChanges = mutableListOf<ReasoningEffort>()
            val selectedModels = mutableListOf<String>()
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    AgentTopBarChatHeader(
                        conversationTitle = null,
                        character = null,
                        state = state,
                        isStreaming = false,
                        onModelSelected = { selectedModels += it },
                        onOpenCharacter = {},
                        reasoningEffort = effort,
                        availableReasoningEfforts = options,
                        onReasoningEffortChange = {
                            reasoningChanges += it
                            effort = it
                        },
                    )
                }
            }
            h.pump()
            assertTrue("弹窗关闭时不应渲染滑块", h.allNodes.none { it.config.contains(SemanticsActions.SetProgress) })

            h.clickHeaderByDescription("GPT A")
            h.pump()

            val effortTitle = context.getString(R.string.conversation_title_settings_reasoning_effort)
            assertTrue("Popup 应显示本地化思考强度标签", h.allTexts.contains(effortTitle))
            val slider = h.sliderNode()
            val initial = slider.rangeInfo()
            assertEquals("DEFAULT 应映射到索引 1", 1f, initial.current, 0.001f)
            assertEquals(0f, initial.range.start, 0.001f)
            assertEquals(2f, initial.range.endInclusive, 0.001f)

            assertTrue(slider.setProgress(2f))
            h.pump()
            assertEquals(listOf(ReasoningEffort.MEDIUM), reasoningChanges)
            assertEquals(ReasoningEffort.MEDIUM, effort)
            assertTrue(h.allTexts.contains(ReasoningEffort.MEDIUM.displayName))

            // 模型点选仍走确认延迟并关闭弹窗
            h.clickByText("GPT B")
            h.pump()
            assertTrue(selectedModels.isEmpty())
            h.settle()
            assertEquals(listOf("gpt-b"), selectedModels)
            assertTrue(
                "选中模型后 Popup 应关闭并释放滑块",
                h.allNodes.none { it.config.contains(SemanticsActions.SetProgress) },
            )
        }
    }

    @Test
    fun topBarModelSheet_containsReasoningSliderKeepsProviderFilterAndClosesWhenStreamingStarts() {
        ComposeTestHarness().use { h ->
            val models = (1..5).map {
                option(providerId = "p1", providerName = "Alpha", id = "a-$it", displayName = "Alpha $it")
            } + (1..5).map {
                option(providerId = "p2", providerName = "Beta", id = "b-$it", displayName = "Beta $it")
            }
            val state = pickerState(models, selected = models.first())
            var effort by mutableStateOf(ReasoningEffort.OFF)
            var streaming by mutableStateOf(false)
            val reasoningChanges = mutableListOf<ReasoningEffort>()
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    AgentTopBarChatHeader(
                        conversationTitle = null,
                        character = null,
                        state = state,
                        isStreaming = streaming,
                        onModelSelected = {},
                        onOpenCharacter = {},
                        reasoningEffort = effort,
                        availableReasoningEfforts = reasoningOptions,
                        onReasoningEffortChange = {
                            reasoningChanges += it
                            effort = it
                        },
                    )
                }
            }
            h.pump()

            h.clickHeaderByDescription("Alpha 1")
            h.pump()

            assertTrue(h.allTexts.contains(context.getString(R.string.model_picker_title)))
            assertTrue(h.allTexts.contains(context.getString(R.string.model_picker_filter_all)))
            assertTrue(h.allTexts.contains("Alpha"))
            assertTrue(h.allTexts.contains("Beta"))

            val slider = h.sliderNode()
            assertEquals(0f, slider.rangeInfo().range.start, 0.001f)
            assertEquals(3f, slider.rangeInfo().range.endInclusive, 0.001f)
            assertTrue(slider.setProgress(3f))
            h.pump()
            assertEquals(listOf(ReasoningEffort.HIGH), reasoningChanges)
            assertEquals(ReasoningEffort.HIGH, effort)

            // 原有 provider 筛选 chips 仍生效（选中态切换），且滑块保持可见
            h.clickByText("Beta")
            h.pump()
            val betaChip = h.allNodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "Beta" } &&
                    node.config.contains(SemanticsActions.OnClick)
            }
            assertTrue("应存在 Beta provider 筛选 chip", betaChip != null)
            assertEquals(true, betaChip!!.config.getOrNull(SemanticsProperties.Selected))
            assertEquals(3f, h.sliderNode().rangeInfo().current, 0.001f)

            // 打开后开始 streaming：弹层关闭并释放滑块
            streaming = true
            h.pump()
            h.settle()
            assertTrue(
                "开始 streaming 后应关闭模型弹层",
                h.allNodes.none { it.config.contains(SemanticsActions.SetProgress) },
            )
            assertFalse(h.allTexts.contains(context.getString(R.string.model_picker_title)))
        }
    }

    private fun ComposeTestHarness.sliderNode(): SemanticsNode =
        allNodes.firstOrNull { it.config.contains(SemanticsActions.SetProgress) }
            ?: error("未找到思考强度滑块语义节点；当前可见文本: $allTexts")

    private fun SemanticsNode.rangeInfo() = config[SemanticsProperties.ProgressBarRangeInfo]

    private fun SemanticsNode.setProgress(value: Float): Boolean =
        config[SemanticsActions.SetProgress].action?.invoke(value) ?: false

    private fun ComposeTestHarness.clickHeaderByDescription(contains: String) {
        val node = allNodes.firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config.getOrNull(SemanticsProperties.ContentDescription)
                    .orEmpty()
                    .any { it.contains(contains) }
        } ?: error("未找到描述包含 '$contains' 的可点击节点；当前可见文本: $allTexts")
        assertTrue("点击模型标题入口应生效", onClick(node))
    }

    private fun option(
        providerId: String = "p1",
        providerName: String = "Provider",
        id: String,
        displayName: String = id,
    ) = AgentModelOptionUi(
        id = id,
        providerId = providerId,
        providerName = providerName,
        providerSourceType = "openai",
        modelId = id,
        displayName = displayName,
        contextWindow = null,
    )

    private fun pickerState(
        models: List<AgentModelOptionUi>,
        selected: AgentModelOptionUi? = models.firstOrNull(),
    ) = AgentModelPickerUiState(
        providerGroups = models.groupBy { it.providerId }.map { (providerId, groupModels) ->
            AgentModelProviderGroupUi(
                providerId = providerId,
                providerName = groupModels.first().providerName,
                providerSourceType = groupModels.first().providerSourceType,
                models = groupModels,
            )
        },
        selectedModel = selected,
    )
}
