/*
 * Ported from eta-flat (GPL-3.0), source:
 *   app/src/main/kotlin/io/github/mangi/eta/agent/inspect/AppInspectPolicy.kt
 * Modified for Eta:
 * - package renamed
 * - full standard/advanced mode policy restored; advanced actions require a confirmed
 *   ADVANCED mode; JSON recursive redaction keeps password keys always [REDACTED_PASSWORD]
 *   while URL/image fields are preserved
 * - Eta allowlist-only policy: every app is blocked by default; only apps in the single
 *   allowlist (allowedPackages) can be inspected. Built-in sensitive-app rules and the
 *   old multi-list rules were removed.
 */
package io.github.qilaiwing.eta.agent.inspect

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

internal object AppInspectPolicy {
    val STANDARD_ACTIONS: Set<String> = setOf("view_tree", "extract_list")
    val ADVANCED_ACTIONS: Set<String> = setOf("inspect_object", "find_instances")
    val ALL_ACTIONS: Set<String> = STANDARD_ACTIONS + ADVANCED_ACTIONS

    private val PASSWORD_FIELD_KEYS = setOf(
        "password",
        "passwd",
        "pwd",
        "pin_code",
        "pincode",
        "passcode",
        "passphrase",
    )

    private val SENSITIVE_FIELD_FRAGMENTS = listOf(
        "password",
        "passwd",
        "pwd",
        "token",
        "access_token",
        "refresh_token",
        "cookie",
        "secret",
        "authorization",
        "auth_header",
        "session_id",
        "sessionid",
        "private_key",
        "credential",
        "access_key",
        "secret_key",
        "api_key",
        "apikey",
        "id_card",
        "bank_card",
        "cvv",
        "pin_code",
    )

    private val PUBLIC_FIELD_KEYS = setOf("url", "image_url", "cover", "cover_url", "avatar", "pic", "pic_url")

    sealed interface Decision {
        data object Allow : Decision
        data class Reject(val code: String, val message: String) : Decision
    }

    fun evaluateAction(
        config: AppInspectConfig,
        rootAvailable: Boolean,
        action: String,
        targetPackage: String?,
    ): Decision {
        if (!config.enabled) {
            return Decision.Reject(
                code = "APP_INSPECT_DISABLED",
                message = "应用透视未开启，请先在设置页开启该功能",
            )
        }
        if (!rootAvailable) {
            return Decision.Reject(
                code = "ROOT_REQUIRED",
                message = "应用透视需要 Root 权限才能读取其他应用的页面",
            )
        }
        if (action !in ALL_ACTIONS) {
            return Decision.Reject(
                code = "INVALID_ARGUMENT",
                message = "不支持的应用透视动作：$action",
            )
        }
        if (action in ADVANCED_ACTIONS && config.effectiveTier != AppInspectTier.ADVANCED) {
            return Decision.Reject(
                code = "ADVANCED_TIER_REQUIRED",
                message = "动作 $action 属于高级模式；需在设置页确认风险并切换到高级模式后方可使用",
            )
        }
        val normalized = targetPackage?.trim().orEmpty()
        // 仅放行名单：默认禁止所有应用，只有放行名单内的应用允许透视。
        if (normalized.isNotEmpty() && normalized !in config.allowedPackages) {
            return Decision.Reject(
                code = "PACKAGE_NOT_IN_ALLOWLIST",
                message = "应用透视默认禁止所有应用，请先在设置页放行名单中添加该应用（$normalized）",
            )
        }
        return Decision.Allow
    }

    fun redactJson(root: JSONObject, redactSensitiveFields: Boolean): JSONObject {
        val copy = JSONObject(root.toString())
        redactObjectInPlace(copy, redactSensitiveFields)
        return copy
    }

    private fun redactObjectInPlace(obj: JSONObject, redactSensitiveFields: Boolean) {
        val keys = obj.keys().asSequence().toList()
        for (key in keys) {
            val lower = key.lowercase(Locale.ROOT)
            val value = obj.opt(key)
            if (isAlwaysPasswordKey(lower)) {
                if (value != null && value != JSONObject.NULL) {
                    obj.put(key, "[REDACTED_PASSWORD]")
                }
                continue
            }
            if (redactSensitiveFields && isSensitiveKey(lower)) {
                if (value != null && value != JSONObject.NULL) {
                    obj.put(key, "[REDACTED]")
                }
                continue
            }
            when (value) {
                is JSONObject -> redactObjectInPlace(value, redactSensitiveFields)
                is JSONArray -> redactArrayInPlace(value, redactSensitiveFields)
            }
        }
    }

    private fun redactArrayInPlace(arr: JSONArray, redactSensitiveFields: Boolean) {
        for (i in 0 until arr.length()) {
            when (val elem = arr.opt(i)) {
                is JSONObject -> redactObjectInPlace(elem, redactSensitiveFields)
                is JSONArray -> redactArrayInPlace(elem, redactSensitiveFields)
            }
        }
    }

    private fun isAlwaysPasswordKey(lowerKey: String): Boolean =
        lowerKey in PASSWORD_FIELD_KEYS ||
            lowerKey.endsWith("_password") ||
            lowerKey.contains("password") ||
            lowerKey.contains("passwd") ||
            lowerKey.endsWith("pwd") ||
            lowerKey.contains("passcode") ||
            lowerKey.contains("passphrase")

    private fun isSensitiveKey(lowerKey: String): Boolean {
        if (lowerKey in PUBLIC_FIELD_KEYS) return false
        return SENSITIVE_FIELD_FRAGMENTS.any { lowerKey.contains(it) }
    }
}
