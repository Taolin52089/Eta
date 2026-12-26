package io.github.qilaiwing.eta.ui.coui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 守卫所有主源码 `EtaIcon(` 调用都显式使用 [EtaIconSizes] 五档尺寸 token：
 * Meta 16dp / Inline 18dp / ListAction 20dp / Standard 24dp / Emphasis 28dp。
 *
 * 仅以下明确例外保持原样：
 * - `EtaVideoCard.kt` 的 `Videocam` 36dp 装饰水印（低透明度背景插画，不属于 UI 图标档位）；
 * - `AgentModelPicker.kt` 的 `ModelBrandMark` 品牌头像占位字形（按容器直径 `size * 0.56f` 等比缩放）；
 * - 输入栏专属尺寸体系（`AgentChatInputBar.kt` / `SpeechControls.kt`）：`ChatInputActionIconSize=24dp`、
 *   `SpeechDictationGlyphSize=24dp` 常量，以及 `StreamingInterruptChip` 14dp 发送图标、
 *   `PendingImageStrip` 11dp 移除徽标、语音反馈 15dp 取消图标；由输入栏任务自管，不做 token 机械替换。
 */
class EtaIconSizeUsageTest {

    private val allowedTokens = setOf(
        "EtaIconSizes.Meta",
        "EtaIconSizes.Inline",
        "EtaIconSizes.ListAction",
        "EtaIconSizes.Standard",
        "EtaIconSizes.Emphasis",
    )

    private fun projectRoot(): File {
        val candidates = listOf(File("."), File(".."), File("../.."))
            .map { it.absoluteFile.normalize() }
        return candidates.firstOrNull { File(it, "app/src/main/kotlin").isDirectory }
            ?: candidates.firstOrNull { File(it, "src/main/kotlin").isDirectory }?.parentFile
            ?: error("Cannot locate project root from ${File(".").absolutePath}")
    }

    private fun isDocumentedException(rel: String, body: String, sizeArg: String): Boolean {
        if (rel.endsWith("EtaVideoCard.kt") && body.contains("EtaIcons.Videocam") && sizeArg == "36.dp") return true
        if (rel.endsWith("AgentModelPicker.kt") && body.contains("EtaIcons.Router") && sizeArg == "size * 0.56f") return true
        if (rel.endsWith("AgentChatInputBar.kt") && sizeArg in setOf("ChatInputActionIconSize", "14.dp", "11.dp")) return true
        if (rel.endsWith("SpeechControls.kt") && (sizeArg == "SpeechDictationGlyphSize" || sizeArg == "15.dp")) return true
        return false
    }

    @Test
    fun everyEtaIconCallUsesExplicitSizeTokenOrDocumentedException() {
        val root = File(projectRoot(), "app/src/main/kotlin")
        assertTrue("main source root missing: $root", root.isDirectory)

        var callCount = 0
        var exceptionCount = 0
        val offenders = mutableListOf<String>()

        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            val rel = file.relativeTo(root).invariantSeparatorsPath
            if (rel == "io/github/qilaiwing/eta/ui/coui/EtaIcon.kt") return@forEach
            val text = file.readText()
            var idx = 0
            while (true) {
                idx = text.indexOf("EtaIcon(", idx)
                if (idx < 0) break
                val open = idx + "EtaIcon".length
                var depth = 0
                var end = -1
                for (i in open until text.length) {
                    when (text[i]) {
                        '(' -> depth++
                        ')' -> {
                            depth--
                            if (depth == 0) {
                                end = i
                                break
                            }
                        }
                    }
                }
                if (end < 0) {
                    offenders += "$rel: unbalanced EtaIcon( call"
                    break
                }
                callCount++
                val line = text.substring(0, idx).count { it == '\n' } + 1
                val body = text.substring(open + 1, end)
                val sizeStart = body.indexOf(".size(")
                if (sizeStart < 0) {
                    offenders += "$rel:$line missing explicit Modifier.size(EtaIconSizes.*)"
                    idx = end + 1
                    continue
                }
                val sopen = sizeStart + ".size".length
                var d = 0
                var send = -1
                for (j in sopen until body.length) {
                    when (body[j]) {
                        '(' -> d++
                        ')' -> {
                            d--
                            if (d == 0) {
                                send = j
                                break
                            }
                        }
                    }
                }
                if (send < 0) {
                    offenders += "$rel:$line unbalanced .size()"
                    idx = end + 1
                    continue
                }
                val sizeArg = body.substring(sopen + 1, send).replace(Regex("\\s+"), " ").trim()
                when {
                    sizeArg in allowedTokens -> Unit
                    // 视频卡主播放按钮：可直放用 Emphasis(28dp) 播放三角，否则用 ListAction(20dp) 外链图标。
                    rel.endsWith("EtaVideoCard.kt") &&
                        body.contains("EtaIcons.Play") &&
                        sizeArg == "if (directPlayable) EtaIconSizes.Emphasis else EtaIconSizes.ListAction" -> Unit
                    isDocumentedException(rel, body, sizeArg) -> exceptionCount++
                    else -> offenders += "$rel:$line uses '$sizeArg' (expected one of $allowedTokens)"
                }
                idx = end + 1
            }
        }

        assertTrue("expected a meaningful number of EtaIcon calls, found $callCount", callCount >= 200)
        assertEquals(
            "All EtaIcon calls must use EtaIconSizes token or documented exception:\n${offenders.joinToString("\n")}",
            0,
            offenders.size,
        )
        assertEquals("Only the documented exceptions may bypass tokens", 9, exceptionCount)
    }
}
