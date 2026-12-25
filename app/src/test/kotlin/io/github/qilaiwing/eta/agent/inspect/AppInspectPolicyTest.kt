package io.github.qilaiwing.eta.agent.inspect

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppInspectPolicyTest {
    @Test
    fun disabledAndRootlessRequestsAreRejectedInOrder() {
        val disabled = AppInspectPolicy.evaluateAction(
            config = AppInspectConfig(enabled = false),
            rootAvailable = true,
            action = "view_tree",
            targetPackage = "com.coolapk.market",
        )
        assertEquals("APP_INSPECT_DISABLED", (disabled as AppInspectPolicy.Decision.Reject).code)

        val rootless = AppInspectPolicy.evaluateAction(
            config = AppInspectConfig(enabled = true),
            rootAvailable = false,
            action = "view_tree",
            targetPackage = "com.coolapk.market",
        )
        assertEquals("ROOT_REQUIRED", (rootless as AppInspectPolicy.Decision.Reject).code)

        val invalid = AppInspectPolicy.evaluateAction(
            config = AppInspectConfig(enabled = true),
            rootAvailable = true,
            action = "unknown_action",
            targetPackage = "com.coolapk.market",
        )
        assertEquals("INVALID_ARGUMENT", (invalid as AppInspectPolicy.Decision.Reject).code)
    }

    @Test
    fun advancedActionsRequireConfirmedAdvancedTier() {
        val unconfirmed = AppInspectConfig(
            enabled = true,
            tier = AppInspectTier.ADVANCED,
            advancedRiskAccepted = false,
            allowSecureWindow = true,
            redactSensitiveFields = false,
            allowedPackages = setOf("com.coolapk.market"),
        )
        assertEquals(AppInspectTier.STANDARD, unconfirmed.effectiveTier)
        assertFalse(unconfirmed.effectiveAllowSecureWindow)
        assertTrue(unconfirmed.effectiveRedactSensitiveFields)
        for (action in AppInspectPolicy.ADVANCED_ACTIONS) {
            val rejected = AppInspectPolicy.evaluateAction(
                config = unconfirmed,
                rootAvailable = true,
                action = action,
                targetPackage = "com.coolapk.market",
            )
            assertEquals("ADVANCED_TIER_REQUIRED", (rejected as AppInspectPolicy.Decision.Reject).code)
        }
        for (action in AppInspectPolicy.STANDARD_ACTIONS) {
            assertEquals(
                AppInspectPolicy.Decision.Allow,
                AppInspectPolicy.evaluateAction(
                    config = unconfirmed,
                    rootAvailable = true,
                    action = action,
                    targetPackage = "com.coolapk.market",
                ),
            )
        }

        val confirmed = unconfirmed.copy(advancedRiskAccepted = true)
        assertEquals(AppInspectTier.ADVANCED, confirmed.effectiveTier)
        assertTrue(confirmed.effectiveAllowSecureWindow)
        assertFalse(confirmed.effectiveRedactSensitiveFields)
        for (action in AppInspectPolicy.ALL_ACTIONS) {
            assertEquals(
                AppInspectPolicy.Decision.Allow,
                AppInspectPolicy.evaluateAction(
                    config = confirmed,
                    rootAvailable = true,
                    action = action,
                    targetPackage = "com.coolapk.market",
                ),
            )
        }
    }

    @Test
    fun defaultDeniesAllAppsWhenAllowlistIsEmpty() {
        val standard = AppInspectConfig(enabled = true)
        for (pkg in listOf(
            "com.coolapk.market",
            "com.eg.android.AlipayGphone",
            "com.icbc",
            "com.x8bit.bitwarden",
            "com.android.settings",
        )) {
            val rejected = AppInspectPolicy.evaluateAction(
                config = standard,
                rootAvailable = true,
                action = "view_tree",
                targetPackage = pkg,
            )
            val reject = rejected as AppInspectPolicy.Decision.Reject
            assertEquals("PACKAGE_NOT_IN_ALLOWLIST", reject.code)
            assertTrue(reject.message.contains("放行名单"))
            assertTrue(reject.message.contains("默认禁止所有应用"))
        }
        // 空放行名单在高级模式下同样默认拒绝所有应用。
        val advanced = AppInspectConfig(
            enabled = true,
            tier = AppInspectTier.ADVANCED,
            advancedRiskAccepted = true,
            allowSecureWindow = true,
            redactSensitiveFields = false,
        )
        val advancedRejected = AppInspectPolicy.evaluateAction(
            config = advanced,
            rootAvailable = true,
            action = "inspect_object",
            targetPackage = "com.coolapk.market",
        )
        assertEquals("PACKAGE_NOT_IN_ALLOWLIST", (advancedRejected as AppInspectPolicy.Decision.Reject).code)
    }

    @Test
    fun onlyAllowlistedAppsAreAllowed() {
        val standard = AppInspectConfig(
            enabled = true,
            allowedPackages = setOf("com.example.chat", "com.example.bank"),
        )
        assertEquals(
            AppInspectPolicy.Decision.Allow,
            AppInspectPolicy.evaluateAction(standard, true, "view_tree", "com.example.chat"),
        )
        assertEquals(
            AppInspectPolicy.Decision.Allow,
            AppInspectPolicy.evaluateAction(standard, true, "extract_list", "com.example.bank"),
        )
        val notAllowed = AppInspectPolicy.evaluateAction(standard, true, "view_tree", "com.example.other")
        val reject = notAllowed as AppInspectPolicy.Decision.Reject
        assertEquals("PACKAGE_NOT_IN_ALLOWLIST", reject.code)
        assertTrue(reject.message.contains("com.example.other"))

        val advanced = AppInspectConfig(
            enabled = true,
            tier = AppInspectTier.ADVANCED,
            advancedRiskAccepted = true,
            allowSecureWindow = true,
            redactSensitiveFields = false,
            allowedPackages = setOf("com.example.bank", "com.eg.android.AlipayGphone"),
        )
        assertEquals(
            AppInspectPolicy.Decision.Allow,
            AppInspectPolicy.evaluateAction(advanced, true, "inspect_object", "com.example.bank"),
        )
        assertEquals(
            AppInspectPolicy.Decision.Allow,
            AppInspectPolicy.evaluateAction(advanced, true, "find_instances", "com.eg.android.AlipayGphone"),
        )
        assertEquals(
            "PACKAGE_NOT_IN_ALLOWLIST",
            (
                AppInspectPolicy.evaluateAction(advanced, true, "find_instances", "com.example.other")
                    as AppInspectPolicy.Decision.Reject
                ).code,
        )
    }

    @Test
    fun standardModeAllowlistIsEffectiveWithoutBuiltinSensitivePackages() {
        // 旧内置敏感名单不再有特殊拦截：只要加入放行名单，标准模式即可透视。
        val standard = AppInspectConfig(
            enabled = true,
            tier = AppInspectTier.STANDARD,
            allowedPackages = setOf("com.eg.android.AlipayGphone", "com.x8bit.bitwarden"),
        )
        assertEquals(AppInspectTier.STANDARD, standard.effectiveTier)
        assertEquals(
            AppInspectPolicy.Decision.Allow,
            AppInspectPolicy.evaluateAction(standard, true, "view_tree", "com.eg.android.AlipayGphone"),
        )
        assertEquals(
            AppInspectPolicy.Decision.Allow,
            AppInspectPolicy.evaluateAction(standard, true, "extract_list", "com.x8bit.bitwarden"),
        )
        // 高级动作仍受高级模式门控。
        assertEquals(
            "ADVANCED_TIER_REQUIRED",
            (
                AppInspectPolicy.evaluateAction(standard, true, "inspect_object", "com.eg.android.AlipayGphone")
                    as AppInspectPolicy.Decision.Reject
                ).code,
        )
        // 未加入放行名单的旧内置敏感包同样默认拒绝。
        val notListed = AppInspectPolicy.evaluateAction(standard, true, "view_tree", "com.icbc.mobile")
        assertEquals("PACKAGE_NOT_IN_ALLOWLIST", (notListed as AppInspectPolicy.Decision.Reject).code)
    }

    @Test
    fun redactionMasksPasswordsAlwaysAndSensitiveFieldsWhenEnabled() {
        val raw = JSONObject()
            .put("ok", true)
            .put("password", "123456")
            .put("nested_password", "hunter2")
            .put("mPassword", "android-pass")
            .put("pin_code", "654321")
            .put(
                "items",
                JSONArray().put(
                    JSONObject()
                        .put("title", "安全测试")
                        .put("pic_url", "https://image.coolapk.com/feed/123.jpg")
                        .put("cover", "https://image.coolapk.com/feed/cover.jpg")
                        .put("access_token", "secret-token-value")
                        .put("cookie", "sid=abc")
                        .put("nested", JSONObject().put("api_key", "abc").put("url", "https://example.com/a"))
                        .put("list", JSONArray().put(JSONObject().put("password", "nested-pass"))),
                ),
            )
        val redacted = AppInspectPolicy.redactJson(raw, redactSensitiveFields = true)
        assertEquals("[REDACTED_PASSWORD]", redacted.getString("password"))
        assertEquals("[REDACTED_PASSWORD]", redacted.getString("nested_password"))
        assertEquals("[REDACTED_PASSWORD]", redacted.getString("mPassword"))
        assertEquals("[REDACTED_PASSWORD]", redacted.getString("pin_code"))
        val item = redacted.getJSONArray("items").getJSONObject(0)
        assertEquals("安全测试", item.getString("title"))
        assertEquals("https://image.coolapk.com/feed/123.jpg", item.getString("pic_url"))
        assertEquals("https://image.coolapk.com/feed/cover.jpg", item.getString("cover"))
        assertEquals("[REDACTED]", item.getString("access_token"))
        assertEquals("[REDACTED]", item.getString("cookie"))
        assertEquals("[REDACTED]", item.getJSONObject("nested").getString("api_key"))
        assertEquals("https://example.com/a", item.getJSONObject("nested").getString("url"))
        assertEquals(
            "[REDACTED_PASSWORD]",
            item.getJSONArray("list").getJSONObject(0).getString("password"),
        )

        val relaxed = AppInspectPolicy.redactJson(raw, redactSensitiveFields = false)
            .getJSONArray("items").getJSONObject(0)
        assertEquals("secret-token-value", relaxed.getString("access_token"))
        assertEquals("sid=abc", relaxed.getString("cookie"))
        assertEquals("abc", relaxed.getJSONObject("nested").getString("api_key"))
        // 密码键在任何模式下都始终脱敏。
        assertEquals("[REDACTED_PASSWORD]", relaxed.getJSONArray("list").getJSONObject(0).getString("password"))
    }
}
