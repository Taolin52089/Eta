package io.github.qilaiwing.eta.ui.coui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * COUI 迁移收尾守卫（对照 COUI-Kit 17.0.2 接入规范）：
 * - EtaButton 不得默认采样窗口源（BottomSheet 内自采样递归、Dialog 内双重模糊）；
 * - EtaBottomSheet 不得暴露 COUI 17.0.2 尚不支持的 placement 参数；
 * - BottomSheet 正文不得重复加 navigationBarsPadding（Sheet 自带底栏/IME 避让）；
 * - EtaSwitchItem 整行须拥有 Role.Switch 语义，尾部滑块只保留拖动；
 * - 设置分组/页脚走 COUI 原生 Group/Footer，密钥框与 COUI TextField title 形态同构；
 * - 交互卡片控件走 COUI 组件，不再 Canvas/BasicTextField 自绘；
 * - 页面骨架统一 IME 避让，摘要菜单/Tooltip 使用捕获锚点定位；
 * - 已删除的死代码与过渡组件不得回潮。
 */
class CouiMigrationCompletionGuardTest {
    private fun mainSource(relativePath: String): String {
        val path = "src/main/kotlin/io/github/qilaiwing/eta/$relativePath"
        val file = listOf(File(path), File("app/$path")).firstOrNull { it.isFile }
            ?: error("Source not found: $path (cwd=${File(".").absolutePath})")
        return file.readText()
    }

    @Test
    fun etaButtonDoesNotSampleWindowBackdropByDefault() {
        val source = mainSource("ui/coui/EtaPrimitives.kt")
        assertFalse(
            "EtaButton must not fall back to the window backdrop in overlays",
            source.contains("rememberCouiWindowBackdrop"),
        )
    }

    @Test
    fun etaBottomSheetDoesNotExposeUnsupportedPlacement() {
        val source = mainSource("ui/coui/EtaOverlays.kt")
        val sheetSection = source.substringAfter("fun EtaBottomSheet(")
        assertFalse(
            "COUI 17.0.2 BottomSheet has no placement; EtaBottomSheet must not accept and drop it",
            sheetSection.contains("placement: CouiDialogPlacement"),
        )
    }

    @Test
    fun bottomSheetContentsDoNotRepeatNavigationBarsPadding() {
        val sheetFiles = listOf(
            "ui/components/AgentModelPicker.kt",
            "ui/components/chat/ContextCompactionSheet.kt",
            "ui/components/chat/FileActivityCard.kt",
            "ui/components/chat/MangaDetailSheet.kt",
            "ui/components/chat/MessageSourcesSheet.kt",
            "ui/components/chat/SubagentActivitySheet.kt",
            "ui/screens/projects/MoveToProjectSheet.kt",
            "ui/screens/projects/ProjectEditorSheet.kt",
            "ui/screens/providers/RemoteModelImportSheet.kt",
            "ui/screens/voice/SpeechAccountVoiceSheet.kt",
        )
        for (file in sheetFiles) {
            assertFalse(
                "$file is BottomSheet content and must not add navigationBarsPadding",
                mainSource(file).contains(".navigationBarsPadding()"),
            )
        }
    }

    @Test
    fun etaSwitchItemRowOwnsSwitchSemantics() {
        val source = mainSource("ui/coui/EtaSettingsComponents.kt")
        val switchItem = source.substringAfter("fun EtaSwitchItem(")
        assertTrue(
            "EtaSwitchItem row must be toggleable with Role.Switch",
            switchItem.contains("toggleable(checked, source, null, interactive, Role.Switch)"),
        )
        assertTrue(
            "EtaSwitchItem trailing switch must keep drag only (onCheckedChange = null)",
            switchItem.contains("onCheckedChange = null"),
        )
    }

    @Test
    fun settingsGroupAndFooterUseNativeCouiComponents() {
        val source = mainSource("ui/coui/EtaSettingsComponents.kt")
        val group = source.substringAfter("fun EtaSettingsGroup(").substringBefore("fun EtaTextFieldSurface(")
        assertTrue("EtaSettingsGroup must delegate to COUI Group", group.contains("Group("))
        assertFalse("EtaSettingsGroup must not hand-draw the card", group.contains("colors.card"))
        val footer = source.substringAfter("fun EtaFooter(").substringBefore("internal fun EtaCouiText(")
        assertTrue("EtaFooter must delegate to COUI Footer", footer.contains("Footer("))
    }

    @Test
    fun secureTextFieldMatchesCouiTextFieldTitleForm() {
        val source = mainSource("ui/components/SecureTextField.kt")
        assertTrue(source.contains("CouiTextFieldDefaults.titledContentPadding"))
        assertTrue(source.contains("BasicSecureTextField"))
        assertFalse("Floating label metrics must not return", source.contains("SecureLabelFloatingSp"))
    }

    @Test
    fun interactiveUiCardUsesCouiControls() {
        val source = mainSource("ui/markdown/rich/EtaInteractiveUiCard.kt")
        assertTrue(source.contains("EtaSlider("))
        assertTrue(source.contains("TextField("))
        assertFalse("Slider must not be hand-drawn on Canvas", source.contains("Canvas("))
        assertFalse("Text input must not use BasicTextField", source.contains("BasicTextField"))
    }

    @Test
    fun pageScaffoldsOwnImeInsets() {
        val source = mainSource("ui/components/ScaffoldPage.kt")
        assertTrue(source.contains("rememberCouiImeInsets()"))
        assertTrue(source.contains("windowInsetsPadding(imeInsets)"))
    }

    @Test
    fun summaryMenuAndTooltipUseCapturedAnchor() {
        val menu = mainSource("ui/coui/EtaMenu.kt")
        assertTrue(menu.contains("capturedAnchor = anchorBounds"))
        val tooltip = mainSource("ui/coui/EtaTooltip.kt")
        assertTrue(tooltip.contains("capturedAnchor = anchorBounds"))
        assertFalse("Tooltip must use COUI IME insets", tooltip.contains("WindowInsets.ime"))
    }

    @Test
    fun removedDeadComponentsStayRemoved() {
        val controls = mainSource("ui/coui/EtaControls.kt")
        assertFalse(controls.contains("fun EtaRadioButton("))
        assertFalse(controls.contains("fun EtaProgressBar("))
        for (removed in listOf(
            "ui/components/DialogActions.kt",
            "ui/components/ToolChip.kt",
            "ui/components/FeatureCard.kt",
        )) {
            val path = "src/main/kotlin/io/github/qilaiwing/eta/$removed"
            assertFalse(
                "$removed was removed as dead/transitional code",
                File(path).isFile || File("app/$path").isFile,
            )
        }
    }
}
