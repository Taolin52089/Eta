package io.github.qilaiwing.eta.agent.inspect

import io.github.qilaiwing.eta.agent.model.catalog.AgentToolCatalog
import io.github.qilaiwing.eta.agent.tool.AgentToolCapabilities
import io.github.qilaiwing.eta.agent.tool.AgentToolRequirements
import io.github.qilaiwing.eta.agent.tool.RootRequirement
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInspectToolCatalogTest {
    @Test
    fun defaultCatalogDoesNotExposeAppInspect() {
        val tools = AgentToolCatalog.build(
            terminalTools = false,
            browserTools = false,
            capabilities = AgentToolCapabilities(rootAvailable = true),
        )
        assertTrue(tools.toolNames().none { it == AppInspectToolCatalog.TOOL_NAME })
        assertEquals(RootRequirement.REQUIRED, AgentToolRequirements.rootRequirement("app_inspect"))
    }

    @Test
    fun standardSchemaExposesOnlyStandardActionsAndRequiresRoot() {
        val tools = AgentToolCatalog.build(
            terminalTools = false,
            browserTools = false,
            appInspectTools = true,
            capabilities = AgentToolCapabilities(rootAvailable = true),
        )
        val function = tools.findFunction(AppInspectToolCatalog.TOOL_NAME)
        val properties = function.getJSONObject("parameters").getJSONObject("properties")
        assertEquals(
            listOf("view_tree", "extract_list"),
            properties.getJSONObject("action").getJSONArray("enum").toStringList(),
        )
        assertFalse(properties.has("class_query"))
        val description = function.getString("description")
        assertTrue(description.contains("密码"))
        assertTrue(description.contains("FLAG_SECURE"))
        assertTrue(description.contains("标准模式"))
        assertTrue(description.contains("应用透视"))
        assertTrue(description.contains("放行名单"))
        assertTrue(description.contains("默认禁止所有应用"))
        assertTrue(description.contains("不要反复调用"))
        assertFalse(description.contains("白名单"))
        assertFalse(description.contains("黑名单"))
        assertFalse(description.contains("档"))
        assertFalse(description.contains("内置保护"))
        assertFalse(description.contains("豁免"))
        assertTrue(
            properties.getJSONObject("package_name").getString("description").contains("放行名单"),
        )
        assertTrue(function.getJSONObject("parameters").getBoolean("additionalProperties").not())

        val rootless = AgentToolCatalog.build(
            terminalTools = false,
            browserTools = false,
            appInspectTools = true,
            capabilities = AgentToolCapabilities(rootAvailable = false),
        )
        assertTrue(rootless.toolNames().none { it == AppInspectToolCatalog.TOOL_NAME })
    }

    @Test
    fun advancedSchemaExposesAllFourActionsAndClassQuery() {
        val tools = AgentToolCatalog.build(
            terminalTools = false,
            browserTools = false,
            appInspectTools = true,
            appInspectAdvanced = true,
            capabilities = AgentToolCapabilities(rootAvailable = true),
        )
        val function = tools.findFunction(AppInspectToolCatalog.TOOL_NAME)
        val properties = function.getJSONObject("parameters").getJSONObject("properties")
        assertEquals(
            listOf("view_tree", "extract_list", "inspect_object", "find_instances"),
            properties.getJSONObject("action").getJSONArray("enum").toStringList(),
        )
        assertTrue(properties.has("class_query"))
        assertEquals("string", properties.getJSONObject("class_query").getString("type"))
        val advancedDescription = function.getString("description")
        assertTrue(advancedDescription.contains("高级模式"))
        assertFalse(advancedDescription.contains("档"))
        assertTrue(advancedDescription.contains("应用透视"))
        assertTrue(advancedDescription.contains("密码"))
        assertTrue(advancedDescription.contains("放行名单"))
        assertTrue(advancedDescription.contains("默认禁止所有应用"))
        assertFalse(advancedDescription.contains("白名单"))
        assertFalse(advancedDescription.contains("黑名单"))
        assertFalse(advancedDescription.contains("内置保护"))
        assertFalse(advancedDescription.contains("豁免"))
    }

    @Test
    fun advancedFlagDoesNotExposeToolWithoutToolsFlag() {
        val tools = AgentToolCatalog.build(
            terminalTools = false,
            browserTools = false,
            appInspectTools = false,
            appInspectAdvanced = true,
            capabilities = AgentToolCapabilities(rootAvailable = true),
        )
        assertTrue(tools.toolNames().none { it == AppInspectToolCatalog.TOOL_NAME })
    }

    private fun JSONArray.findFunction(name: String) =
        (0 until length())
            .map { getJSONObject(it).getJSONObject("function") }
            .single { it.getString("name") == name }

    private fun JSONArray.toolNames(): Set<String> =
        (0 until length()).mapTo(linkedSetOf()) { getJSONObject(it).getJSONObject("function").getString("name") }

    private fun JSONArray.toStringList(): List<String> =
        (0 until length()).map { getString(it) }
}
