package io.github.qilaiwing.eta.ui.coui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 阶段 4 Batch B 页面迁移守卫：
 * - providers/mcp/scheduled/projects/voice/imagegen 页面不再直接依赖 Miuix 浮层、旧控件与主题；
 * - 页面使用 Eta 浮层/控件包装；
 * - 除 ui/coui 包装层与 TopBarButtons 外，应用与测试源码不直接挂载未包装的 COUI Menu / CouiSheetButton / TopAppBarButton。
 */
class BatchBMigrationGuardTest {
    private val batchBDirs = listOf("providers", "mcp", "scheduled", "projects", "voice", "imagegen")

    private fun projectRoot(): File {
        val candidates = listOf(File("."), File(".."), File("../.."))
            .map { it.absoluteFile.normalize() }
        return candidates.firstOrNull { File(it, "app/src/main/kotlin").isDirectory }
            ?: candidates.firstOrNull { File(it, "src/main/kotlin").isDirectory }?.parentFile
            ?: error("Cannot locate project root from ${File(".").absolutePath}")
    }

    private fun batchBFiles(): List<Pair<String, String>> {
        val root = projectRoot()
        return batchBDirs.flatMap { dir ->
            val base = File(root, "app/src/main/kotlin/io/github/qilaiwing/eta/ui/screens/$dir")
            if (!base.isDirectory) emptyList() else base.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .map { file -> file.relativeTo(root).invariantSeparatorsPath to file.readText() }
                .toList()
        }
    }

    @Test
    fun batchBPagesHaveNoMiuixReferences() {
        val files = batchBFiles()
        assertTrue("Batch B page files should exist", files.isNotEmpty())
        val legacyPackage = listOf("top", "yukonga", "miuix").joinToString(".")
        val legacyTheme = "Miuix" + "Theme"
        val legacyIcons = "Miuix" + "Icons"
        val forbidden = listOf(
            legacyPackage,
            legacyTheme,
            legacyIcons,
            "rememberSymbolPainter",
            "GlassDialog",
            "GlassBottomSheet",
            "GlassDropdownPreference",
            "GlassSpinnerPreference",
            "GlassPopup",
            "GlassTransformPopup",
            "GlassTextField",
            "TooltipBox",
            "RichTooltip",
            "BasicComponent",
            "SmallTitle",
            "ArrowPreference",
            "SwitchPreference",
            "CheckboxPreference",
        )
        for ((path, text) in files) {
            for (token in forbidden) {
                assertFalse("$path must not contain $token", text.contains(token))
            }
        }
    }

    @Test
    fun batchBPagesUseEtaOverlayAndControlWrappers() {
        val combined = batchBFiles().joinToString("\n") { it.second }
        val expected = listOf(
            "EtaDialog",
            "EtaConfirmDialog",
            "EtaBottomSheet",
            "EtaDropdownPreference",
            "EtaDropdownPreference",
            "EtaAnchoredMenu",
            "EtaSwitchItem",
            "EtaCheckbox",
            "EtaText",
            "SettingsTextField",
            "SecureTextField",
        )
        for (token in expected) {
            assertTrue("Batch B pages should use $token", combined.contains(token))
        }
    }

    @Test
    fun noUnwrappedCouiMenuSheetButtonOrTopAppBarButtonInAppOrTests() {
        val root = projectRoot()
        val allowed = setOf(
            "app/src/main/kotlin/io/github/qilaiwing/eta/ui/coui/EtaMenu.kt",
            "app/src/main/kotlin/io/github/qilaiwing/eta/ui/coui/EtaOverlays.kt",
            "app/src/main/kotlin/io/github/qilaiwing/eta/ui/components/TopBarButtons.kt",
        )
        val rawMenuCall = Regex("""\bMenu\(""")
        val rawMenuImport = "import com.itos.coui.menu.Menu"
        val rawSheetButtonImport = "import com.itos.coui.sheet.CouiSheetButton"
        val rawTopBarButtonImport = "import com.itos.coui.topappbar.TopAppBarButton"
        for (sourceSet in listOf("app/src/main/kotlin", "app/src/test/kotlin")) {
            val base = File(root, sourceSet)
            if (!base.isDirectory) continue
            base.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { file ->
                    val rel = file.relativeTo(root).invariantSeparatorsPath
                    if (rel in allowed || rel.endsWith("BatchBMigrationGuardTest.kt")) return@forEach
                    val text = file.readText()
                    assertFalse("$rel must not import raw COUI Menu", text.contains(rawMenuImport))
                    assertFalse("$rel must not mount raw COUI Menu", rawMenuCall.containsMatchIn(text))
                    assertFalse("$rel must not import raw CouiSheetButton", text.contains(rawSheetButtonImport))
                    assertFalse("$rel must not mount raw CouiSheetButton", text.contains("CouiSheetButton("))
                    assertFalse("$rel must not import raw TopAppBarButton", text.contains(rawTopBarButtonImport))
                    assertFalse("$rel must not mount raw TopAppBarButton", text.contains("TopAppBarButton("))
                }
        }
    }
}
