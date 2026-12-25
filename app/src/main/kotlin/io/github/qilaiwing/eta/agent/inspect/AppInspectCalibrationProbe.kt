/*
 * Ported from eta-flat (GPL-3.0), source:
 *   app/src/main/kotlin/io/github/mangi/eta/agent/inspect/AppInspectCalibrationProbe.kt
 * Modified for Eta: package/import renamed; keeps probe class name, field names, sentinels and
 * PROFILE_VERSION=2 aligned with scripts/native/inspect/eta_inspect.c.
 */
package io.github.qilaiwing.eta.agent.inspect

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Process
import androidx.annotation.Keep
import io.github.qilaiwing.eta.agent.device.BoundedRootCommandExecutor
import java.io.File
import java.lang.ref.Reference
import java.nio.charset.StandardCharsets
import org.json.JSONObject
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * 供 libeta_inspect.so 在本机运行时自校准的只读探针对象。
 * 字段名与常量与 scripts/native/inspect/eta_inspect.c 严格对齐，受 ProGuard -keep 保护。
 */
@Keep
internal class AppInspectCalibrationProbe(context: Context) {
    @JvmField
    val magicA: Long = 0x4554415F494E5350L

    @JvmField
    val magicB: Long = 0x3134313531363137L

    @JvmField
    val sentinelInt: Int = 0x13572468

    @JvmField
    val sentinelStr: String = "ETA_INSPECT_CALIB_ASCII_OK"

    @JvmField
    val sentinelUtf16: String = "透视校准中文OK"

    @JvmField
    val sentinelArr: Array<String> = arrayOf("ETA_ARR_0", "ETA_ARR_1")

    @JvmField
    val probeClassName: String = AppInspectCalibrationProbe::class.java.name

    @JvmField
    val windowManager: Any? = context.getSystemService(Context.WINDOW_SERVICE)

    @JvmField
    val windowManagerGlobal: Any? = resolveWindowManagerGlobal(context)

    companion object {
        @JvmField
        val STATIC_MAGIC: Long = 0x5354415449433031L

        private const val PROFILE_FILE_NAME = "app_inspect_profile.json"
        private const val PROFILE_VERSION = 2
        private const val BOOT_ID_PATH = "/proc/sys/kernel/random/boot_id"

        data class CalibrationOutcome(
            val ok: Boolean,
            val profileFile: File? = null,
            val profile: JSONObject? = null,
            val errorCode: String = "",
            val message: String = "",
        )

        private fun profileFile(context: Context): File = File(context.cacheDir, PROFILE_FILE_NAME)

        fun hasCachedProfile(context: Context): Boolean = loadCachedProfile(context) != null

        private fun clearCachedProfile(context: Context) {
            val file = profileFile(context)
            if (file.exists()) file.delete()
        }

        fun ensureProfile(
            context: Context,
            binaryFile: File,
            runCommand: (String, Long, Int, ByteArray?) -> BoundedRootCommandExecutor.Result,
        ): CalibrationOutcome {
            val file = profileFile(context)
            loadCachedProfile(context)?.let { cached ->
                return CalibrationOutcome(
                    ok = true,
                    profileFile = file,
                    profile = cached,
                )
            }
            return calibrateInternal(context, binaryFile, runCommand)
        }

        fun recalibrateNow(
            context: Context,
            binaryFile: File,
            runCommand: (String, Long, Int, ByteArray?) -> BoundedRootCommandExecutor.Result,
        ): CalibrationOutcome {
            clearCachedProfile(context)
            return calibrateInternal(context, binaryFile, runCommand)
        }

        private fun calibrateInternal(
            context: Context,
            binaryFile: File,
            runCommand: (String, Long, Int, ByteArray?) -> BoundedRootCommandExecutor.Result,
        ): CalibrationOutcome {
            if (!binaryFile.isFile) {
                return CalibrationOutcome(
                    ok = false,
                    errorCode = "BINARY_MISSING",
                    message = "未找到应用透视引擎文件：${binaryFile.absolutePath}",
                )
            }
            val probe = AppInspectCalibrationProbe(context.applicationContext)
            return try {
                val request = JSONObject()
                    .put("mode", "calibrate")
                    .put("pid", Process.myPid())
                    .toString()
                    .toByteArray(StandardCharsets.UTF_8)
                val cmd = shellSingleQuote(binaryFile.absolutePath)
                val res = runCommand(cmd, 8_000L, 64 * 1024, request)
                val parsed = runCatching { JSONObject(res.stdout.trim()) }.getOrNull()
                if (parsed != null && !parsed.optBoolean("ok", false)) {
                    return CalibrationOutcome(
                        ok = false,
                        errorCode = parsed.optString("code", "CALIBRATION_FAILED"),
                        message = parsed.optString("message", "兼容性检查失败"),
                    )
                }
                if (!res.ok) {
                    return CalibrationOutcome(
                        ok = false,
                        errorCode = res.errorCode.ifBlank { "CALIBRATION_FAILED" },
                        message = res.stderr.ifBlank { "兼容性检查命令执行失败（exit=${res.exitCode}）" },
                    )
                }
                if (parsed == null) {
                    return CalibrationOutcome(
                        ok = false,
                        errorCode = "CALIBRATION_PARSE_ERROR",
                        message = "兼容性检查返回格式无效",
                    )
                }
                val profile = parsed.optJSONObject("profile")
                    ?: return CalibrationOutcome(
                        ok = false,
                        errorCode = "CALIBRATION_EMPTY",
                        message = "兼容性检查结果缺少必要信息",
                    )
                val envelope = JSONObject()
                    .put("profile_version", PROFILE_VERSION)
                    .put("fingerprint", Build.FINGERPRINT)
                    .put("boot_id", readBootId())
                    .put("profile", profile)
                val targetFile = profileFile(context)
                targetFile.writeText(envelope.toString(), StandardCharsets.UTF_8)
                CalibrationOutcome(
                    ok = true,
                    profileFile = targetFile,
                    profile = profile,
                )
            } finally {
                Reference.reachabilityFence(probe)
            }
        }

        private fun loadCachedProfile(context: Context): JSONObject? {
            val file = profileFile(context)
            if (!file.isFile) return null
            return runCatching {
                val root = JSONObject(file.readText(StandardCharsets.UTF_8))
                if (root.optInt("profile_version", 1) != PROFILE_VERSION) return null
                if (root.optString("fingerprint") != Build.FINGERPRINT) return null
                val bootId = readBootId()
                if (bootId.isNotEmpty() && root.optString("boot_id") != bootId) return null
                val profile = root.optJSONObject("profile") ?: return null
                if (profile.optString("wmg_class_addr").isBlank()) return null
                profile
            }.getOrNull()
        }

        private fun readBootId(): String =
            runCatching { File(BOOT_ID_PATH).readText(StandardCharsets.UTF_8).trim() }.getOrDefault("")

        @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
        private fun resolveWindowManagerGlobal(context: Context): Any? {
            try {
                HiddenApiBypass.addHiddenApiExemptions("Landroid/view/")
            } catch (_: Throwable) {
            }
            try {
                val cls = Class.forName("android.view.WindowManagerGlobal")
                val method = cls.getDeclaredMethod("getInstance")
                method.isAccessible = true
                method.invoke(null)?.let { return it }
            } catch (_: Throwable) {
            }
            return runCatching {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) ?: return null
                val field = wm.javaClass.getDeclaredField("mGlobal")
                field.isAccessible = true
                field.get(wm)
            }.getOrNull()
        }

        internal fun shellSingleQuote(value: String): String =
            "'" + value.replace("'", "'\"'\"'") + "'"
    }
}
