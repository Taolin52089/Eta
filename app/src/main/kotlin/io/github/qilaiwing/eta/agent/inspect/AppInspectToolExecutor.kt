/*
 * Ported from eta-flat (GPL-3.0), source:
 *   app/src/main/kotlin/io/github/mangi/eta/agent/inspect/AppInspectToolExecutor.kt
 * Modified for Eta:
 * - package renamed; independent AppInspectPreferences config source
 * - Android 13 branch removed (Eta minSdk 34); dumpsys fallback retained for 32-bit /
 *   calibration / binary missing / truncated-output parse failure
 * - full standard + advanced mode restored; allow_secure / redact_sensitive follow the
 *   effective user configuration (standard mode still forces false / true)
 * - Kotlin-side FLAG_SECURE precheck added for advanced actions and dumpsys fallback;
 *   the native engine performs the authoritative process-level fail-closed check
 * - large native output parse failure falls back to dumpsys for view_tree and returns
 *   a clear INSPECT_PARSE_ERROR for other actions
 */
package io.github.qilaiwing.eta.agent.inspect

import android.content.Context
import io.github.qilaiwing.eta.agent.device.BoundedRootCommandExecutor
import io.github.qilaiwing.eta.agent.device.RootAccess
import java.io.File
import java.nio.charset.StandardCharsets
import org.json.JSONObject

internal class AppInspectToolExecutor(
    private val context: Context,
    private val runRootCommand: (String, Long, Int, ByteArray?) -> BoundedRootCommandExecutor.Result,
    private val configProvider: () -> AppInspectConfig = {
        AppInspectPreferences.config(context)
    },
    private val rootAvailable: () -> Boolean = { RootAccess.isGranted },
    private val activeDisplayId: () -> Int = { 0 },
    private val binaryFileProvider: () -> File? = {
        File(context.applicationInfo.nativeLibraryDir, BINARY_NAME)
    },
    private val profileEnsurer: (File) -> AppInspectCalibrationProbe.Companion.CalibrationOutcome = { binary ->
        AppInspectCalibrationProbe.ensureProfile(context, binary, runRootCommand)
    },
) {
    fun execute(args: JSONObject): String {
        val action = args.optString("action").trim()
        if (action !in AppInspectPolicy.ALL_ACTIONS) {
            return errorJson("INVALID_ARGUMENT", "不支持的应用透视动作：${action.ifEmpty { "<empty>" }}")
        }
        val config = configProvider()
        val explicitPkg = args.optString("package_name").trim()
        val displayId = when {
            args.has("display_id") -> args.optInt("display_id", -1)
            explicitPkg.isNotEmpty() -> -1
            else -> activeDisplayId()
        }
        if (explicitPkg.isNotEmpty() && !AppInspectDumpsysFallback.isValidPackageName(explicitPkg)) {
            return errorJson("INVALID_ARGUMENT", "package_name 格式无效：$explicitPkg")
        }

        // 先按非包名维度做基础开关/Root/模式拦截，避免未开启或无 Root 时触发任何命令。
        when (val preDecision = AppInspectPolicy.evaluateAction(config, rootAvailable(), action, explicitPkg.ifEmpty { null })) {
            is AppInspectPolicy.Decision.Reject -> return errorJson(preDecision.code, preDecision.message)
            AppInspectPolicy.Decision.Allow -> Unit
        }

        val targetPackage = explicitPkg.ifEmpty {
            detectForegroundPackage(displayId)
                ?: return errorJson("FOREGROUND_APP_UNKNOWN", "未能识别显示屏 #$displayId 的前台应用包名，请显式传 package_name")
        }

        when (val pkgDecision = AppInspectPolicy.evaluateAction(config, rootAvailable(), action, targetPackage)) {
            is AppInspectPolicy.Decision.Reject -> return errorJson(pkgDecision.code, pkgDecision.message)
            AppInspectPolicy.Decision.Allow -> Unit
        }

        // Kotlin 侧高级动作 FLAG_SECURE 预检（纵深防御）：发现安全窗口即提前拒绝，
        // 无法判定时继续交给原生引擎做 fail-closed 判定。
        if (action in AppInspectPolicy.ADVANCED_ACTIONS && !config.effectiveAllowSecureWindow) {
            when (scanSecureWindow(targetPackage)) {
                AppInspectDumpsysFallback.SecureWindowScan.SECURE -> return errorJson(
                    "FLAG_SECURE_BLOCKED",
                    "目标应用 $targetPackage 存在安全窗口（FLAG_SECURE），高级模式已拒绝读取；如确需读取请在设置页高级模式开启“允许安全窗口”",
                )
                AppInspectDumpsysFallback.SecureWindowScan.NONE,
                AppInspectDumpsysFallback.SecureWindowScan.UNKNOWN,
                -> Unit
            }
        }

        val binary = binaryFileProvider()?.takeIf { it.isFile }
            ?: return if (action == "view_tree") {
                runDumpsysViewTreeFallback(
                    targetPackage,
                    args,
                    "应用透视引擎不可用，已改用备用方式读取页面",
                    config,
                )
            } else {
                errorJson("BINARY_MISSING", "未找到应用透视引擎 $BINARY_NAME")
            }

        val pid = resolvePid(targetPackage)
            ?: return errorJson("PROCESS_NOT_RUNNING", "目标应用 $targetPackage 当前未运行或未取得 PID")

        val calibration = profileEnsurer(binary)
        if (!calibration.ok || (calibration.profileFile == null && calibration.profile == null)) {
            return if (action == "view_tree") {
                runDumpsysViewTreeFallback(
                    targetPackage,
                    args,
                    "兼容性检查未就绪（${calibration.errorCode}），已改用备用方式读取页面",
                    config,
                )
            } else {
                errorJson(
                    calibration.errorCode.ifBlank { "CALIBRATION_FAILED" },
                    calibration.message.ifBlank { "兼容性检查失败" },
                )
            }
        }

        val request = buildNativeRequest(action, pid, displayId, args, config, calibration)
        val cmd = AppInspectCalibrationProbe.shellSingleQuote(binary.absolutePath)
        val result = runRootCommand(
            cmd,
            NATIVE_TIMEOUT_MS,
            MAX_OUTPUT_BYTES,
            request.toString().toByteArray(StandardCharsets.UTF_8),
        )
        val parsed = runCatching { JSONObject(result.stdout.trim()) }.getOrNull()
        if (parsed != null && !parsed.optBoolean("ok", false)) {
            val code = parsed.optString("code", "INSPECT_FAILED")
            if (action == "view_tree" && code in FALLBACK_ERROR_CODES) {
                return runDumpsysViewTreeFallback(
                    targetPackage,
                    args,
                    "目标应用 $targetPackage 当前无法直接读取（$code），已改用备用方式读取页面",
                    config,
                )
            }
            return AppInspectPolicy.redactJson(parsed, config.effectiveRedactSensitiveFields).toString()
        }
        if (!result.ok) {
            return if (action == "view_tree") {
                runDumpsysViewTreeFallback(
                    targetPackage,
                    args,
                    "应用透视读取失败（${result.errorCode.ifBlank { "exit=${result.exitCode}" }}），已改用备用方式读取页面",
                    config,
                )
            } else {
                errorJson(
                    result.errorCode.ifBlank { "INSPECT_EXEC_FAILED" },
                    result.stderr.ifBlank { "应用透视执行失败（exit=${result.exitCode}）" },
                )
            }
        }

        if (parsed == null) {
            return if (action == "view_tree") {
                runDumpsysViewTreeFallback(
                    targetPackage,
                    args,
                    "应用透视引擎输出无法解析（可能内容过多被截断），已改用备用方式读取页面",
                    config,
                )
            } else {
                errorJson(
                    "INSPECT_PARSE_ERROR",
                    "应用透视引擎返回了无法解析的结果（可能内容过多被截断，请降低 limit/max_depth 或 max_nodes 后重试）",
                )
            }
        }

        parsed.put("package_name", targetPackage)
        parsed.put("action", action)
        parsed.put("tier", config.effectiveTier.wireValue)
        if (result.truncated || parsed.optBoolean("output_truncated", false)) {
            parsed.put("output_truncated", true)
        }
        return AppInspectPolicy.redactJson(parsed, config.effectiveRedactSensitiveFields).toString()
    }

    private fun buildNativeRequest(
        action: String,
        pid: Int,
        displayId: Int,
        args: JSONObject,
        config: AppInspectConfig,
        calibration: AppInspectCalibrationProbe.Companion.CalibrationOutcome,
    ): JSONObject {
        val req = JSONObject()
            .put("mode", action)
            .put("pid", pid)
            .put("display_id", displayId)
            // 标准模式 effective* 保证 false/true；高级模式遵循用户确认后的隐私配置。
            .put("allow_secure", config.effectiveAllowSecureWindow)
            .put("redact_sensitive", config.effectiveRedactSensitiveFields)

        if (calibration.profile != null) {
            req.put("profile", calibration.profile)
        } else if (calibration.profileFile != null) {
            req.put("profile_path", calibration.profileFile.absolutePath)
        }

        args.optString("target_ref").trim().takeIf { it.isNotEmpty() }?.let { req.put("target_ref", it) }
        args.optString("class_query").trim().takeIf { it.isNotEmpty() }?.let { req.put("class_query", it) }
        args.optString("query").trim().takeIf { it.isNotEmpty() }?.let { req.put("query", it) }
        if (args.has("include_gone")) req.put("include_gone", args.optBoolean("include_gone", false))
        if (args.has("offset")) req.put("offset", args.optInt("offset", 0))
        if (args.has("limit")) req.put("limit", args.optInt("limit", 20))
        if (args.has("max_depth")) req.put("max_depth", args.optInt("max_depth", 2))
        if (args.has("max_nodes")) req.put("max_nodes", args.optInt("max_nodes", 120))
        return req
    }

    private fun detectForegroundPackage(displayId: Int): String? {
        val windowRes = runRootCommand("dumpsys window displays", 3_000L, 128 * 1024, null)
        if (windowRes.ok) {
            AppInspectDumpsysFallback.parseForegroundPackage(windowRes.stdout, displayId)?.let { return it }
        }
        val actRes = runRootCommand("dumpsys activity activities", 3_000L, 128 * 1024, null)
        if (actRes.ok) {
            AppInspectDumpsysFallback.parseForegroundPackage(actRes.stdout, displayId)?.let { return it }
        }
        return null
    }

    private fun scanSecureWindow(packageName: String): AppInspectDumpsysFallback.SecureWindowScan {
        val commands = listOf("dumpsys window windows", "dumpsys window displays")
        for (command in commands) {
            val res = runRootCommand(command, 3_000L, 256 * 1024, null)
            if (!res.ok) continue
            val scan = AppInspectDumpsysFallback.detectSecureWindow(res.stdout, packageName)
            if (scan != AppInspectDumpsysFallback.SecureWindowScan.UNKNOWN) return scan
        }
        return AppInspectDumpsysFallback.SecureWindowScan.UNKNOWN
    }

    private fun resolvePid(packageName: String): Int? {
        val quoted = AppInspectCalibrationProbe.shellSingleQuote(packageName)
        val res = runRootCommand("pidof -s $quoted", 2_000L, 4 * 1024, null)
        if (!res.ok) return null
        return res.stdout.trim().split(Regex("\\s+")).firstNotNullOfOrNull { it.toIntOrNull() }
            ?.takeIf { it > 0 }
    }

    private fun runDumpsysViewTreeFallback(
        packageName: String,
        args: JSONObject,
        reason: String,
        config: AppInspectConfig,
    ): String {
        if (!config.effectiveAllowSecureWindow) {
            when (scanSecureWindow(packageName)) {
                AppInspectDumpsysFallback.SecureWindowScan.SECURE -> return errorJson(
                    "FLAG_SECURE_BLOCKED",
                    "目标应用 $packageName 存在安全窗口（FLAG_SECURE），已拒绝回落读取页面内容",
                )
                AppInspectDumpsysFallback.SecureWindowScan.UNKNOWN -> return errorJson(
                    "FLAG_SECURE_UNVERIFIED",
                    "无法确认目标应用 $packageName 的安全窗口状态，已按保护策略拒绝回落读取页面内容",
                )
                AppInspectDumpsysFallback.SecureWindowScan.NONE -> Unit
            }
        }
        val res = runRootCommand("dumpsys activity top", 4_000L, 256 * 1024, null)
        if (!res.ok) {
            return errorJson(
                res.errorCode.ifBlank { "DUMPSYS_FAILED" },
                res.stderr.ifBlank { "dumpsys activity top 执行失败" },
            )
        }
        val maxNodes = args.optInt("max_nodes", 120)
        val query = args.optString("query", "")
        val parsed = AppInspectDumpsysFallback.parseTopViewHierarchy(res.stdout, maxNodes, query)
        if (parsed.optString("package_name").isBlank()) {
            parsed.put("package_name", packageName)
        }
        parsed.put("action", "view_tree")
        parsed.put("tier", config.effectiveTier.wireValue)
        parsed.put("fallback_reason", reason)
        return AppInspectPolicy.redactJson(parsed, config.effectiveRedactSensitiveFields).toString()
    }

    private fun errorJson(code: String, message: String): String =
        JSONObject()
            .put("ok", false)
            .put("code", code)
            .put("message", message)
            .toString()

    companion object {
        const val BINARY_NAME = "libeta_inspect.so"
        private const val NATIVE_TIMEOUT_MS = 6_500L
        private const val MAX_OUTPUT_BYTES = 1024 * 1024
        private val FALLBACK_ERROR_CODES = setOf("UNSUPPORTED_ARCH", "PROFILE_REQUIRED", "CALIBRATION_FAILED")
    }
}
