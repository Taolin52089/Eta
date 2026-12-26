package io.github.qilaiwing.eta.ui.screens.skills

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.coui.ComposeTestHarness
import io.github.qilaiwing.eta.ui.model.AgentSkillsAction
import io.github.qilaiwing.eta.ui.model.AgentSkillsUiState
import io.github.qilaiwing.eta.ui.model.SkillItemUi
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(application = EtaApp::class, sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SkillSwitchRowUiTest {

    private fun builtinSkill(id: String = "builtin-1", enabled: Boolean = true) = SkillItemUi(
        id = id,
        name = "Builtin Skill",
        description = "内置技能完整说明",
        source = "builtin",
        enabled = enabled,
        installed = true,
        capabilities = emptyList(),
    )

    private fun userSkill(id: String = "user-1", enabled: Boolean = false) = SkillItemUi(
        id = id,
        name = "User Skill",
        description = "用户技能完整说明",
        source = "user",
        enabled = enabled,
        installed = true,
        capabilities = emptyList(),
    )

    private fun SemanticsNode.subtreeTexts(): List<String> {
        val result = mutableListOf<String>()
        fun visit(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().forEach { result += it.text }
            node.children.forEach(::visit)
        }
        visit(this)
        return result
    }

    private fun switchNodes(h: ComposeTestHarness): List<SemanticsNode> =
        h.allNodes.filter { node ->
            node.config.getOrNull(SemanticsProperties.Role) == Role.Switch ||
                node.config.contains(SemanticsProperties.ToggleableState)
        }.distinctBy { it.id }

    private fun clickableSwitchNode(h: ComposeTestHarness, index: Int = 0): SemanticsNode {
        val switches = switchNodes(h).filter { it.config.contains(SemanticsActions.OnClick) }
        return switches.getOrElse(index) {
            error("Expected clickable switch #$index, got $switches; allNodes=${h.allNodes.size}")
        }
    }

    private fun rowNode(h: ComposeTestHarness, title: String): SemanticsNode =
        h.allNodes.firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config.getOrNull(SemanticsProperties.Role) != Role.Switch &&
                title in node.subtreeTexts()
        } ?: error("Expected clickable row for '$title', texts=${h.allTexts}")

    private fun assertNoOverflowButton(h: ComposeTestHarness, context: android.content.Context, skillName: String) {
        val moreNamed = context.getString(R.string.skills_more_named, skillName)
        assertFalse("不应再出现三点按钮 contentDescription", h.allTexts.contains(moreNamed))
        assertFalse(
            "不应出现任何更多操作 contentDescription",
            h.allNodes.any { node ->
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { cd ->
                    cd.contains("更多操作") || cd.contains("More actions for")
                }
            },
        )
    }

    @Test
    fun rowClickOpensDescriptionOnlySwitchClickTogglesOnceAndNoOverflowMenu() {
        val skill = builtinSkill(enabled = true)
        val toggles = mutableListOf<Boolean>()
        ComposeTestHarness().use { h ->
            val closeText = h.activity.getString(R.string.action_close)
            var checked by mutableStateOf(skill.enabled)
            h.setContent {
                AgentAppTheme(
                    appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT, monetEnabled = false),
                    provideGlassHost = true,
                ) {
                    SkillSwitchRow(
                        skill = skill.copy(enabled = checked),
                        enabled = true,
                        onToggle = { target ->
                            toggles += target
                            checked = target
                        },
                    )
                }
            }
            h.pump()

            assertNoOverflowButton(h, h.activity, skill.name)
            assertEquals("只有开关一个 Toggleable 控件", 1, switchNodes(h).size)

            val row = rowNode(h, skill.name)
            val switchNode = clickableSwitchNode(h)
            assertTrue("行点击与开关语义节点必须相互独立", row.id != switchNode.id)

            // 1) 点行只弹说明，不触发 onToggle
            assertTrue(h.onClick(row))
            h.pump()
            assertTrue("点行不应触发任何开关回调: $toggles", toggles.isEmpty())
            assertTrue(h.allTexts.contains(skill.description))
            assertTrue(h.allTexts.contains(closeText))
            assertFalse("内置技能不显示删除按钮", h.allTexts.contains(h.activity.getString(R.string.ui_delete_3755f5)))
            assertNotNull("COUI 说明弹窗应创建 Dialog 窗口", h.latestDialog())

            // 2) 关闭说明弹窗
            h.clickByText(closeText)
            h.pump()
            h.settle()
            assertFalse("关闭后说明弹窗内容应释放", h.allTexts.contains(closeText))
            assertTrue(toggles.isEmpty())

            // 3) 点 Switch 只切一次开关，且不弹说明
            val switchOn = clickableSwitchNode(h)
            assertEquals(true, h.onClick(switchOn))
            h.pump()
            assertEquals(listOf(false), toggles)
            assertFalse(checked)
            assertFalse("点开关不应弹出说明弹窗", h.allTexts.contains(closeText))

            // 再切一次仍精确触发一次（不重复、不吞事件）
            assertEquals(true, h.onClick(clickableSwitchNode(h)))
            h.pump()
            assertEquals(listOf(false, true), toggles)
            assertTrue(checked)
            assertNoOverflowButton(h, h.activity, skill.name)
        }
    }

    @Test
    fun userSkillDeleteInDescriptionDialogClosesItAndRunsCallbackOnce() {
        val skill = userSkill(enabled = true)
        var deleteCount = 0
        ComposeTestHarness().use { h ->
            val closeText = h.activity.getString(R.string.action_close)
            val deleteText = h.activity.getString(R.string.ui_delete_3755f5)
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    SkillSwitchRow(
                        skill = skill,
                        enabled = true,
                        onToggle = {},
                        onDelete = { deleteCount++ },
                    )
                }
            }
            h.pump()
            assertFalse("弹窗未打开时不渲染删除按钮", h.allTexts.contains(deleteText))

            h.onClick(rowNode(h, skill.name))
            h.pump()
            assertTrue(h.allTexts.contains(deleteText))
            assertTrue(h.allTexts.contains(closeText))

            // 点击弹窗里的删除：关闭说明弹窗并回调一次 onDelete
            h.clickByText(deleteText)
            h.pump()
            h.settle()
            assertEquals(1, deleteCount)
            assertFalse(h.allTexts.contains(deleteText))
            assertFalse(h.allTexts.contains(closeText))
        }
    }

    @Test
    fun agentSkillsScreenUserDeleteKeepsConfirmFlowAndBuiltinHasNoDelete() {
        val state = AgentSkillsUiState(
            isLoading = false,
            skills = listOf(builtinSkill(), userSkill()),
        )
        val actions = mutableListOf<AgentSkillsAction>()
        ComposeTestHarness().use { h ->
            val deleteText = h.activity.getString(R.string.ui_delete_3755f5)
            val closeText = h.activity.getString(R.string.action_close)
            val confirmTitle = h.activity.getString(R.string.ui_delete_user_skills_f319a9)
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    AgentSkillsScreen(state = state, onAction = { actions += it })
                }
            }
            h.pump()

            assertNoOverflowButton(h, h.activity, state.skills[0].name)
            assertNoOverflowButton(h, h.activity, state.skills[1].name)

            // 内置技能：说明弹窗只有关闭，没有删除
            h.onClick(rowNode(h, "Builtin Skill"))
            h.pump()
            assertTrue(h.allTexts.contains("内置技能完整说明"))
            assertTrue(h.allTexts.contains(closeText))
            assertFalse(h.allTexts.contains(deleteText))
            h.clickByText(closeText)
            h.pump()
            h.settle()
            assertTrue("内置技能说明/关闭不应产生任何 Action", actions.isEmpty())

            // 用户技能：说明弹窗点删除 -> 关闭说明 -> 弹出确认框（尚未发 DeleteSkill）-> 确认后才发 DeleteSkill
            h.onClick(rowNode(h, "User Skill"))
            h.pump()
            assertTrue(h.allTexts.contains(deleteText))
            h.clickByText(deleteText)
            h.pump()
            h.settle()

            assertTrue("应进入删除确认弹窗，texts=${h.allTexts}", h.allTexts.contains(confirmTitle))
            assertFalse("说明弹窗关闭后不应残留其关闭按钮", h.allTexts.contains(closeText))
            assertTrue("确认前不得发出 DeleteSkill", actions.none { it is AgentSkillsAction.DeleteSkill })
            assertTrue("全程不得发出 ToggleSkill", actions.none { it is AgentSkillsAction.ToggleSkill })

            h.clickByText(deleteText)
            h.pump()
            val deletes = actions.filterIsInstance<AgentSkillsAction.DeleteSkill>()
            assertEquals(1, deletes.size)
            assertEquals("user-1", deletes.single().skillId)
        }
    }

    @Test
    fun disabledRowStillOpensDescriptionButSwitchAndDeleteStayGuarded() {
        val skill = userSkill(enabled = true)
        var toggleCount = 0
        var deleteCount = 0
        ComposeTestHarness().use { h ->
            val closeText = h.activity.getString(R.string.action_close)
            val deleteText = h.activity.getString(R.string.ui_delete_3755f5)
            h.setContent {
                AgentAppTheme(appearance = AppearanceSettings(themeMode = AppearanceThemeMode.LIGHT)) {
                    SkillSwitchRow(
                        skill = skill,
                        enabled = false,
                        onToggle = { toggleCount++ },
                        onDelete = { deleteCount++ },
                    )
                }
            }
            h.pump()

            h.onClick(rowNode(h, skill.name))
            h.pump()
            assertTrue(h.allTexts.contains(skill.description))
            assertTrue(h.allTexts.contains(deleteText))

            // 禁用态删除按钮带 Disabled 语义且不会回调
            val deleteNode = h.clickableNodeWithText(deleteText)
                ?: h.allNodes.first { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text == deleteText } }
            val deleteClick = deleteNode.config.getOrNull(SemanticsActions.OnClick)
            if (deleteClick != null) deleteClick.action?.invoke()
            h.pump()
            assertEquals(0, deleteCount)

            // 禁用态 Switch 点击语义被禁用保护拦截
            val switchOn = clickableSwitchNode(h)
            h.onClick(switchOn)
            h.pump()
            assertEquals(0, toggleCount)

            // 关闭弹窗仍可正常使用
            assertTrue(h.allTexts.contains(closeText))
            h.clickByText(closeText)
            h.pump()
            h.settle()
            assertFalse(h.allTexts.contains(closeText))
            assertEquals(0, toggleCount)
            assertEquals(0, deleteCount)
        }
    }

    @Test
    fun skillSwitchRowSourceHasNoOverflowMenuCode() {
        val dir = listOf(
            File("app/src/main/kotlin/io/github/qilaiwing/eta/ui/screens/skills/SkillSwitchRow.kt"),
            File("src/main/kotlin/io/github/qilaiwing/eta/ui/screens/skills/SkillSwitchRow.kt"),
        ).first { it.isFile }
        val source = dir.readText()
        for (token in listOf("EtaIcons.More", "skills_more_named", "EtaAnchoredMenu", "SkillMenuAction", "menuItems", "openMenu", "EtaIconButton")) {
            assertFalse("SkillSwitchRow 不应残留 $token", source.contains(token))
        }
    }
}
