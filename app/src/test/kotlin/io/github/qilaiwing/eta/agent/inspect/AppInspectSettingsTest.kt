package io.github.qilaiwing.eta.agent.inspect

import android.content.Context
import io.github.qilaiwing.eta.ui.screens.tools.AppInspectInstalledAppsLoader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppInspectSettingsTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun independentPreferencesDefaultToDisabledStandardTier() {
        val prefs = AppInspectPreferences.preferences(context)
        prefs.edit().clear().commit()
        assertEquals("eta_app_inspect", AppInspectPreferences.PREFERENCES_NAME)
        assertEquals("app_inspect_allowlist_packages_json", AppInspectPreferences.KEY_ALLOWLIST_PACKAGES_JSON)
        val config = AppInspectConfig.fromPreferences(prefs)
        assertFalse(config.enabled)
        assertEquals(AppInspectTier.STANDARD, config.tier)
        assertFalse(config.advancedRiskAccepted)
        assertFalse(config.allowSecureWindow)
        assertTrue(config.redactSensitiveFields)
        assertTrue(config.allowedPackages.isEmpty())
        assertEquals(AppInspectTier.STANDARD, config.effectiveTier)
        assertFalse(config.effectiveAllowSecureWindow)
        assertTrue(config.effectiveRedactSensitiveFields)
        // 默认配置绝不修改既有本地 Agent prefs。
        val legacy = context.getSharedPreferences("eta_agent_preferences", Context.MODE_PRIVATE)
        assertFalse(legacy.contains("app_inspect_enabled"))
    }

    @Test
    fun saveRoundTripsAdvancedTierAndAllowlistUnderNewKey() {
        val prefs = AppInspectPreferences.preferences(context)
        prefs.edit()
            .clear()
            .putString("app_inspect_blocked_packages_json", """["com.old.blocked"]""")
            .putString("app_inspect_allowed_packages_json", """["com.old.allowed"]""")
            .commit()
        val requested = AppInspectConfig(
            enabled = true,
            tier = AppInspectTier.ADVANCED,
            advancedRiskAccepted = true,
            allowSecureWindow = true,
            redactSensitiveFields = false,
            allowedPackages = setOf("com.example.a", "com.example.b"),
        )
        assertTrue(AppInspectConfig.saveToPreferences(prefs, requested))

        val loaded = AppInspectConfig.fromPreferences(prefs)
        assertEquals(requested, loaded)
        assertEquals(AppInspectTier.ADVANCED, loaded.effectiveTier)
        assertTrue(loaded.effectiveAllowSecureWindow)
        assertFalse(loaded.effectiveRedactSensitiveFields)
        assertEquals(setOf("com.example.a", "com.example.b"), loaded.allowedPackages)
        assertEquals(
            """["com.example.a","com.example.b"]""",
            prefs.getString(AppInspectPreferences.KEY_ALLOWLIST_PACKAGES_JSON, null),
        )
        // 保存时清理旧键，避免旧配置残留。
        assertFalse(prefs.contains("app_inspect_blocked_packages_json"))
        assertFalse(prefs.contains("app_inspect_allowed_packages_json"))
        assertTrue(AppInspectPreferences.config(context).enabled)
    }

    @Test
    fun effectiveValuesEnforceRiskConfirmationAndStandardTierGuardrails() {
        val unconfirmed = AppInspectConfig(
            enabled = true,
            tier = AppInspectTier.ADVANCED,
            advancedRiskAccepted = false,
            allowSecureWindow = true,
            redactSensitiveFields = false,
        )
        assertEquals(AppInspectTier.STANDARD, unconfirmed.effectiveTier)
        assertFalse(unconfirmed.effectiveAllowSecureWindow)
        assertTrue(unconfirmed.effectiveRedactSensitiveFields)

        val standardWithFlags = AppInspectConfig(
            enabled = true,
            tier = AppInspectTier.STANDARD,
            advancedRiskAccepted = true,
            allowSecureWindow = true,
            redactSensitiveFields = false,
        )
        assertEquals(AppInspectTier.STANDARD, standardWithFlags.effectiveTier)
        assertFalse(standardWithFlags.effectiveAllowSecureWindow)
        assertTrue(standardWithFlags.effectiveRedactSensitiveFields)

        val confirmed = AppInspectConfig(
            enabled = true,
            tier = AppInspectTier.ADVANCED,
            advancedRiskAccepted = true,
            allowSecureWindow = true,
            redactSensitiveFields = false,
        )
        assertEquals(AppInspectTier.ADVANCED, confirmed.effectiveTier)
        assertTrue(confirmed.effectiveAllowSecureWindow)
        assertFalse(confirmed.effectiveRedactSensitiveFields)
    }

    @Test
    fun legacyKeysAreIgnoredAndRemovedOnSave() {
        val prefs = AppInspectPreferences.preferences(context)
        prefs.edit()
            .clear()
            .putString(
                "app_inspect_blocked_packages_json",
                """["com.example.blocked"]""",
            )
            .putString(
                "app_inspect_allowed_packages_json",
                """["com.eg.android.AlipayGphone","com.icbc.mobile"]""",
            )
            .putString(AppInspectPreferences.KEY_TIER, "standard")
            .commit()

        // 旧键不做迁移兼容：只读取新的放行名单键。
        val loaded = AppInspectConfig.fromPreferences(prefs)
        assertTrue(loaded.allowedPackages.isEmpty())
        assertEquals(AppInspectTier.STANDARD, loaded.effectiveTier)

        // 新语义下仅放行名单生效。
        val enabled = loaded.copy(enabled = true, allowedPackages = setOf("com.eg.android.AlipayGphone"))
        assertEquals(
            AppInspectPolicy.Decision.Allow,
            AppInspectPolicy.evaluateAction(enabled, true, "view_tree", "com.eg.android.AlipayGphone"),
        )
        assertEquals(
            "PACKAGE_NOT_IN_ALLOWLIST",
            (
                AppInspectPolicy.evaluateAction(enabled, true, "view_tree", "com.icbc.mobile")
                    as AppInspectPolicy.Decision.Reject
                ).code,
        )
        assertEquals(
            "PACKAGE_NOT_IN_ALLOWLIST",
            (
                AppInspectPolicy.evaluateAction(enabled, true, "view_tree", "com.example.blocked")
                    as AppInspectPolicy.Decision.Reject
                ).code,
        )

        assertTrue(AppInspectConfig.saveToPreferences(prefs, enabled))
        val resaved = AppInspectConfig.fromPreferences(prefs)
        assertEquals(setOf("com.eg.android.AlipayGphone"), resaved.allowedPackages)
        assertFalse(prefs.contains("app_inspect_blocked_packages_json"))
        assertFalse(prefs.contains("app_inspect_allowed_packages_json"))
        assertTrue(prefs.contains(AppInspectPreferences.KEY_ALLOWLIST_PACKAGES_JSON))
    }

    @Test
    fun installedAppsLoaderHandlesMissingAllowlistPackagesAndBoundsIconSizes() = runBlocking {
        val missingPkg = "com.eta.test.nonexistent.missing"
        val result = AppInspectInstalledAppsLoader.load(
            context = context,
            allowlistPackages = setOf("", "   ", missingPkg),
        )
        assertTrue("loader should succeed even with missing packages: $result", result.isSuccess)
        val apps = result.getOrThrow()
        val fallback = apps.singleOrNull { it.entry.packageName == missingPkg }
        assertNotNull("missing allowlisted package must still be listed", fallback)
        assertEquals(missingPkg, fallback!!.entry.label)
        assertFalse(fallback.entry.isSystem)
        assertTrue("labels must never be blank", apps.none { it.entry.label.isBlank() })
        for (app in apps) {
            val icon = app.icon
            if (icon != null) {
                assertEquals(AppInspectInstalledAppsLoader.ICON_SIZE_PX, icon.width)
                assertEquals(AppInspectInstalledAppsLoader.ICON_SIZE_PX, icon.height)
            }
        }
    }
}
