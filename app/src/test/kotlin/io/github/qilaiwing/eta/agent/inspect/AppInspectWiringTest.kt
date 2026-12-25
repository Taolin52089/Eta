package io.github.qilaiwing.eta.agent.inspect

import android.content.Context
import io.github.qilaiwing.eta.R
import io.github.qilaiwing.eta.agent.mcp.server.McpServerToolBridge
import io.github.qilaiwing.eta.agent.mcp.server.McpServerToolPolicy
import io.github.qilaiwing.eta.agent.model.AgentPromptBuilder
import io.github.qilaiwing.eta.agent.model.catalog.AgentToolCatalog
import io.github.qilaiwing.eta.agent.model.format.AgentTraceFormatter
import io.github.qilaiwing.eta.agent.model.provider.AgentModelClient
import io.github.qilaiwing.eta.agent.overlay.toolDisplayNameResource
import io.github.qilaiwing.eta.agent.runtime.AgentRuntimePolicy
import io.github.qilaiwing.eta.agent.runtime.AgentRuntimeRequestConfigResolver
import io.github.qilaiwing.eta.agent.runtime.ipc.AgentRuntimeWire
import io.github.qilaiwing.eta.agent.scheduler.ScheduledTaskRunner
import io.github.qilaiwing.eta.agent.skill.SkillContext
import io.github.qilaiwing.eta.agent.subagent.SubagentToolGuard
import io.github.qilaiwing.eta.agent.tool.AgentLocalTools
import io.github.qilaiwing.eta.agent.tool.AgentToolCapabilities
import io.github.qilaiwing.eta.agent.tool.RootRequirement
import io.github.qilaiwing.eta.agent.tool.ToolExecutionDecision
import io.github.qilaiwing.eta.data.model.ConversationTitleSettings
import io.github.qilaiwing.eta.data.model.ReasoningEffort
import io.github.qilaiwing.eta.data.model.ScheduledTask
import io.github.qilaiwing.eta.data.model.ScheduledTaskCapabilities
import io.github.qilaiwing.eta.data.model.SubagentSettings
import io.github.qilaiwing.eta.data.repository.RuntimeConfigRepository
import io.github.qilaiwing.eta.agent.memory.AgentMemoryContext
import io.github.qilaiwing.eta.ui.app.isSettingsDetailRoute
import io.github.qilaiwing.eta.ui.navigation.AppRoute
import io.github.qilaiwing.eta.ui.screens.settings.matchesSettingsEntry
import io.github.qilaiwing.eta.ui.state.buildToolsState
import kotlinx.serialization.json.Json
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppInspectWiringTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun modelConfigSerializationDefaultsAppInspectToolsToFalse() {
        val oldJson = """
            {"baseUrl":"https://example.invalid/v1","apiKey":"k","model":"m","systemPrompt":""}
        """.trimIndent()
        val decoded = json.decodeFromString<AgentModelClient.ModelConfig>(oldJson)
        assertFalse(decoded.appInspectTools)
        assertFalse(decoded.appInspectAdvanced)
        val encoded = json.encodeToString(
            AgentModelClient.ModelConfig.serializer(),
            decoded.copy(appInspectTools = true, appInspectAdvanced = true),
        )
        assertTrue(encoded.contains("appInspectTools"))
        assertTrue(encoded.contains("appInspectAdvanced"))
        val restored = json.decodeFromString<AgentModelClient.ModelConfig>(encoded)
        assertTrue(restored.appInspectTools)
        assertTrue(restored.appInspectAdvanced)
    }

    @Test
    fun runtimePolicyIntersectsRequestWithLocalAppInspectConfig() {
        val enabledPermissions = AgentRuntimePolicy.permissions(
            preferences = null,
            appInspectConfig = AppInspectConfig(enabled = true),
        )
        assertTrue(enabledPermissions.appInspectTools)
        assertFalse(enabledPermissions.appInspectAdvanced)

        val advancedPermissions = AgentRuntimePolicy.permissions(
            preferences = null,
            appInspectConfig = AppInspectConfig(
                enabled = true,
                tier = AppInspectTier.ADVANCED,
                advancedRiskAccepted = true,
            ),
        )
        assertTrue(advancedPermissions.appInspectTools)
        assertTrue(advancedPermissions.appInspectAdvanced)

        val unconfirmedAdvancedPermissions = AgentRuntimePolicy.permissions(
            preferences = null,
            appInspectConfig = AppInspectConfig(
                enabled = true,
                tier = AppInspectTier.ADVANCED,
                advancedRiskAccepted = false,
            ),
        )
        assertTrue(unconfirmedAdvancedPermissions.appInspectTools)
        assertFalse(unconfirmedAdvancedPermissions.appInspectAdvanced)

        val disabledPermissions = AgentRuntimePolicy.permissions(
            preferences = null,
            appInspectConfig = AppInspectConfig(enabled = false),
        )
        assertFalse(disabledPermissions.appInspectTools)
        assertFalse(disabledPermissions.appInspectAdvanced)

        val requested = baseConfig().copy(appInspectTools = true, appInspectAdvanced = true)
        val constrained = AgentRuntimePolicy.constrain(requested, advancedPermissions)
        assertTrue(constrained.appInspectTools)
        assertTrue(constrained.appInspectAdvanced)
        val standardConstrained = AgentRuntimePolicy.constrain(requested, enabledPermissions)
        assertTrue(standardConstrained.appInspectTools)
        assertFalse(standardConstrained.appInspectAdvanced)
        val disabledConstrained = AgentRuntimePolicy.constrain(requested, disabledPermissions)
        assertFalse(disabledConstrained.appInspectTools)
        assertFalse(disabledConstrained.appInspectAdvanced)
        assertFalse(
            AgentRuntimePolicy.constrain(
                baseConfig().copy(appInspectTools = false, appInspectAdvanced = true),
                advancedPermissions,
            ).appInspectAdvanced,
        )
    }

    @Test
    fun runtimeWireRoundTripsAppInspectFieldsAndOldBundleDefaultsFalse() {
        val request = AgentRuntimeWire.RunRequest(
            runId = "inspect-run",
            prompt = "hi",
            config = baseConfig().copy(appInspectTools = true, appInspectAdvanced = true),
            images = emptyList(),
        )
        val bundle = AgentRuntimeWire.toLegacyBundle(request)
        val restored = AgentRuntimeWire.runRequestFromBundle(bundle)
        assertTrue(restored.config.appInspectTools)
        assertTrue(restored.config.appInspectAdvanced)

        val legacyBundle = AgentRuntimeWire.toLegacyBundle(
            request.copy(config = baseConfig().copy(appInspectTools = false, appInspectAdvanced = false)),
        )
        legacyBundle.remove("app_inspect_tools")
        legacyBundle.remove("app_inspect_advanced")
        val legacyRestored = AgentRuntimeWire.runRequestFromBundle(legacyBundle)
        assertFalse(legacyRestored.config.appInspectTools)
        assertFalse(legacyRestored.config.appInspectAdvanced)
    }

    @Test
    fun requestConfigResolverPreservesEntryAppInspectFields() {
        val request = AgentRuntimeWire.RunRequest(
            runId = "voice-run",
            prompt = "hi",
            config = baseConfig().copy(
                providerId = "p",
                model = "m",
                appInspectTools = true,
                appInspectAdvanced = true,
            ),
            images = emptyList(),
            handoff = AgentRuntimeWire.EntryHandoff(
                id = "voice",
                source = AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE,
                payload = "{}",
            ),
        )
        val runtimeConfig = baseConfig().copy(providerId = "p", model = "m")
        val resolved = AgentRuntimeRequestConfigResolver.applyRuntimeConfig(request, runtimeConfig)
        assertTrue(resolved.config.appInspectTools)
        assertTrue(resolved.config.appInspectAdvanced)
    }

    @Test
    fun runtimeExposureRequiresMainUiHandoffAndNonScheduledRun() {
        val enabled = baseConfig().copy(appInspectTools = true, appInspectAdvanced = true)
        assertTrue(
            io.github.qilaiwing.eta.agent.runtime.AgentRuntimeRunExecutor.shouldExposeAppInspect(
                enabled,
                AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                scheduledRun = false,
            ),
        )
        assertFalse(
            io.github.qilaiwing.eta.agent.runtime.AgentRuntimeRunExecutor.shouldExposeAppInspect(
                enabled,
                AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE,
                scheduledRun = false,
            ),
        )
        assertFalse(
            io.github.qilaiwing.eta.agent.runtime.AgentRuntimeRunExecutor.shouldExposeAppInspect(
                enabled,
                "external_test",
                scheduledRun = false,
            ),
        )
        assertFalse(
            io.github.qilaiwing.eta.agent.runtime.AgentRuntimeRunExecutor.shouldExposeAppInspect(
                enabled,
                null,
                scheduledRun = false,
            ),
        )
        assertFalse(
            io.github.qilaiwing.eta.agent.runtime.AgentRuntimeRunExecutor.shouldExposeAppInspect(
                enabled,
                AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                scheduledRun = true,
            ),
        )
        assertFalse(
            io.github.qilaiwing.eta.agent.runtime.AgentRuntimeRunExecutor.shouldExposeAppInspect(
                baseConfig(),
                AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                scheduledRun = false,
            ),
        )
    }

    @Test
    fun titleGeneratorSubagentAndScheduledTaskForceAppInspectOff() {
        val base = baseConfig().copy(appInspectTools = true, appInspectAdvanced = true)
        val title = RuntimeConfigRepository.applyTitleGenerationSettings(base, ConversationTitleSettings())
        assertFalse(title.appInspectTools)
        assertFalse(title.appInspectAdvanced)

        val subagent = RuntimeConfigRepository.resolveSubagentModelConfig(
            primaryConfig = base,
            settings = SubagentSettings(),
            forked = false,
        ) { null }
        assertFalse(subagent.appInspectTools)
        assertFalse(subagent.appInspectAdvanced)

        val forked = RuntimeConfigRepository.resolveSubagentModelConfig(
            primaryConfig = base,
            settings = SubagentSettings(),
            forked = true,
        ) { null }
        assertFalse(forked.appInspectTools)
        assertFalse(forked.appInspectAdvanced)

        val task = ScheduledTask(
            id = "task",
            name = "task",
            prompt = "prompt",
            capabilities = ScheduledTaskCapabilities(),
        )
        val resolved = ScheduledTaskRunner.applyTaskPolicyToModelConfig(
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
        assertFalse(resolved.appInspectTools)
        assertFalse(resolved.appInspectAdvanced)
    }

    @Test
    fun subagentGuardAndMcpNeverExposeAppInspect() {
        for (readonly in listOf(false, true)) {
            val decision = SubagentToolGuard.evaluate("app_inspect", """{"action":"view_tree"}""", readonly)
            assertTrue(decision is ToolExecutionDecision.Reject)
            assertEquals("MAIN_AGENT_ONLY", (decision as ToolExecutionDecision.Reject).code)
        }
        assertNull(McpServerToolPolicy.tierOf("app_inspect"))
        val mcpDefaultCatalog = AgentToolCatalog.build(
            terminalTools = true,
            browserTools = true,
            capabilities = AgentToolCapabilities(rootAvailable = true),
        )
        assertTrue(
            (0 until mcpDefaultCatalog.length()).none {
                mcpDefaultCatalog.getJSONObject(it).getJSONObject("function").getString("name") == "app_inspect"
            },
        )
        val mcpFunctions = McpServerToolBridge.availableFunctions(context, allowRoot = true)
        assertTrue(mcpFunctions.none { it.getString("name") == "app_inspect" })
    }

    @Test
    fun promptExposesStandardAndAdvancedCapabilitiesOnlyWhenToolVisible() {
        val standard = AgentPromptBuilder.buildSystemMessages(
            config = baseConfig().copy(appInspectTools = true),
            skillContext = SkillContext.EMPTY,
            memoryContext = AgentMemoryContext.DISABLED,
            rootAvailable = true,
            visibleToolNames = setOf("app_inspect"),
        ).joinToString("\n") { it.content }
        assertTrue(standard.contains("<app_inspect>"))
        assertTrue(standard.contains("view_tree"))
        assertTrue(standard.contains("extract_list"))
        assertTrue(standard.contains("不得尝试 inspect_object"))
        assertTrue(standard.contains("FLAG_SECURE"))
        assertTrue(standard.contains("密码"))
        assertTrue(standard.contains("放行名单"))
        assertTrue(standard.contains("默认禁止所有应用"))
        assertTrue(standard.contains("不要反复调用"))
        assertTrue(standard.contains("设置页的放行名单"))
        assertFalse(standard.contains("白名单"))
        assertFalse(standard.contains("黑名单"))
        assertFalse(standard.contains("内置保护"))
        assertFalse(standard.contains("豁免"))
        assertFalse(standard.contains("仅高级模式"))

        val advanced = AgentPromptBuilder.buildSystemMessages(
            config = baseConfig().copy(appInspectTools = true, appInspectAdvanced = true),
            skillContext = SkillContext.EMPTY,
            memoryContext = AgentMemoryContext.DISABLED,
            rootAvailable = true,
            visibleToolNames = setOf("app_inspect"),
        ).joinToString("\n") { it.content }
        assertTrue(advanced.contains("<app_inspect>"))
        assertTrue(standard.contains("标准模式"))
        assertTrue(standard.contains("应用透视"))
        assertFalse(standard.contains("档位"))
        assertTrue(advanced.contains("inspect_object"))
        assertTrue(advanced.contains("find_instances"))
        assertTrue(advanced.contains("高级模式"))
        assertTrue(advanced.contains("应用透视"))
        assertTrue(advanced.contains("隐私边界"))
        assertTrue(advanced.contains("放行名单"))
        assertTrue(advanced.contains("默认禁止所有应用"))
        assertTrue(advanced.contains("不要反复调用"))
        assertFalse(advanced.contains("白名单"))
        assertFalse(advanced.contains("黑名单"))
        assertFalse(advanced.contains("内置保护"))
        assertFalse(advanced.contains("豁免"))
        assertFalse(advanced.contains("仅高级模式"))
        assertFalse(advanced.contains("档位"))

        val hiddenByVisibility = AgentPromptBuilder.buildSystemMessages(
            config = baseConfig().copy(appInspectTools = true, appInspectAdvanced = true),
            skillContext = SkillContext.EMPTY,
            memoryContext = AgentMemoryContext.DISABLED,
            rootAvailable = true,
            visibleToolNames = setOf("read_file"),
        ).joinToString("\n") { it.content }
        assertFalse(hiddenByVisibility.contains("<app_inspect>"))

        val hiddenByRoot = AgentPromptBuilder.buildSystemMessages(
            config = baseConfig().copy(appInspectTools = true),
            skillContext = SkillContext.EMPTY,
            memoryContext = AgentMemoryContext.DISABLED,
            rootAvailable = false,
            visibleToolNames = setOf("app_inspect"),
        ).joinToString("\n") { it.content }
        assertFalse(hiddenByRoot.contains("<app_inspect>"))

        val disabled = AgentPromptBuilder.buildSystemMessages(
            config = baseConfig().copy(appInspectTools = false),
            skillContext = SkillContext.EMPTY,
            memoryContext = AgentMemoryContext.DISABLED,
            rootAvailable = true,
            visibleToolNames = setOf("read_file"),
        ).joinToString("\n") { it.content }
        assertFalse(disabled.contains("<app_inspect>"))
    }

    @Test
    fun traceFormatterOnlyExposesActionsCountsAndErrorCodes() {
        val formatter = AgentTraceFormatter()
        val call = AgentModelClient.ToolCall(
            id = "call-1",
            name = "app_inspect",
            argumentsJson = """{"action":"view_tree","package_name":"com.example.app","query":"secret"}""",
        )
        val argSummary = formatter.summarizeArguments(call)
        assertFalse(argSummary.contains("com.example.app"))
        assertFalse(argSummary.contains("secret"))
        assertTrue(argSummary.contains("page") || argSummary.contains("页面"))

        val success = formatter.summarizeResult(
            call,
            AgentModelClient.ToolResult(
                """{"ok":true,"action":"view_tree","node_count":3,"nodes":[{"text":"PRIVATE_TEXT"}]}""",
            ),
        )
        assertTrue(success.contains("3"))
        assertFalse(success.contains("PRIVATE_TEXT"))

        val listResult = formatter.summarizeResult(
            call,
            AgentModelClient.ToolResult(
                """{"ok":true,"action":"extract_list","returned_count":2,"items":[{"title":"PRIVATE_TEXT"}]}""",
            ),
        )
        assertTrue(listResult.contains("2"))
        assertFalse(listResult.contains("PRIVATE_TEXT"))

        val failure = formatter.summarizeResult(
            call,
            AgentModelClient.ToolResult(
                """{"ok":false,"code":"PACKAGE_NOT_IN_ALLOWLIST","message":"com.example.secret page text"}""",
            ),
        )
        assertTrue(failure.contains("PACKAGE_NOT_IN_ALLOWLIST"))
        assertFalse(failure.contains("com.example.secret"))
        assertFalse(failure.contains("page text"))
    }

    @Test
    fun toolCatalogUiOverlayRouteAndLocalGateExposeAppInspect() {
        val state = buildToolsState(context)
        val item = state.groups.flatMap { it.tools }.single { it.id == "app_inspect" }
        assertTrue(item.title.isNotBlank())
        assertTrue(item.summary.isNotBlank())
        assertEquals(R.string.tool_app_inspect, toolDisplayNameResource("app_inspect"))
        assertEquals(RootRequirement.REQUIRED, io.github.qilaiwing.eta.agent.tool.AgentToolRequirements.rootRequirement("app_inspect"))

        assertTrue(AppRoute.AppInspectSettings.isSettingsDetailRoute())
        assertTrue(AppRoute.AppInspectSettings.matchesSettingsEntry(AppRoute.AppInspectSettings))

        AppInspectPreferences.preferences(context).edit().clear().commit()
        val closedGate = AgentLocalTools(
            context = context,
            logger = io.github.qilaiwing.eta.core.AndroidAgentLogger,
            rootAvailable = { true },
            appInspectToolsEnabled = { false },
            isToolEnabled = { true },
        )
        try {
            val result = JSONObject(
                closedGate.execute(
                    AgentModelClient.ToolCall(
                        id = "call",
                        name = "app_inspect",
                        argumentsJson = """{"action":"view_tree","package_name":"com.example.app"}""",
                    ),
                ).content,
            )
            assertFalse(result.getBoolean("ok"))
            assertEquals("APP_INSPECT_DISABLED", result.getString("code"))
        } finally {
            closedGate.close()
        }

        // 即使上层门控误放行，executor 仍按持久配置的 enabled=false 兜底拒绝。
        val enabledGateButConfigOff = AgentLocalTools(
            context = context,
            logger = io.github.qilaiwing.eta.core.AndroidAgentLogger,
            rootAvailable = { true },
            appInspectToolsEnabled = { true },
            isToolEnabled = { true },
        )
        try {
            val result = JSONObject(
                enabledGateButConfigOff.execute(
                    AgentModelClient.ToolCall(
                        id = "call",
                        name = "app_inspect",
                        argumentsJson = """{"action":"view_tree","package_name":"com.example.app"}""",
                    ),
                ).content,
            )
            assertFalse(result.getBoolean("ok"))
            assertEquals("APP_INSPECT_DISABLED", result.getString("code"))
        } finally {
            enabledGateButConfigOff.close()
        }
    }

    private fun baseConfig() = AgentModelClient.ModelConfig(
        baseUrl = "https://example.invalid/v1",
        apiKey = "k",
        model = "test-model",
        systemPrompt = "",
        reasoningEffort = ReasoningEffort.OFF,
    )
}
