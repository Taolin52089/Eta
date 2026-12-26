package io.github.qilaiwing.eta.ui.coui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.components.SettingsTextField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@LooperMode(LooperMode.Mode.PAUSED)
class EtaControlsTest {

    @Test
    fun etaSwitch_togglesThroughSemanticsAndBlocksDisabledClicks() {
        ComposeTestHarness().use { h ->
            var checked by mutableStateOf(false)
            var enabled by mutableStateOf(true)
            var changes = 0
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    Column {
                        EtaSwitch(
                            checked = checked,
                            enabled = enabled,
                            onCheckedChange = {
                                changes++
                                checked = it
                            },
                        )
                    }
                }
            }
            h.pump()
            fun switchNode() = h.allNodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.Role) == Role.Switch &&
                    node.config.contains(SemanticsActions.OnClick)
            } ?: error("未找到 Switch 语义节点")
            assertTrue(h.onClick(switchNode()))
            h.pump()
            assertTrue(checked)
            assertEquals(1, changes)

            enabled = false
            h.pump()
            val disabledNode = switchNode()
            assertTrue(disabledNode.config.contains(SemanticsProperties.Disabled))
            val invoked = disabledNode.config[SemanticsActions.OnClick].action?.invoke()
            assertFalse(invoked == true)
            h.pump()
            assertTrue(checked)
            assertEquals(1, changes)
        }
    }

    @Test
    fun etaCheckboxAndRadioButton_toggleAndRespectDisabledState() {
        ComposeTestHarness().use { h ->
            var checked by mutableStateOf(false)
            var checkboxEnabled by mutableStateOf(true)
            var checkboxChanges = 0
            var selected by mutableStateOf(false)
            var radioEnabled by mutableStateOf(true)
            var radioClicks = 0
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    Column {
                        EtaCheckbox(
                            checked = checked,
                            enabled = checkboxEnabled,
                            contentDescription = "CB_ITEM",
                            onCheckedChange = {
                                checkboxChanges++
                                checked = it
                            },
                        )
                        EtaRadioButton(
                            selected = selected,
                            enabled = radioEnabled,
                            contentDescription = "RB_ITEM",
                            onClick = {
                                radioClicks++
                                selected = true
                            },
                        )
                    }
                }
            }
            h.pump()
            fun nodeByDescription(description: String) = h.allNodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(description) &&
                    node.config.contains(SemanticsActions.OnClick)
            } ?: error("未找到语义节点 $description")

            val checkboxNode = nodeByDescription("CB_ITEM")
            assertEquals(Role.Checkbox, checkboxNode.config.getOrNull(SemanticsProperties.Role))
            assertTrue(h.onClick(checkboxNode))
            h.pump()
            assertTrue(checked)
            assertEquals(1, checkboxChanges)

            checkboxEnabled = false
            h.pump()
            val disabledCheckbox = nodeByDescription("CB_ITEM")
            assertTrue(disabledCheckbox.config.contains(SemanticsProperties.Disabled))
            assertFalse(h.onClick(disabledCheckbox))
            h.pump()
            assertEquals(1, checkboxChanges)

            val radioNode = nodeByDescription("RB_ITEM")
            assertEquals(Role.RadioButton, radioNode.config.getOrNull(SemanticsProperties.Role))
            assertTrue(h.onClick(radioNode))
            h.pump()
            assertTrue(selected)
            assertEquals(1, radioClicks)

            radioEnabled = false
            h.pump()
            val disabledRadio = nodeByDescription("RB_ITEM")
            assertTrue(disabledRadio.config.contains(SemanticsProperties.Disabled))
            assertFalse(h.onClick(disabledRadio))
            h.pump()
            assertEquals(1, radioClicks)
        }
    }

    @Test
    fun etaSlider_seeksThroughSemanticsClampsRangeAndRespectsDisabledState() {
        ComposeTestHarness().use { h ->
            var value by mutableStateOf(1f)
            var enabled by mutableStateOf(true)
            val changes = mutableListOf<Float>()
            var finished = 0
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    Column {
                        EtaSlider(
                            value = value,
                            enabled = enabled,
                            valueRange = 0f..4f,
                            steps = 3,
                            contentDescription = "SLIDER_ITEM",
                            onValueChange = {
                                changes += it
                                value = it
                            },
                            onValueChangeFinished = { finished++ },
                        )
                    }
                }
            }
            h.pump()
            fun sliderNode() = h.allNodes.firstOrNull { node ->
                node.config.contains(SemanticsActions.SetProgress) &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("SLIDER_ITEM")
            } ?: error("未找到 Slider 语义节点")

            val node = sliderNode()
            val rangeInfo = node.config[SemanticsProperties.ProgressBarRangeInfo]
            assertEquals(1f, rangeInfo.current, 0.001f)
            assertEquals(0f, rangeInfo.range.start, 0.001f)
            assertEquals(4f, rangeInfo.range.endInclusive, 0.001f)

            assertTrue(node.config[SemanticsActions.SetProgress].action!!.invoke(3f))
            h.pump()
            assertEquals(3f, changes.last(), 0.01f)
            assertEquals(3f, value, 0.01f)

            // 超出区间的目标值被 COUI 量化并夹在 4f
            assertTrue(sliderNode().config[SemanticsActions.SetProgress].action!!.invoke(99f))
            h.pump()
            assertEquals(4f, value, 0.01f)
            assertTrue(finished >= 1)

            enabled = false
            h.pump()
            val disabledNode = sliderNode()
            assertTrue(disabledNode.config.contains(SemanticsProperties.Disabled))
            val countBefore = changes.size
            assertFalse(disabledNode.config[SemanticsActions.SetProgress].action!!.invoke(0f))
            h.pump()
            assertEquals(countBefore, changes.size)
            assertEquals(4f, value, 0.01f)
        }
    }

    @Test
    fun etaSlider_handlesNonFiniteValueAndInvalidRangeWithoutCrash() {
        ComposeTestHarness().use { h ->
            var changes = 0
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    EtaSlider(
                        value = Float.NaN,
                        valueRange = 5f..1f,
                        contentDescription = "SLIDER_GUARD",
                        onValueChange = { changes++ },
                    )
                }
            }
            h.pump()
            val node = h.allNodes.firstOrNull { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("SLIDER_GUARD") }
                ?: error("未找到防护后的 Slider 节点")
            val info = node.config[SemanticsProperties.ProgressBarRangeInfo]
            assertEquals(0f, info.current, 0.001f)
            assertEquals(0f, info.range.start, 0.001f)
            assertEquals(1f, info.range.endInclusive, 0.001f)
            assertEquals(0, changes)
        }
    }

    @Test
    fun etaProgressBar_seeksRespectsDisabledAndNormalizesFraction() {
        assertEquals(0f, etaProgressFraction(Float.NaN), 0f)
        assertEquals(0f, etaProgressFraction(Float.POSITIVE_INFINITY), 0f)
        assertEquals(0f, etaProgressFraction(-0.5f), 0f)
        assertEquals(1f, etaProgressFraction(1.5f), 0f)
        assertEquals(0.4f, etaProgressFraction(0.4f), 0f)

        ComposeTestHarness().use { h ->
            var progress by mutableStateOf(0.4f)
            var enabled by mutableStateOf(true)
            var seeked = -1f
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    Column {
                        EtaProgressBar(
                            progress = progress,
                            enabled = enabled,
                            contentDescription = "PB_ITEM",
                            onSeek = { next ->
                                seeked = next
                                progress = next
                            },
                        )
                    }
                }
            }
            h.pump()
            fun progressNode() = h.allNodes.firstOrNull { node ->
                node.config.contains(SemanticsActions.SetProgress) &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("PB_ITEM")
            } ?: error("未找到 ProgressBar 语义节点")

            val node = progressNode()
            assertTrue(node.config[SemanticsActions.SetProgress].action!!.invoke(0.8f))
            h.pump()
            assertEquals(0.8f, seeked, 0.001f)
            assertEquals(0.8f, progress, 0.001f)

            enabled = false
            h.pump()
            val disabledNode = progressNode()
            assertTrue(disabledNode.config.contains(SemanticsProperties.Disabled))
            assertFalse(disabledNode.config[SemanticsActions.SetProgress].action!!.invoke(0.1f))
            h.pump()
            assertEquals(0.8f, seeked, 0.001f)
        }
    }

    @Test
    fun etaSegmentedControl_selectsRespectsDisabledAndGuardsInvalidInput() {
        ComposeTestHarness().use { h ->
            var selectedIndex by mutableIntStateOf(0)
            var enabled by mutableStateOf(true)
            var labels by mutableStateOf(listOf("SEG_A", "SEG_B"))
            var callbacks = 0
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    Column {
                        EtaSegmentedControl(
                            labels = labels,
                            selectedIndex = selectedIndex,
                            enabled = enabled,
                            onSelected = { index ->
                                callbacks++
                                selectedIndex = index
                            },
                        )
                    }
                }
            }
            h.pump()
            fun tab(text: String) = h.allNodes.firstOrNull { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } &&
                    (
                        node.config.getOrNull(SemanticsProperties.Role) == Role.Tab ||
                            node.config.contains(SemanticsActions.OnClick) ||
                            node.config.contains(SemanticsProperties.Selected)
                        )
            } ?: error("未找到分段 $text")

            assertTrue(tab("SEG_A").config[SemanticsProperties.Selected])
            assertFalse(tab("SEG_B").config[SemanticsProperties.Selected])
            assertTrue(h.onClick(tab("SEG_B")))
            h.pump()
            assertEquals(1, callbacks)
            assertEquals(1, selectedIndex)
            assertTrue(tab("SEG_B").config[SemanticsProperties.Selected])

            // 越界 selectedIndex 被夹到合法范围
            selectedIndex = 99
            h.pump()
            assertTrue(tab("SEG_B").config[SemanticsProperties.Selected])

            // 空标签列表不崩溃
            labels = emptyList()
            h.pump()
            labels = listOf("SEG_A", "SEG_B")
            h.pump()

            // 禁用态
            enabled = false
            h.pump()
            val disabledTab = tab("SEG_A")
            assertTrue(disabledTab.config.contains(SemanticsProperties.Disabled))
            assertFalse(h.onClick(disabledTab))
            h.pump()
            assertEquals(1, callbacks)
        }
    }

    @Test
    fun etaSettingsTextField_editsAndSecretFieldExposesPasswordAndToggle() {
        ComposeTestHarness().use { h ->
            var text by mutableStateOf("initial")
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(), provideGlassHost = true) {
                    Column {
                        SettingsTextField(
                            label = "ETAFIELD_LABEL",
                            value = text,
                            onChange = { text = it },
                        )
                        SettingsTextField(
                            label = "ETASECRET_LABEL",
                            value = "secret",
                            secret = true,
                            onChange = {},
                        )
                    }
                }
            }
            h.pump()
            assertTrue(h.allTexts.contains("ETAFIELD_LABEL"))
            assertTrue(h.allTexts.contains("ETASECRET_LABEL"))

            val editable = h.allNodes.firstOrNull { node ->
                node.config.contains(SemanticsActions.SetText) &&
                    node.config.getOrNull(SemanticsProperties.EditableText)?.text == "initial"
            } ?: error("未找到普通输入框语义节点")
            editable.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("changed"))
            h.pump()
            assertEquals("changed", text)

            val passwordNode = h.allNodes.firstOrNull { it.config.contains(SemanticsProperties.Password) }
            assertNotNull("Secret 输入框应暴露 Password 语义", passwordNode)
            val showDescription = h.activity.getString(R.string.page_show_71b677)
            val hideDescription = h.activity.getString(R.string.page_hide_bb0e7e)
            val toggleNode = h.allNodes.firstOrNull { node ->
                node.config.contains(SemanticsActions.OnClick) &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(showDescription)
            } ?: error("未找到密钥显隐按钮：$showDescription / ${h.allTexts}")
            assertTrue(h.onClick(toggleNode))
            h.pump()
            val hideNode = h.allNodes.firstOrNull { node ->
                node.config.contains(SemanticsActions.OnClick) &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains(hideDescription)
            }
            assertNotNull("切换后应显示隐藏按钮", hideNode)
            val visiblePasswordNode = h.allNodes.firstOrNull { it.config.contains(SemanticsProperties.Password) }
            assertNotNull(visiblePasswordNode)
            assertFalse(visiblePasswordNode!!.config.getOrNull(SemanticsProperties.IsPasswordObfuscated) ?: true)
        }
    }
}
