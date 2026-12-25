package io.github.qilaiwing.eta.agent.inspect

import io.github.qilaiwing.eta.agent.device.BoundedRootCommandExecutor
import java.io.File
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppInspectToolExecutorTest {
    private fun dumpsysFor(packageName: String = "com.coolapk.market") = """
        Window #0 Window{2f3a1b0 u0 $packageName/$packageName.MainActivity}:
          mDisplayId=0
          package=$packageName
          mAttrs=WM.LayoutParams{(0,0)(fillxfill) ty=BASE_APPLICATION wfl=#81810100 fl=#81810100 pfl=0x2000000}
    """.trimIndent()

    private val nonSecureDumpsys = dumpsysFor()

    private fun secureDumpsys(packageName: String = "com.coolapk.market") = """
        Window #0 Window{2f3a1b0 u0 $packageName/$packageName.MainActivity}:
          mDisplayId=0
          package=$packageName
          mAttrs=WM.LayoutParams{(0,0)(fillxfill) ty=BASE_APPLICATION wfl=#81810100 fl=#81812100 pfl=0x2000000}
    """.trimIndent()

    private val secureDumpsys = secureDumpsys()

    private val topHierarchy = """
        ACTIVITY com.legacy.app/.MainActivity 1122 pid=13579
          View Hierarchy:
            DecorView@1{abc V.E...... ........ 0,0-1080,2400}
              TextView@2{def V.ED..C.. ........ 10,20-100,80 app:id/hello}
    """.trimIndent()

    private fun fakeBinary(context: android.content.Context): File =
        File.createTempFile("libeta_inspect", ".so", context.cacheDir).apply { deleteOnExit() }

    private fun ok(stdout: String): BoundedRootCommandExecutor.Result =
        BoundedRootCommandExecutor.Result(0, stdout, "", false, false)

    private fun failed(stdout: String = "", code: String = "EXIT_1"): BoundedRootCommandExecutor.Result =
        BoundedRootCommandExecutor.Result(1, stdout, "", false, false, code)

    private fun calibrationOk(): AppInspectCalibrationProbe.Companion.CalibrationOutcome =
        AppInspectCalibrationProbe.Companion.CalibrationOutcome(
            ok = true,
            profile = JSONObject().put("wmg_class_addr", "0x70001000"),
        )

    private fun standardConfig() = AppInspectConfig(
        enabled = true,
        tier = AppInspectTier.STANDARD,
        advancedRiskAccepted = true,
        allowSecureWindow = true,
        redactSensitiveFields = false,
        allowedPackages = setOf("com.coolapk.market"),
    )

    private fun advancedConfig(
        allowSecure: Boolean = false,
        redactSensitive: Boolean = true,
    ) = AppInspectConfig(
        enabled = true,
        tier = AppInspectTier.ADVANCED,
        advancedRiskAccepted = true,
        allowSecureWindow = allowSecure,
        redactSensitiveFields = redactSensitive,
        allowedPackages = setOf("com.coolapk.market", "com.legacy.app"),
    )

    private fun configWithAllowed(vararg packages: String) = AppInspectConfig(
        enabled = true,
        allowedPackages = packages.toSet(),
    )

    @Test
    fun standardTierForcesSecureBlockingAndRedactionEvenWithStoredAdvancedFlags() {
        val context = RuntimeEnvironment.getApplication()
        val binary = fakeBinary(context)
        var capturedStdin = ""

        val executor = AppInspectToolExecutor(
            context = context,
            runRootCommand = { cmd, _, _, input ->
                when {
                    cmd.startsWith("pidof -s") -> ok("24680\n")
                    else -> {
                        capturedStdin = input?.toString(StandardCharsets.UTF_8).orEmpty()
                        ok(
                            JSONObject()
                                .put("ok", true)
                                .put("backend", "art_memory_read_only")
                                .put("returned_count", 1)
                                .put(
                                    "items",
                                    JSONArray().put(
                                        JSONObject()
                                            .put("title", "条目1")
                                            .put("cover", "https://image.coolapk.com/a.jpg")
                                            .put("token", "leak-me")
                                            .put("password", "123456"),
                                    ),
                                )
                                .toString(),
                        )
                    }
                }
            },
            configProvider = { standardConfig() },
            rootAvailable = { true },
            activeDisplayId = { 2 },
            binaryFileProvider = { binary },
            profileEnsurer = { calibrationOk() },
        )

        val result = JSONObject(
            executor.execute(
                JSONObject()
                    .put("action", "extract_list")
                    .put("package_name", "com.coolapk.market")
                    .put("limit", 15),
            ),
        )
        assertTrue(result.getBoolean("ok"))
        assertEquals("com.coolapk.market", result.getString("package_name"))
        assertEquals("extract_list", result.getString("action"))
        assertEquals("standard", result.getString("tier"))
        val item = result.getJSONArray("items").getJSONObject(0)
        assertEquals("https://image.coolapk.com/a.jpg", item.getString("cover"))
        assertEquals("[REDACTED]", item.getString("token"))
        assertEquals("[REDACTED_PASSWORD]", item.getString("password"))

        val request = JSONObject(capturedStdin)
        assertEquals("extract_list", request.getString("mode"))
        assertEquals(24680, request.getInt("pid"))
        assertEquals(-1, request.getInt("display_id"))
        assertEquals(15, request.getInt("limit"))
        assertFalse(request.getBoolean("allow_secure"))
        assertTrue(request.getBoolean("redact_sensitive"))
    }

    @Test
    fun advancedTierPassesEffectiveAllowSecureAndRedactSensitiveToNative() {
        val context = RuntimeEnvironment.getApplication()
        val binary = fakeBinary(context)
        var capturedStdin = ""

        val executor = AppInspectToolExecutor(
            context = context,
            runRootCommand = { cmd, _, _, input ->
                when {
                    cmd.startsWith("pidof -s") -> ok("24680\n")
                    else -> {
                        capturedStdin = input?.toString(StandardCharsets.UTF_8).orEmpty()
                        ok(
                            JSONObject()
                                .put("ok", true)
                                .put("kind", "object")
                                .put("value", JSONObject().put("token", "kept-token").put("password", "p@ss"))
                                .toString(),
                        )
                    }
                }
            },
            configProvider = { advancedConfig(allowSecure = true, redactSensitive = false) },
            rootAvailable = { true },
            binaryFileProvider = { binary },
            profileEnsurer = { calibrationOk() },
        )

        val result = JSONObject(
            executor.execute(
                JSONObject()
                    .put("action", "inspect_object")
                    .put("package_name", "com.coolapk.market")
                    .put("target_ref", "0x12345678")
                    .put("limit", 10),
            ),
        )
        assertTrue(result.getBoolean("ok"))
        assertEquals("advanced", result.getString("tier"))
        val value = result.getJSONObject("value")
        assertEquals("kept-token", value.getString("token"))
        assertEquals("[REDACTED_PASSWORD]", value.getString("password"))

        val request = JSONObject(capturedStdin)
        assertEquals("inspect_object", request.getString("mode"))
        assertTrue(request.getBoolean("allow_secure"))
        assertFalse(request.getBoolean("redact_sensitive"))
        assertEquals("0x12345678", request.getString("target_ref"))
        assertEquals(10, request.getInt("limit"))
    }

    @Test
    fun advancedTierDefaultsPassSecureBlockedAndRedactEnabled() {
        val context = RuntimeEnvironment.getApplication()
        val binary = fakeBinary(context)
        var capturedStdin = ""
        var secureScanned = false

        val executor = AppInspectToolExecutor(
            context = context,
            runRootCommand = { cmd, _, _, input ->
                when {
                    cmd == "dumpsys window windows" -> {
                        secureScanned = true
                        ok(nonSecureDumpsys)
                    }
                    cmd.startsWith("pidof -s") -> ok("24680\n")
                    else -> {
                        capturedStdin = input?.toString(StandardCharsets.UTF_8).orEmpty()
                        ok(
                            JSONObject()
                                .put("ok", true)
                                .put("matched_count", 1)
                                .put(
                                    "instances",
                                    JSONArray().put(JSONObject().put("token", "secret").put("password", "pw")),
                                )
                                .toString(),
                        )
                    }
                }
            },
            configProvider = { advancedConfig(allowSecure = false, redactSensitive = true) },
            rootAvailable = { true },
            binaryFileProvider = { binary },
            profileEnsurer = { calibrationOk() },
        )

        val result = JSONObject(
            executor.execute(
                JSONObject()
                    .put("action", "find_instances")
                    .put("package_name", "com.coolapk.market")
                    .put("class_query", "MainActivity"),
            ),
        )
        assertTrue(result.getBoolean("ok"))
        assertTrue(secureScanned)
        val instance = result.getJSONArray("instances").getJSONObject(0)
        assertEquals("[REDACTED]", instance.getString("token"))
        assertEquals("[REDACTED_PASSWORD]", instance.getString("password"))
        val request = JSONObject(capturedStdin)
        assertEquals("find_instances", request.getString("mode"))
        assertFalse(request.getBoolean("allow_secure"))
        assertTrue(request.getBoolean("redact_sensitive"))
        assertEquals("MainActivity", request.getString("class_query"))
    }

    @Test
    fun advancedActionBlockedByKotlinSecurePrecheckBeforeNative() {
        val context = RuntimeEnvironment.getApplication()
        var nativeCalls = 0
        val executor = AppInspectToolExecutor(
            context = context,
            runRootCommand = { cmd, _, _, _ ->
                when {
                    cmd.startsWith("dumpsys window") -> ok(secureDumpsys)
                    cmd.startsWith("pidof") -> ok("24680\n")
                    else -> {
                        nativeCalls += 1
                        ok("{}")
                    }
                }
            },
            configProvider = { advancedConfig(allowSecure = false) },
            rootAvailable = { true },
            binaryFileProvider = { fakeBinary(context) },
            profileEnsurer = { calibrationOk() },
        )
        val result = JSONObject(
            executor.execute(
                JSONObject()
                    .put("action", "inspect_object")
                    .put("package_name", "com.coolapk.market")
                    .put("target_ref", "0x12345678"),
            ),
        )
        assertFalse(result.getBoolean("ok"))
        assertEquals("FLAG_SECURE_BLOCKED", result.getString("code"))
        assertEquals(0, nativeCalls)
    }

    @Test
    fun advancedActionPropagatesNativeSecureGateFailure() {
        val context = RuntimeEnvironment.getApplication()
        val binary = fakeBinary(context)
        val executor = AppInspectToolExecutor(
            context = context,
            runRootCommand = { cmd, _, _, _ ->
                when {
                    cmd == "dumpsys window windows" -> ok(nonSecureDumpsys)
                    cmd.startsWith("pidof -s") -> ok("24680\n")
                    else -> failed(
                        JSONObject()
                            .put("ok", false)
                            .put("code", "FLAG_SECURE_UNVERIFIED")
                            .put("message", "Cannot verify target window FLAG_SECURE state; failing closed")
                            .toString(),
                        code = "",
                    )
                }
            },
            configProvider = { advancedConfig(allowSecure = false) },
            rootAvailable = { true },
            binaryFileProvider = { binary },
            profileEnsurer = { calibrationOk() },
        )
        val result = JSONObject(
            executor.execute(
                JSONObject()
                    .put("action", "find_instances")
                    .put("package_name", "com.coolapk.market")
                    .put("class_query", "View"),
            ),
        )
        assertFalse(result.getBoolean("ok"))
        assertEquals("FLAG_SECURE_UNVERIFIED", result.getString("code"))
    }

    @Test
    fun disabledRootlessUnlistedAndUnconfirmedAdvancedRejectedBeforeRootCommands() {
        val context = RuntimeEnvironment.getApplication()
        var commands = 0
        fun executor(config: AppInspectConfig, root: Boolean) = AppInspectToolExecutor(
            context = context,
            runRootCommand = { _, _, _, _ ->
                commands += 1
                ok("{}")
            },
            configProvider = { config },
            rootAvailable = { root },
            binaryFileProvider = { fakeBinary(context) },
        )
        val args = JSONObject().put("action", "view_tree").put("package_name", "com.coolapk.market")
        assertEquals(
            "APP_INSPECT_DISABLED",
            JSONObject(executor(AppInspectConfig(enabled = false), true).execute(args)).getString("code"),
        )
        assertEquals(
            "ROOT_REQUIRED",
            JSONObject(executor(AppInspectConfig(enabled = true), false).execute(args)).getString("code"),
        )
        // 仅放行名单：默认拒绝所有应用。
        val notAllowed = JSONObject(
            executor(AppInspectConfig(enabled = true), true).execute(args),
        )
        assertEquals("PACKAGE_NOT_IN_ALLOWLIST", notAllowed.getString("code"))
        assertTrue(notAllowed.getString("message").contains("放行名单"))
        // 标准模式下放行名单直接生效，但高级动作仍需确认高级模式。
        val unconfirmed = AppInspectConfig(
            enabled = true,
            tier = AppInspectTier.ADVANCED,
            advancedRiskAccepted = false,
            allowedPackages = setOf("com.coolapk.market"),
        )
        for (action in AppInspectPolicy.ADVANCED_ACTIONS) {
            val result = JSONObject(
                executor(unconfirmed, true).execute(
                    JSONObject()
                        .put("action", action)
                        .put("package_name", "com.coolapk.market")
                        .put("class_query", "View"),
                ),
            )
            assertEquals("ADVANCED_TIER_REQUIRED", result.getString("code"))
        }
        // 已确认高级模式但目标不在放行名单，同样拒绝且不执行任何 Root 命令。
        val advancedWithoutAllowlist = advancedConfig(allowSecure = true).copy(allowedPackages = emptySet())
        assertEquals(
            "PACKAGE_NOT_IN_ALLOWLIST",
            JSONObject(
                executor(advancedWithoutAllowlist, true).execute(
                    JSONObject().put("action", "inspect_object").put("package_name", "com.coolapk.market"),
                ),
            ).getString("code"),
        )
        assertEquals(0, commands)
    }

    @Test
    fun foregroundPackageMustAlsoBeInAllowlist() {
        val context = RuntimeEnvironment.getApplication()
        var nativeCalls = 0
        fun executor(config: AppInspectConfig) = AppInspectToolExecutor(
            context = context,
            runRootCommand = { cmd, _, _, input ->
                when {
                    cmd.startsWith("dumpsys window displays") -> ok(
                        "Display #0 (init=1080x2400):\n  mCurrentFocus=Window{abc u0 com.coolapk.market/com.coolapk.market.MainActivity}\n",
                    )
                    cmd.startsWith("dumpsys activity activities") -> ok(
                        "mResumedActivity: ActivityRecord{abc u0 com.coolapk.market/.MainActivity t1}\n",
                    )
                    cmd.startsWith("dumpsys window") -> ok(nonSecureDumpsys)
                    cmd.startsWith("pidof -s") -> ok("24680\n")
                    else -> {
                        nativeCalls += 1
                        ok(JSONObject().put("ok", true).put("items", JSONArray()).toString())
                    }
                }
            },
            configProvider = { config },
            rootAvailable = { true },
            binaryFileProvider = { fakeBinary(context) },
            profileEnsurer = { calibrationOk() },
        )
        // 显式未传 package_name：前台应用不在放行名单同样拒绝，不回退其它应用。
        val foregroundNotAllowed = JSONObject(
            executor(configWithAllowed("com.example.other")).execute(JSONObject().put("action", "extract_list")),
        )
        assertEquals("PACKAGE_NOT_IN_ALLOWLIST", foregroundNotAllowed.getString("code"))
        assertTrue(foregroundNotAllowed.getString("message").contains("com.coolapk.market"))
        assertEquals(0, nativeCalls)

        // 放行名单内：标准模式允许执行。
        val allowed = JSONObject(
            executor(configWithAllowed("com.coolapk.market")).execute(JSONObject().put("action", "extract_list")),
        )
        assertTrue(allowed.getBoolean("ok"))
        assertEquals("standard", allowed.getString("tier"))
        assertEquals(1, nativeCalls)
    }

    @Test
    fun fallsBackToDumpsysWhenTargetProcessIs32BitOnViewTree() {
        val context = RuntimeEnvironment.getApplication()
        val executor = AppInspectToolExecutor(
            context = context,
            runRootCommand = { cmd, _, _, _ ->
                when {
                    cmd == "dumpsys window windows" -> ok(dumpsysFor("com.legacy.app"))
                    cmd.startsWith("pidof -s") -> ok("13579\n")
                    cmd == "dumpsys activity top" -> ok(topHierarchy)
                    else -> ok(JSONObject().put("ok", false).put("code", "UNSUPPORTED_ARCH").toString())
                }
            },
            configProvider = { configWithAllowed("com.legacy.app") },
            rootAvailable = { true },
            binaryFileProvider = { fakeBinary(context) },
            profileEnsurer = { calibrationOk() },
        )
        val result = JSONObject(
            executor.execute(
                JSONObject()
                    .put("action", "view_tree")
                    .put("package_name", "com.legacy.app"),
            ),
        )
        assertTrue(result.getBoolean("ok"))
        assertEquals("dumpsys_fallback", result.getString("backend"))
        assertEquals(2, result.getInt("node_count"))
        assertEquals("standard", result.getString("tier"))
        assertFalse(result.getString("package_name").isBlank())
    }

    @Test
    fun dumpsysFallbackFailsClosedOnSecureOrUnknownWindowState() {
        val context = RuntimeEnvironment.getApplication()
        fun fallbackExecutor(windowOutput: String) = AppInspectToolExecutor(
            context = context,
            runRootCommand = { cmd, _, _, _ ->
                when {
                    cmd.startsWith("dumpsys window") -> ok(windowOutput)
                    cmd == "dumpsys activity top" -> ok(topHierarchy)
                    else -> ok("{}")
                }
            },
            configProvider = { configWithAllowed("com.coolapk.market") },
            rootAvailable = { true },
            binaryFileProvider = { null },
        )
        val secure = JSONObject(
            fallbackExecutor(secureDumpsys).execute(
                JSONObject().put("action", "view_tree").put("package_name", "com.coolapk.market"),
            ),
        )
        assertFalse(secure.getBoolean("ok"))
        assertEquals("FLAG_SECURE_BLOCKED", secure.getString("code"))

        val unknown = JSONObject(
            fallbackExecutor("").execute(
                JSONObject().put("action", "view_tree").put("package_name", "com.coolapk.market"),
            ),
        )
        assertFalse(unknown.getBoolean("ok"))
        assertEquals("FLAG_SECURE_UNVERIFIED", unknown.getString("code"))
    }

    @Test
    fun handlesMissingBinaryAndTruncatedOrUnparseableNativeOutput() {
        val context = RuntimeEnvironment.getApplication()
        val binary = fakeBinary(context)

        val missingBinary = AppInspectToolExecutor(
            context = context,
            runRootCommand = { cmd, _, _, _ ->
                when {
                    cmd == "dumpsys window windows" -> ok(dumpsysFor("com.legacy.app"))
                    cmd == "dumpsys activity top" -> ok(topHierarchy)
                    else -> ok("{}")
                }
            },
            configProvider = { configWithAllowed("com.legacy.app", "com.coolapk.market") },
            rootAvailable = { true },
            binaryFileProvider = { null },
        )
        val viewFallback = JSONObject(
            missingBinary.execute(
                JSONObject().put("action", "view_tree").put("package_name", "com.legacy.app"),
            ),
        )
        assertTrue(viewFallback.getBoolean("ok"))
        assertEquals("dumpsys_fallback", viewFallback.getString("backend"))
        val extractMissing = JSONObject(
            missingBinary.execute(
                JSONObject().put("action", "extract_list").put("package_name", "com.legacy.app"),
            ),
        )
        assertEquals("BINARY_MISSING", extractMissing.getString("code"))

        val brokenNative = AppInspectToolExecutor(
            context = context,
            runRootCommand = { cmd, _, _, _ ->
                when {
                    cmd == "dumpsys window windows" -> ok(dumpsysFor("com.legacy.app"))
                    cmd == "dumpsys activity top" -> ok(topHierarchy)
                    cmd.startsWith("pidof -s") -> ok("24680\n")
                    else -> ok("""{"ok":true,"items":[{"text":"truncated""")
                }
            },
            configProvider = { configWithAllowed("com.legacy.app", "com.coolapk.market") },
            rootAvailable = { true },
            binaryFileProvider = { binary },
            profileEnsurer = { calibrationOk() },
        )
        val extractParse = JSONObject(
            brokenNative.execute(
                JSONObject().put("action", "extract_list").put("package_name", "com.coolapk.market"),
            ),
        )
        assertFalse(extractParse.getBoolean("ok"))
        assertEquals("INSPECT_PARSE_ERROR", extractParse.getString("code"))
        val treeFallback = JSONObject(
            brokenNative.execute(
                JSONObject().put("action", "view_tree").put("package_name", "com.legacy.app"),
            ),
        )
        assertTrue(treeFallback.getBoolean("ok"))
        assertEquals("dumpsys_fallback", treeFallback.getString("backend"))
    }

    @Test
    fun surfacesNativeErrorCodeAndMarksOutputTruncated() {
        val context = RuntimeEnvironment.getApplication()
        val binary = fakeBinary(context)
        val errorExecutor = AppInspectToolExecutor(
            context = context,
            runRootCommand = { cmd, _, _, _ ->
                when {
                    cmd.startsWith("pidof -s") -> ok("24680\n")
                    else -> failed(
                        JSONObject()
                            .put("ok", false)
                            .put("code", "CALIBRATION_PROBE_NOT_FOUND")
                            .put("message", "Probe calibration failed")
                            .toString(),
                        code = "",
                    )
                }
            },
            configProvider = { configWithAllowed("com.coolapk.market") },
            rootAvailable = { true },
            binaryFileProvider = { binary },
            profileEnsurer = { calibrationOk() },
        )
        val failedResult = JSONObject(
            errorExecutor.execute(
                JSONObject().put("action", "extract_list").put("package_name", "com.coolapk.market"),
            ),
        )
        assertFalse(failedResult.getBoolean("ok"))
        assertEquals("CALIBRATION_PROBE_NOT_FOUND", failedResult.getString("code"))

        val truncatedExecutor = AppInspectToolExecutor(
            context = context,
            runRootCommand = { cmd, _, _, _ ->
                when {
                    cmd.startsWith("pidof -s") -> ok("24680\n")
                    else -> ok(
                        JSONObject()
                            .put("ok", true)
                            .put("items", JSONArray())
                            .put("output_truncated", true)
                            .toString(),
                    )
                }
            },
            configProvider = { configWithAllowed("com.coolapk.market") },
            rootAvailable = { true },
            binaryFileProvider = { binary },
            profileEnsurer = { calibrationOk() },
        )
        val truncated = JSONObject(
            truncatedExecutor.execute(
                JSONObject().put("action", "extract_list").put("package_name", "com.coolapk.market"),
            ),
        )
        assertTrue(truncated.getBoolean("ok"))
        assertTrue(truncated.getBoolean("output_truncated"))
    }

    @Test
    fun usesActiveDisplayIdWhenPackageNameOmitted() {
        val context = RuntimeEnvironment.getApplication()
        var capturedStdin = ""
        val executor = AppInspectToolExecutor(
            context = context,
            runRootCommand = { cmd, _, _, input ->
                when {
                    cmd == "dumpsys window displays" -> ok(
                        "Display #2 (init=1080x2400):\n  mCurrentFocus=Window{abc u0 com.coolapk.market/com.coolapk.market.view.main.MainActivity}\n",
                    )
                    cmd.startsWith("pidof -s") -> ok("24680\n")
                    else -> {
                        capturedStdin = input?.toString(StandardCharsets.UTF_8).orEmpty()
                        ok(JSONObject().put("ok", true).put("items", JSONArray()).toString())
                    }
                }
            },
            configProvider = { configWithAllowed("com.coolapk.market") },
            rootAvailable = { true },
            activeDisplayId = { 2 },
            binaryFileProvider = { fakeBinary(context) },
            profileEnsurer = { calibrationOk() },
        )
        val result = JSONObject(executor.execute(JSONObject().put("action", "extract_list")))
        assertTrue(result.getBoolean("ok"))
        assertEquals("com.coolapk.market", result.getString("package_name"))
        assertEquals(2, JSONObject(capturedStdin).getInt("display_id"))
    }
}

