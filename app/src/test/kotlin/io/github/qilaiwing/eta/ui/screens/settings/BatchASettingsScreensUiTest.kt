package io.github.qilaiwing.eta.ui.screens.settings

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.qilaiwing.eta.EtaApp
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.data.model.AppearanceAccentColor
import io.github.qilaiwing.eta.data.model.AppearancePaletteStyle
import io.github.qilaiwing.eta.data.model.AppearanceSettings
import io.github.qilaiwing.eta.data.model.AppearanceThemeMode
import io.github.qilaiwing.eta.ui.app.AgentAppTheme
import io.github.qilaiwing.eta.ui.coui.ComposeTestHarness
import io.github.qilaiwing.eta.ui.model.AgentMemoryUiState
import io.github.qilaiwing.eta.ui.model.AgentSkillsAction
import io.github.qilaiwing.eta.ui.model.AgentSkillsUiState
import io.github.qilaiwing.eta.ui.model.AgentToolsUiState
import io.github.qilaiwing.eta.ui.model.PermissionHealthItemUi
import io.github.qilaiwing.eta.ui.model.PermissionHealthUiState
import io.github.qilaiwing.eta.ui.model.PermissionStatusUi
import io.github.qilaiwing.eta.ui.model.SkillItemUi
import io.github.qilaiwing.eta.ui.model.ToolGroupUi
import io.github.qilaiwing.eta.ui.model.ToolItemUi
import io.github.qilaiwing.eta.ui.screens.backup.DataBackupScreen
import io.github.qilaiwing.eta.ui.screens.enhance.SystemEnhanceScreen
import io.github.qilaiwing.eta.ui.screens.extensions.ExtensionHubScreen
import io.github.qilaiwing.eta.ui.screens.memory.AgentMemoryScreen
import io.github.qilaiwing.eta.ui.screens.permissions.PermissionHealthScreen
import io.github.qilaiwing.eta.ui.screens.skills.AgentSkillsScreen
import io.github.qilaiwing.eta.ui.screens.subagent.SubagentSettingsScreen
import io.github.qilaiwing.eta.ui.screens.tools.AgentToolsScreen
import io.github.qilaiwing.eta.ui.screens.tools.AppInspectSettingsScreen
import io.github.qilaiwing.eta.ui.screens.tools.WebToolsSettingsScreen
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers

/**
 * 阶段 4 Batch A：低风险设置页迁移到 COUI 后的渲染矩阵、交互与源码守卫。
 * 覆盖 settings / enhance / extensions / skills / subagent / backup / permissions / tools / memory。
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = EtaApp::class, sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class BatchASettingsScreensUiTest {

    private data class ScreenCase(
        val name: String,
        val titleRes: Int,
    )

    private val screenCases = listOf(
        ScreenCase("settings", R.string.ui_set_up_7debf9),
        ScreenCase("appearance", R.string.appearance_title),
        ScreenCase("assistant_overlay", R.string.assistant_overlay_settings_title),
        ScreenCase("enhance", R.string.capability_enhancements),
        ScreenCase("extensions", R.string.extension_hub_title),
        ScreenCase("skills", R.string.route_skills),
        ScreenCase("subagent", R.string.ui_misc_route_subagents),
        ScreenCase("backup", R.string.data_backup_title),
        ScreenCase("permissions", R.string.ui_permission_health_3048bb),
        ScreenCase("tools", R.string.ui_tool_ability_9f0f80),
        ScreenCase("web_tools", R.string.web_tools_settings_title),
        ScreenCase("app_inspect", R.string.app_inspect_settings_title),
        ScreenCase("memory", R.string.ui_memory_b55ff5),
    )

    private val appearances = listOf(
        "light-classic" to AppearanceSettings(
            themeMode = AppearanceThemeMode.LIGHT,
            monetEnabled = false,
        ),
        "dark-classic" to AppearanceSettings(
            themeMode = AppearanceThemeMode.DARK,
            monetEnabled = false,
        ),
        "light-monet" to AppearanceSettings(
            themeMode = AppearanceThemeMode.LIGHT,
            monetEnabled = true,
            paletteStyle = AppearancePaletteStyle.VIBRANT,
            accentColor = AppearanceAccentColor.TEAL,
        ),
        "dark-monet-pure-black" to AppearanceSettings(
            themeMode = AppearanceThemeMode.DARK,
            monetEnabled = true,
            pureBlackEnabled = true,
            paletteStyle = AppearancePaletteStyle.EXPRESSIVE,
            accentColor = AppearanceAccentColor.ORANGE,
        ),
    )

    @Test
    fun batchAScreensRenderUnderLightDarkPureBlackAndMonet() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup().visible()
        val activity = controller.get()
        val looper = shadowOf(Looper.getMainLooper())
        val appInfo = activity.applicationInfo
        val previousLocaleConfig = ReflectionHelpers.getField<Any?>(appInfo, "localeConfigRes")
        ReflectionHelpers.setField(appInfo, "localeConfigRes", R.xml.locales_config)

        var appearance by mutableStateOf(appearances.first().second)
        var screenIndex by mutableIntStateOf(0)
        val toolsState = AgentToolsUiState(
            groups = listOf(
                ToolGroupUi(
                    id = "device",
                    title = "设备控制",
                    tools = listOf(
                        ToolItemUi(id = "terminal", title = "终端", summary = "执行命令"),
                    ),
                ),
            ),
        )
        val skillsState = AgentSkillsUiState(
            isLoading = false,
            skills = listOf(
                SkillItemUi(
                    id = "demo-skill",
                    name = "Demo Skill",
                    description = "测试技能描述",
                    source = "builtin",
                    installed = true,
                    enabled = true,
                    capabilities = emptyList(),
                ),
                SkillItemUi(
                    id = "user-skill",
                    name = "User Skill",
                    description = "用户技能",
                    source = "user",
                    installed = true,
                    enabled = false,
                    capabilities = emptyList(),
                ),
            ),
        )
        val permissionsState = PermissionHealthUiState(
            items = listOf(
                PermissionHealthItemUi(
                    id = "overlay",
                    title = "悬浮窗权限",
                    summary = "用于显示运行胶囊",
                    status = PermissionStatusUi.Available,
                    primaryActionLabel = "已授权",
                ),
            ),
        )
        val memoryState = AgentMemoryUiState(
            isLoading = false,
            enabled = true,
            savedContent = "# Memory",
            draft = "# Memory",
        )

        @androidx.compose.runtime.Composable
        fun renderScreen(index: Int) {
            when (index) {
                0 -> SettingsScreen(context = activity, onNavigate = {}, onBack = {})
                1 -> AppearanceSettingsScreen(onBack = {})
                2 -> AssistantOverlaySettingsScreen(onBack = {})
                3 -> SystemEnhanceScreen(onAction = {})
                4 -> ExtensionHubScreen(context = activity, onBack = {})
                5 -> AgentSkillsScreen(state = skillsState, onAction = {})
                6 -> SubagentSettingsScreen(onBack = {})
                7 -> DataBackupScreen(
                    context = activity,
                    onBack = {},
                    onExport = { error("unused") },
                    onImport = { error("unused") },
                )
                8 -> PermissionHealthScreen(state = permissionsState, onAction = {})
                9 -> AgentToolsScreen(state = toolsState, onAction = {})
                10 -> WebToolsSettingsScreen(onBack = {})
                11 -> AppInspectSettingsScreen(onBack = {})
                12 -> AgentMemoryScreen(state = memoryState, onAction = {})
            }
        }

        try {
            activity.setContent {
                key(screenIndex) {
                    AgentAppTheme(appearance = appearance, provideGlassHost = true) {
                        renderScreen(screenIndex)
                    }
                }
            }
            looper.idle()
            measureAndLayoutActivity(activity)
            looper.idle()

            for ((label, settings) in appearances) {
                appearance = settings
                for ((index, case) in screenCases.withIndex()) {
                    screenIndex = index
                    looper.idle()
                    measureAndLayoutActivity(activity)
                    looper.idle()

                    val nodes = collectSemanticsNodes(activity.window.decorView)
                    assertTrue(
                        "[$label/${case.name}] expected non-empty semantics tree",
                        nodes.isNotEmpty(),
                    )
                    val mergedNodes = collectSemanticsNodes(activity.window.decorView, merged = true)
                    val texts = (nodes + mergedNodes)
                        .flatMap { node -> node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } }
                        .toSet()
                    val expectedTitle = activity.getString(case.titleRes)
                    assertTrue(
                        "[$label/${case.name}] expected title '$expectedTitle' in semantics, " +
                            "nodes=${nodes.size}, merged=${mergedNodes.size}, got $texts",
                        texts.any { it.contains(expectedTitle) },
                    )
                }
            }
        } finally {
            controller.pause().stop().destroy()
            ReflectionHelpers.setField(appInfo, "localeConfigRes", previousLocaleConfig)
        }
    }

    @Test
    fun skillsRowToggleEmitsActionThroughCouiItem() {
        val state = AgentSkillsUiState(
            isLoading = false,
            skills = listOf(
                SkillItemUi(
                    id = "demo-skill",
                    name = "Demo Skill",
                    description = "测试技能描述",
                    source = "builtin",
                    installed = true,
                    enabled = true,
                    capabilities = emptyList(),
                ),
                SkillItemUi(
                    id = "user-skill",
                    name = "User Skill",
                    description = "用户技能描述",
                    source = "user",
                    installed = true,
                    enabled = false,
                    capabilities = emptyList(),
                ),
            ),
        )
        val actions = mutableListOf<AgentSkillsAction>()
        ComposeTestHarness().use { h ->
            val closeText = h.activity.getString(R.string.action_close)
            val deleteText = h.activity.getString(R.string.ui_delete_3755f5)
            h.setContent {
                AgentAppTheme(
                    appearance = AppearanceSettings(
                        themeMode = AppearanceThemeMode.LIGHT,
                        monetEnabled = true,
                        accentColor = AppearanceAccentColor.BLUE,
                    ),
                    provideGlassHost = true,
                ) {
                    AgentSkillsScreen(state = state, onAction = { actions += it })
                }
            }
            h.pump()

            // 1) 无三点按钮节点
            val moreLabel = h.activity.getString(R.string.skills_more_named, "Demo Skill")
            assertFalse("Skills 行不应保留三点菜单按钮", h.allTexts.contains(moreLabel))
            assertFalse(
                h.allNodes.any { node ->
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { cd ->
                        cd.contains("更多操作") || cd.contains("More actions for")
                    }
                },
            )

            // 2) 点行只弹说明、不发 ToggleSkill；内置技能无删除；关闭弹窗正常
            val row = findSkillRowNode(h, "Demo Skill")
            assertEquals(true, h.onClick(row))
            h.pump()
            assertTrue("点行不得发出 ToggleSkill: $actions", actions.filterIsInstance<AgentSkillsAction.ToggleSkill>().isEmpty())
            assertTrue(h.allTexts.contains("测试技能描述"))
            assertTrue(h.allTexts.contains(closeText))
            assertFalse("内置技能说明弹窗不应有删除按钮", h.allTexts.contains(deleteText))
            h.clickByText(closeText)
            h.pump()
            h.settle()
            assertFalse("关闭后说明弹窗内容应释放", h.allTexts.contains(closeText))
            assertTrue(actions.isEmpty())

            // 3) 点 Switch 节点只发出一次 ToggleSkill，且不弹说明
            val switchNode = h.allNodes.firstOrNull { node ->
                (node.config.getOrNull(SemanticsProperties.Role) == Role.Switch ||
                    node.config.contains(SemanticsProperties.ToggleableState)) &&
                    node.config.contains(SemanticsActions.OnClick)
            }
            assertTrue("Expected clickable Switch semantics node", switchNode != null)
            assertTrue("Switch 与行点击语义应独立", switchNode!!.id != row.id)
            assertEquals(true, h.onClick(switchNode))
            h.pump()
            val toggles = actions.filterIsInstance<AgentSkillsAction.ToggleSkill>()
            assertEquals("点 Switch 应恰好发出一次 ToggleSkill: $actions", 1, toggles.size)
            assertEquals("demo-skill", toggles.single().skillId)
            assertFalse(toggles.single().enabled)
            assertFalse("点开关不得弹出说明弹窗", h.allTexts.contains(closeText))

            // 4) 用户技能删除入口在说明弹窗内，点击后保留原确认删除流程
            h.onClick(findSkillRowNode(h, "User Skill"))
            h.pump()
            assertTrue(h.allTexts.contains(deleteText))
            h.clickByText(deleteText)
            h.pump()
            h.settle()
            assertTrue("删除前应弹出确认框", h.allTexts.contains(h.activity.getString(R.string.ui_delete_user_skills_f319a9)))
            assertTrue(actions.none { it is AgentSkillsAction.DeleteSkill })
            h.clickByText(deleteText)
            h.pump()
            assertEquals(1, actions.filterIsInstance<AgentSkillsAction.DeleteSkill>().size)
            assertEquals(1, actions.filterIsInstance<AgentSkillsAction.ToggleSkill>().size)
        }
    }

    private fun findSkillRowNode(h: ComposeTestHarness, title: String): SemanticsNode {
        fun subtreeTexts(node: SemanticsNode): List<String> {
            val texts = mutableListOf<String>()
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().forEach { texts += it.text }
            node.children.forEach { texts += subtreeTexts(it) }
            return texts
        }
        return h.allNodes.firstOrNull { node ->
            node.config.contains(SemanticsActions.OnClick) &&
                node.config.getOrNull(SemanticsProperties.Role) != Role.Switch &&
                subtreeTexts(node).any { it == title }
        } ?: error("Expected clickable Skill row '$title' in semantics")
    }

    @Test
    fun batchASourcesHaveNoMiuixAndUseCouiComponents() {
        val root = listOf(File("."), File("app")).map { it.absoluteFile }.firstOrNull { dir ->
            File(dir, "src/main/kotlin/io/github/qilaiwing/eta/ui/screens/settings").isDirectory
        } ?: error("Cannot locate app module from ${File(".").absolutePath}")
        val base = File(root, "src/main/kotlin/io/github/qilaiwing/eta/ui/screens")
        val batches = listOf(
            "settings", "enhance", "extensions", "skills", "subagent",
            "backup", "permissions", "tools", "memory",
        )
        val files = batches.flatMap { batch ->
            File(base, batch).listFiles { file -> file.isFile && file.extension == "kt" }?.toList().orEmpty()
        }
        assertTrue("Expected batch A source files", files.size >= 12)
        val legacyPackage = listOf("top", "yukonga", "miuix").joinToString(".")
        val legacyTheme = "Miuix" + "Theme"
        val legacyIcons = "Miuix" + "Icons"
        for (file in files) {
            val source = file.readText()
            assertFalse("${file.name} must not reference legacy package", source.contains(legacyPackage))
            assertFalse("${file.name} must not reference legacy theme", source.contains(legacyTheme))
            assertFalse("${file.name} must not reference legacy icons", source.contains(legacyIcons))
            if (source.contains("@Composable")) {
                assertTrue(
                    "${file.name} should use Eta COUI layer",
                    source.contains("io.github.qilaiwing.eta.ui.coui."),
                )
            }
        }
        val helper = File(root, "src/main/kotlin/io/github/qilaiwing/eta/ui/coui/EtaSettingsComponents.kt")
        val helperSource = helper.readText()
        for (token in listOf(
            "com.itos.coui.layout.Group",
            "com.itos.coui.layout.Item",
            "com.itos.coui.layout.Divider",
            "com.itos.coui.layout.Footer",
            "com.itos.coui.text.Text",
        )) {
            assertTrue("EtaSettingsComponents should wrap $token", helperSource.contains(token))
        }
        assertTrue(helperSource.contains("EtaTheme"))
        assertTrue(helperSource.contains("EtaColors") || helperSource.contains("EtaTheme.colors"))
        assertTrue(helperSource.contains("EtaIcons"))
        assertFalse(helperSource.contains(legacyPackage))
    }

    private fun measureAndLayoutActivity(activity: ComponentActivity) {
        val decor = activity.window.decorView
        val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        decor.measure(widthSpec, heightSpec)
        decor.layout(0, 0, 1080, 2400)
    }

    private fun collectSemanticsNodes(root: View, merged: Boolean = false): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun visitView(view: View) {
            if (view is AbstractComposeView) {
                val child = view.getChildAt(0)
                if (child != null) {
                    runCatching {
                        val semanticsOwner = child.javaClass.getMethod("getSemanticsOwner").invoke(child)
                        val rootMethod = if (merged) "getRootSemanticsNode" else "getUnmergedRootSemanticsNode"
                        val rootNode = semanticsOwner.javaClass.getMethod(rootMethod).invoke(semanticsOwner) as SemanticsNode
                        fun collect(node: SemanticsNode) {
                            result.add(node)
                            node.children.forEach(::collect)
                        }
                        collect(rootNode)
                    }
                }
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) {
                    visitView(view.getChildAt(index))
                }
            }
        }
        visitView(root)
        return result
    }
}
