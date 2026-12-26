package io.github.qilaiwing.eta.ui.coui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 阶段 7 验收守卫：Miuix 依赖、源码引用、ProGuard 规则与合规文档声明均已彻底移除。
 */
class Stage7MiuixRemovalGuardTest {
    private fun projectRoot(): File {
        val candidates = listOf(File("."), File(".."), File("../.."))
            .map { it.absoluteFile.normalize() }
        return candidates.firstOrNull { File(it, "app/src/main/kotlin").isDirectory }
            ?: candidates.firstOrNull { File(it, "src/main/kotlin").isDirectory }?.parentFile
            ?: error("Cannot locate project root from ${File(".").absolutePath}")
    }

    private fun legacyPackage(): String = listOf("top", "yukonga", "miuix").joinToString(".")
    private fun legacyBrand(): String = "miu" + "ix"

    @Test
    fun appAndTestSourcesHaveNoLegacyUiReferences() {
        val root = projectRoot()
        val legacy = legacyPackage()
        val scanned = listOf("app/src/main/kotlin", "app/src/test/kotlin")
            .map { File(root, it) }
            .filter { it.isDirectory }
        assertTrue("Expected app source directories", scanned.size == 2)
        val offenders = mutableListOf<String>()
        for (base in scanned) {
            base.walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .forEach { file ->
                    val text = file.readText()
                    if (text.contains(legacy)) {
                        offenders += file.relativeTo(root).invariantSeparatorsPath
                    }
                }
        }
        assertTrue("Legacy UI package references remain: $offenders", offenders.isEmpty())
    }

    @Test
    fun buildConfigProguardAndComplianceDocsHaveNoLegacyUiDeclarations() {
        val root = projectRoot()
        val brand = legacyBrand()
        val configFiles = listOf(
            "app/build.gradle.kts",
            "gradle/libs.versions.toml",
            "app/proguard-rules.pro",
        )
        for (rel in configFiles) {
            val file = File(root, rel)
            assertTrue("Expected $rel", file.isFile)
            val text = file.readText().lowercase()
            assertFalse("$rel must not declare $brand dependencies or rules", text.contains(brand))
        }
        val complianceDocs = listOf(
            "docs/THIRD_PARTY_NOTICES.md",
            "docs/UI_COMPONENTS.md",
            "docs/TECHNICAL.md",
            "README.md",
            "README_EN.md",
        )
        for (rel in complianceDocs) {
            val file = File(root, rel)
            assertTrue("Expected $rel", file.isFile)
            val text = file.readText().lowercase()
            assertFalse("$rel must not contain $brand declarations", text.contains(brand))
        }
        val build = File(root, "app/build.gradle.kts").readText()
        assertTrue("COUI dependency must remain", build.contains("libs.coui"))
        assertTrue("COUI icons dependency must remain", build.contains("libs.coui.icons"))
        val notices = File(root, "docs/THIRD_PARTY_NOTICES.md").readText()
        assertTrue("COUI license must be documented", notices.contains("COUI-Kit"))
        assertTrue("COUI MPL-2.0 must be documented", notices.contains("MPL-2.0"))
        assertTrue("COUI NOTICE must be documented", notices.contains("NOTICE"))
        assertTrue("COUI TRADEMARKS must be documented", notices.contains("TRADEMARKS"))
    }
}
