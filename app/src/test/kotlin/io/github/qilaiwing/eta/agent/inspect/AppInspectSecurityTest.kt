package io.github.qilaiwing.eta.agent.inspect

import io.github.qilaiwing.eta.agent.mcp.server.McpServerToolPolicy
import io.github.qilaiwing.eta.agent.scheduler.ScheduledTaskRunner
import io.github.qilaiwing.eta.agent.subagent.SubagentToolGuard
import io.github.qilaiwing.eta.agent.tool.ToolExecutionDecision
import io.github.qilaiwing.eta.data.model.ReasoningEffort
import io.github.qilaiwing.eta.data.model.ScheduledTask
import io.github.qilaiwing.eta.data.model.ScheduledTaskCapabilities
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInspectSecurityTest {
    private fun repoFile(relative: String): File =
        listOf(File(relative), File("app/$relative"), File("../$relative")).firstOrNull { it.isFile }
            ?: error("Cannot locate $relative from ${File(".").absolutePath}")

    @Test
    fun secureConfigurationOnlyTakesEffectInConfirmedAdvancedTier() {
        val standard = AppInspectConfig(
            enabled = true,
            tier = AppInspectTier.STANDARD,
            advancedRiskAccepted = true,
            allowSecureWindow = true,
            redactSensitiveFields = false,
        )
        assertEquals(AppInspectTier.STANDARD, standard.effectiveTier)
        assertFalse(standard.effectiveAllowSecureWindow)
        assertTrue(standard.effectiveRedactSensitiveFields)

        val advancedUnconfirmed = AppInspectConfig(
            enabled = true,
            tier = AppInspectTier.ADVANCED,
            advancedRiskAccepted = false,
            allowSecureWindow = true,
            redactSensitiveFields = false,
        )
        assertEquals(AppInspectTier.STANDARD, advancedUnconfirmed.effectiveTier)
        assertFalse(advancedUnconfirmed.effectiveAllowSecureWindow)
        assertTrue(advancedUnconfirmed.effectiveRedactSensitiveFields)

        val advancedConfirmed = advancedUnconfirmed.copy(advancedRiskAccepted = true)
        assertEquals(AppInspectTier.ADVANCED, advancedConfirmed.effectiveTier)
        assertTrue(advancedConfirmed.effectiveAllowSecureWindow)
        assertFalse(advancedConfirmed.effectiveRedactSensitiveFields)

        // 即使确认高级模式，未显式开启 allowSecureWindow 时仍禁止 FLAG_SECURE。
        assertFalse(advancedConfirmed.copy(allowSecureWindow = false).effectiveAllowSecureWindow)
    }

    @Test
    fun nativeSourceEnforcesUnifiedSecureGateAndOutputBudgetForAllActions() {
        val source = repoFile("scripts/native/inspect/eta_inspect.c").readText(Charsets.UTF_8)
        assertTrue(source.contains("static int check_secure_gate(ArtContext *ctx, bool allow_secure)"))
        assertTrue(source.contains("FLAG_SECURE_BLOCKED"))
        assertTrue(source.contains("FLAG_SECURE_UNVERIFIED"))
        assertTrue(source.contains("secure_state_known"))

        // inspect_object / find_instances / extract_list(target_ref) 都必须读取 allow_secure 并过门禁。
        val inspectObject = source.substringAfter("static int cmd_inspect_object(")
            .substringBefore("/* ---------------- mode = find_instances ---------------- */")
        assertTrue(inspectObject.contains("json_get_bool(req, \"allow_secure\", &allow_secure)"))
        assertTrue(inspectObject.contains("check_secure_gate(&ctx, allow_secure)"))
        assertTrue(inspectObject.contains("print_secure_gate_error(gate)"))
        assertTrue(inspectObject.contains("json_get_bool(req, \"redact_sensitive\", &redact_sensitive)"))

        val findInstances = source.substringAfter("static int cmd_find_instances(")
            .substringBefore("/* ---------------- main ---------------- */")
        assertTrue(findInstances.contains("json_get_bool(req, \"allow_secure\", &allow_secure)"))
        assertTrue(findInstances.contains("check_secure_gate(&ctx, allow_secure)"))
        assertTrue(findInstances.contains("print_secure_gate_error(gate)"))
        assertTrue(findInstances.contains("json_get_bool(req, \"redact_sensitive\", &redact_sensitive)"))

        val extractList = source.substringAfter("static int cmd_extract_list(")
            .substringBefore("/* ---------------- mode = inspect_object ---------------- */")
        assertTrue(extractList.contains("json_get_bool(req, \"allow_secure\", &allow_secure)"))
        assertTrue(extractList.contains("check_secure_gate(&ctx, allow_secure)"))
        assertTrue(extractList.contains("json_get_bool(req, \"redact_sensitive\", &redact_sensitive)"))
        assertTrue(extractList.contains("collect_windows_ex"))

        val viewTree = source.substringAfter("static int cmd_view_tree(")
            .substringBefore("/* ---------------- mode = extract_list ---------------- */")
        assertTrue(viewTree.contains("collect_windows_ex(&ctx, wins, 32, &windows_verified)"))
        assertTrue(viewTree.contains("if (!allow_secure && !windows_verified)"))

        // 输出预算：超过预算时提前结束并保持 JSON 合法。
        assertTrue(source.contains("jw_over_budget"))
        assertTrue(source.contains("output_truncated"))
        val jsonHeader = repoFile("scripts/native/inspect/eta_inspect_json.h").readText(Charsets.UTF_8)
        assertTrue(jsonHeader.contains("INSPECT_OUTPUT_BUDGET_BYTES"))
        assertTrue(jsonHeader.contains("static inline bool jw_over_budget"))
    }

    @Test
    fun nativeBinaryIsStrippedAarch64PieAndProbeContractStaysAligned() {
        val binary = repoFile("app/src/main/jniLibs/arm64-v8a/libeta_inspect.so")
        val bytes = binary.readBytes()
        assertTrue(bytes.size > 10_000)
        assertEquals(0x7f, bytes[0].toInt() and 0xff)
        assertEquals('E'.code, bytes[1].toInt() and 0xff)
        assertEquals('L'.code, bytes[2].toInt() and 0xff)
        assertEquals('F'.code, bytes[3].toInt() and 0xff)
        assertEquals(2, bytes[4].toInt() and 0xff) // ELFCLASS64
        val eType = (bytes[16].toInt() and 0xff) or ((bytes[17].toInt() and 0xff) shl 8)
        val eMachine = (bytes[18].toInt() and 0xff) or ((bytes[19].toInt() and 0xff) shl 8)
        assertEquals(3, eType) // ET_DYN (PIE)
        assertEquals(183, eMachine) // EM_AARCH64

        val source = repoFile("scripts/native/inspect/eta_inspect.c").readText(Charsets.UTF_8)
        for (token in listOf(
            "AppInspectCalibrationProbe",
            "magicA",
            "magicB",
            "STATIC_MAGIC",
            "sentinelStr",
            "sentinelUtf16",
            "sentinelArr",
            "windowManager",
            "windowManagerGlobal",
            "probeClassName",
            "ETA_INSPECT_CALIB_ASCII_OK",
            "ETA_ARR_0",
        )) {
            assertTrue("native probe contract missing $token", source.contains(token))
        }
        val probeSource = repoFile("app/src/main/kotlin/io/github/qilaiwing/eta/agent/inspect/AppInspectCalibrationProbe.kt")
            .readText(Charsets.UTF_8)
        assertTrue(probeSource.contains("PROFILE_VERSION = 2"))
        assertTrue(probeSource.contains("0x4554415F494E5350L"))
        assertTrue(probeSource.contains("0x3134313531363137L"))
        assertTrue(probeSource.contains("0x13572468"))
        assertTrue(probeSource.contains("ETA_INSPECT_CALIB_ASCII_OK"))
        assertTrue(probeSource.contains("透视校准中文OK"))
        assertTrue(probeSource.contains("STATIC_MAGIC"))
        assertTrue(probeSource.contains("HiddenApiBypass"))
    }

    @Test
    fun subagentScheduledTaskAndMcpAreNeverExposed() {
        for (readonly in listOf(false, true)) {
            val decision = SubagentToolGuard.evaluate("app_inspect", "{}", readonly)
            assertTrue(decision is ToolExecutionDecision.Reject)
            assertEquals("MAIN_AGENT_ONLY", (decision as ToolExecutionDecision.Reject).code)
        }
        assertNull(McpServerToolPolicy.tierOf("app_inspect"))
        assertNull(McpServerToolPolicy.tierOf("app_inspect", org.json.JSONObject().put("action", "view_tree")))

        val base = io.github.qilaiwing.eta.agent.model.provider.AgentModelClient.ModelConfig(
            baseUrl = "https://example.invalid/v1",
            apiKey = "k",
            model = "m",
            systemPrompt = "",
            appInspectTools = true,
            appInspectAdvanced = true,
        )
        val task = ScheduledTask(
            id = "task",
            name = "task",
            prompt = "prompt",
            capabilities = ScheduledTaskCapabilities(guiTools = true),
        )
        val scheduled = ScheduledTaskRunner.applyTaskPolicyToModelConfig(
            base = base,
            task = task,
            defaultReasoningEffort = ReasoningEffort.DEFAULT,
            globalBrowserTools = true,
            globalTerminalTools = true,
            globalDeviceDirectTools = true,
            globalDeviceSensitiveReadTools = true,
            globalDeviceSensitiveActionTools = true,
            globalSubagentTools = true,
        )
        assertFalse(scheduled.appInspectTools)
        assertFalse(scheduled.appInspectAdvanced)
    }
}
