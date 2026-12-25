package io.github.qilaiwing.eta.agent.mcp.server

import io.github.qilaiwing.eta.agent.inspect.AppInspectConfig
import io.github.qilaiwing.eta.agent.inspect.AppInspectPreferences
import io.github.qilaiwing.eta.agent.inspect.AppInspectTier
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.tool.AgentToolRequirements
import io.github.qilaiwing.eta.config.Prefs
import org.robolectric.RuntimeEnvironment
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class McpServerToolPolicyTest {
    /** 新增本地工具时必须显式决定是否对外：要么归入分级，要么登记在这里的不对外清单。 */
    @Test
    fun everyLocalToolIsClassifiedOrExplicitlyExcluded() {
        val excluded = setOf(
            "memory_get", "memory_write", "character_memory_get", "character_memory_write",
            "skills_list", "skills_read", "skills_read_resource", "skills_list_curated",
            "skills_inspect_github", "skills_install_from_github", "generate_image",
            "update_task_list", "ask_user_question", "app_inspect",
        )
        val unclassified = AgentToolRequirements.toolNames - McpServerToolPolicy.classifiedToolNames - excluded
        assertEquals(emptySet<String>(), unclassified)
        excluded.forEach { assertNull(it, McpServerToolPolicy.tierOf(it)) }
        assertNull("ask_user_question 绝不暴露给 MCP 客户端", McpServerToolPolicy.tierOf("ask_user_question"))
        assertEquals(emptySet<McpExposureTier>(), McpServerToolPolicy.tiersOf("ask_user_question"))
        assertFalse("ask_user_question" in McpServerToolPolicy.classifiedToolNames)
        assertNull("app_inspect 绝不暴露给 MCP 客户端", McpServerToolPolicy.tierOf("app_inspect"))
        assertNull(
            "app_inspect 绝不暴露给 MCP 客户端",
            McpServerToolPolicy.tierOf("app_inspect", JSONObject().put("action", "view_tree")),
        )
        assertEquals(emptySet<McpExposureTier>(), McpServerToolPolicy.tiersOf("app_inspect"))
        assertFalse("app_inspect" in McpServerToolPolicy.classifiedToolNames)
    }

    @Test
    fun askUserQuestionIsNeverExposedInMcpServerToolList() {
        val context = RuntimeEnvironment.getApplication()
        Prefs.initLocal(context)
        val names = McpServerToolBridge.availableFunctions(context, allowRoot = true)
            .map { it.getString("name") }
        assertFalse("ask_user_question 不应对 MCP 客户端暴露", "ask_user_question" in names)
    }

    @Test
    fun appInspectIsNeverExposedInMcpServerToolListEvenWhenEnabled() {
        val context = RuntimeEnvironment.getApplication()
        Prefs.initLocal(context)
        val prefs = AppInspectPreferences.preferences(context)
        val original = AppInspectConfig.fromPreferences(prefs)
        try {
            AppInspectConfig.saveToPreferences(
                prefs,
                AppInspectConfig(
                    enabled = true,
                    tier = AppInspectTier.ADVANCED,
                    advancedRiskAccepted = true,
                    allowSecureWindow = true,
                    redactSensitiveFields = false,
                ),
            )
            val names = McpServerToolBridge.availableFunctions(context, allowRoot = true)
                .map { it.getString("name") }
            assertFalse("app_inspect 不应在 MCP 客户端暴露", "app_inspect" in names)
        } finally {
            AppInspectConfig.saveToPreferences(prefs, original)
        }
    }

    @Test
    fun toolResultMapsErrorsAndDataUrlImages() {
        val result = McpServerToolBridge.toCallToolResult(
            AgentModelClient.ToolResult(
                content = JSONObject().put("ok", false).put("code", "NO_OBSERVATION").toString(),
                images = listOf(
                    AgentModelClient.ModelImage(reference = "data:image/png;base64,AAAA", mimeType = "image/png", bytes = 3),
                    AgentModelClient.ModelImage(reference = "/sdcard/a.png", mimeType = "image/png", bytes = 3),
                ),
            ),
        )
        assertTrue(result.getBoolean("isError"))
        val content = result.getJSONArray("content")
        assertEquals(3, content.length())
        assertEquals("NO_OBSERVATION", JSONObject(content.getJSONObject(0).getString("text")).getString("code"))
        assertEquals("image", content.getJSONObject(1).getString("type"))
        assertEquals("image/png", content.getJSONObject(1).getString("mimeType"))
        assertEquals("AAAA", content.getJSONObject(1).getString("data"))
        assertEquals("text", content.getJSONObject(2).getString("type"))

        val ok = McpServerToolBridge.toCallToolResult(AgentModelClient.ToolResult("{\"ok\":true}"))
        assertFalse(ok.getBoolean("isError"))
    }
}
