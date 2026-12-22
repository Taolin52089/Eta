package io.github.qilaiwing.eta.ui.markdown.rich

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MermaidInlineRenderModelTest {
    @Test
    fun parsesSuccessfulRenderReport() {
        val report = parseMermaidInlineRenderReport(
            """{"ok":true,"width":312,"height":268.4,"error":null}""",
        )
        assertNotNull(report)
        assertEquals(true, report!!.ok)
        assertEquals(312f, report.width, 0.001f)
        assertEquals(268.4f, report.height, 0.001f)
        assertNull(report.error)
    }

    @Test
    fun parsesFailedRenderReportAndNormalizesError() {
        val report = parseMermaidInlineRenderReport(
            """{"ok":false,"width":0,"height":0,"error":"  Syntax\n error  "}""",
        )
        assertNotNull(report)
        assertFalse(report!!.ok)
        assertEquals("Syntax error", report.error)
    }

    @Test
    fun rejectsMalformedOrMissingPayload() {
        assertNull(parseMermaidInlineRenderReport(null))
        assertNull(parseMermaidInlineRenderReport(""))
        assertNull(parseMermaidInlineRenderReport("not json"))
        assertNull(parseMermaidInlineRenderReport("[]"))
        assertNull(parseMermaidInlineRenderReport("""{"width":10}"""))
        assertNull(parseMermaidInlineRenderReport("""{"ok":"yes"}"""))
    }

    @Test
    fun resolvesStateFromBridgePayload() {
        val rendered = resolveMermaidInlineRenderState(
            """{"ok":true,"width":300,"height":260,"error":null}""",
        )
        assertEquals(MermaidInlineRenderState.Rendered(260f), rendered)

        val failed = resolveMermaidInlineRenderState(
            """{"ok":false,"width":0,"height":0,"error":"Parse error on line 2"}""",
        )
        assertTrue(failed is MermaidInlineRenderState.Failed)
        assertEquals("Parse error on line 2", (failed as MermaidInlineRenderState.Failed).message)

        val invalid = resolveMermaidInlineRenderState("garbage")
        assertTrue(invalid is MermaidInlineRenderState.Failed)
    }

    @Test
    fun clampsInlineHeightToSafeRange() {
        assertEquals(140f, clampMermaidInlineHeightDp(24f), 0.001f)
        assertEquals(140f, clampMermaidInlineHeightDp(0f), 0.001f)
        assertEquals(220f, clampMermaidInlineHeightDp(Float.NaN), 0.001f)
        assertEquals(140f, clampMermaidInlineHeightDp(-10f), 0.001f)
        assertEquals(268f, clampMermaidInlineHeightDp(268f), 0.001f)
        assertEquals(460f, clampMermaidInlineHeightDp(1200f), 0.001f)
        assertEquals(460f, clampMermaidInlineHeightDp(Float.POSITIVE_INFINITY), 0.001f)
    }

    @Test
    fun clampsRenderedHeightFromBridge() {
        val tiny = resolveMermaidInlineRenderState("""{"ok":true,"width":100,"height":20}""")
        assertEquals(MermaidInlineRenderState.Rendered(140f), tiny)
        val huge = resolveMermaidInlineRenderState("""{"ok":true,"width":100,"height":9999}""")
        assertEquals(MermaidInlineRenderState.Rendered(460f), huge)
    }

    @Test
    fun buildsEscapedRenderScript() {
        val script = buildMermaidInlineRenderScript(
            code = "sequenceDiagram\nA->>B: \"hi\" \\\n</script>",
            isDark = true,
            backgroundColorCss = "#16171a",
        )
        assertTrue(script.startsWith("window.renderMermaid(\"sequenceDiagram\\nA->>B: \\\"hi\\\" \\\\"))
        assertTrue(script.contains(", true, \"#16171a\");"))
        assertFalse(script.contains("\n"))
    }

    @Test
    fun convertsBackgroundColorToCss() {
        assertEquals("#16171a", mermaidInlineBackgroundCss(0xFF16171A.toInt()))
        assertEquals("rgba(255, 0, 128, 0.502)", mermaidInlineBackgroundCss(0x80FF0080.toInt()))
    }
}
