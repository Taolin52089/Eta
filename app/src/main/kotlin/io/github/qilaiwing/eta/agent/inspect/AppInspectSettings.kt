/*
 * Ported from eta-flat (GPL-3.0), source:
 *   app/src/main/kotlin/io/github/mangi/eta/agent/inspect/AppInspectSettings.kt
 * Modified for Eta:
 * - package renamed to io.github.qilaiwing.eta.agent.inspect
 * - independent SharedPreferences("eta_app_inspect") storage (does not touch Prefs local agent keys)
 * - full standard + advanced mode support restored; effective* values enforce risk acceptance,
 *   standard-mode mandatory redaction and standard-mode FLAG_SECURE blocking
 * - single allowlist field/key (allowedPackages / app_inspect_allowlist_packages_json); old
 *   blocked/allowed preference keys are ignored and removed on save
 */
package io.github.qilaiwing.eta.agent.inspect

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

internal enum class AppInspectTier(val wireValue: String) {
    STANDARD("standard"),
    ADVANCED("advanced"),
    ;

    companion object {
        fun fromWireValue(raw: String?): AppInspectTier =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: STANDARD
    }
}

internal data class AppInspectConfig(
    val enabled: Boolean = false,
    val tier: AppInspectTier = AppInspectTier.STANDARD,
    val advancedRiskAccepted: Boolean = false,
    val allowSecureWindow: Boolean = false,
    val redactSensitiveFields: Boolean = true,
    val allowedPackages: Set<String> = emptySet(),
) {
    /** 仅当用户在得知风险并明确确认后，高级模式才真正生效；否则自动降回标准模式。 */
    val effectiveTier: AppInspectTier
        get() = if (tier == AppInspectTier.ADVANCED && advancedRiskAccepted) {
            AppInspectTier.ADVANCED
        } else {
            AppInspectTier.STANDARD
        }

    val effectiveAllowSecureWindow: Boolean
        get() = effectiveTier == AppInspectTier.ADVANCED && allowSecureWindow

    val effectiveRedactSensitiveFields: Boolean
        get() = if (effectiveTier == AppInspectTier.STANDARD) true else redactSensitiveFields

    companion object {
        fun fromPreferences(preferences: SharedPreferences?): AppInspectConfig {
            if (preferences == null) return AppInspectConfig()
            val enabled = runCatching {
                preferences.getBoolean(AppInspectPreferences.KEY_ENABLED, false)
            }.getOrDefault(false)
            val tier = AppInspectTier.fromWireValue(
                runCatching {
                    preferences.getString(AppInspectPreferences.KEY_TIER, AppInspectTier.STANDARD.wireValue)
                }.getOrNull(),
            )
            val riskAccepted = runCatching {
                preferences.getBoolean(AppInspectPreferences.KEY_ADVANCED_RISK_ACCEPTED, false)
            }.getOrDefault(false)
            val allowSecure = runCatching {
                preferences.getBoolean(AppInspectPreferences.KEY_ALLOW_SECURE_WINDOW, false)
            }.getOrDefault(false)
            val redactSensitive = runCatching {
                preferences.getBoolean(AppInspectPreferences.KEY_REDACT_SENSITIVE_FIELDS, true)
            }.getOrDefault(true)
            val allowed = decodeAllowedPackages(
                runCatching {
                    preferences.getString(AppInspectPreferences.KEY_ALLOWLIST_PACKAGES_JSON, "[]")
                }.getOrNull(),
            )
            return AppInspectConfig(
                enabled = enabled,
                tier = tier,
                advancedRiskAccepted = riskAccepted,
                allowSecureWindow = allowSecure,
                redactSensitiveFields = redactSensitive,
                allowedPackages = allowed,
            )
        }

        fun saveToPreferences(preferences: SharedPreferences, config: AppInspectConfig): Boolean =
            runCatching {
                preferences.edit()
                    .putBoolean(AppInspectPreferences.KEY_ENABLED, config.enabled)
                    .putString(AppInspectPreferences.KEY_TIER, config.tier.wireValue)
                    .putBoolean(AppInspectPreferences.KEY_ADVANCED_RISK_ACCEPTED, config.advancedRiskAccepted)
                    .putBoolean(AppInspectPreferences.KEY_ALLOW_SECURE_WINDOW, config.allowSecureWindow)
                    .putBoolean(AppInspectPreferences.KEY_REDACT_SENSITIVE_FIELDS, config.redactSensitiveFields)
                    .putString(
                        AppInspectPreferences.KEY_ALLOWLIST_PACKAGES_JSON,
                        encodeAllowedPackages(config.allowedPackages),
                    )
                    // 旧名单偏好键不再使用，保存时一并移除避免残留。
                    .remove("app_inspect_blocked_packages_json")
                    .remove("app_inspect_allowed_packages_json")
                    .commit()
            }.getOrDefault(false)

        private fun decodeAllowedPackages(rawJson: String?): Set<String> {
            if (rawJson.isNullOrBlank()) return emptySet()
            return runCatching {
                val arr = JSONArray(rawJson)
                buildSet(arr.length()) {
                    for (i in 0 until arr.length()) {
                        val pkg = arr.optString(i).trim()
                        if (pkg.isNotEmpty()) add(pkg)
                    }
                }
            }.getOrDefault(emptySet())
        }

        private fun encodeAllowedPackages(packages: Set<String>): String =
            JSONArray(packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()).toString()
    }
}

/** 独立于 Prefs 的本地存储，避免修改本地 Agent 开关集合或 RemotePreferences 协议。 */
internal object AppInspectPreferences {
    const val PREFERENCES_NAME = "eta_app_inspect"
    const val KEY_ENABLED = "app_inspect_enabled"
    const val KEY_TIER = "app_inspect_tier"
    const val KEY_ADVANCED_RISK_ACCEPTED = "app_inspect_advanced_risk_accepted"
    const val KEY_ALLOW_SECURE_WINDOW = "app_inspect_allow_secure_window"
    const val KEY_REDACT_SENSITIVE_FIELDS = "app_inspect_redact_sensitive_fields"
    const val KEY_ALLOWLIST_PACKAGES_JSON = "app_inspect_allowlist_packages_json"

    fun preferences(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun config(context: Context): AppInspectConfig =
        AppInspectConfig.fromPreferences(preferences(context))
}
