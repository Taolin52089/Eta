package io.github.qilaiwing.eta.agent.manga

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JmCookieJarTest {

    @Test
    fun injectsAuthenticatedAvsOnlyToTrustedApiOrigins() {
        val customDomain = "https://jm-custom.internal:8443"
        val jar = JmCookieJar(
            isTrustedApiUrl = { url -> JmCookieJar.isTrustedApiUrl(url, customDomain) },
        )
        jar.setAuthenticatedAvs("auth_session_token_abc")

        // 1. 内置默认 HTTPS API 域名：应携带 AVS
        val defaultApiUrl = "${JmDomains.DEFAULT_API_DOMAINS.first()}/favorite".toHttpUrl()
        val defaultCookies = jar.loadForRequest(defaultApiUrl)
        assertEquals("auth_session_token_abc", defaultCookies.firstOrNull { it.name == "AVS" }?.value)

        // 2. 用户显式配置的自定义 API 域名（精确 scheme + host + port）：应携带 AVS
        val customApiUrl = "$customDomain/favorite".toHttpUrl()
        val customCookies = jar.loadForRequest(customApiUrl)
        assertEquals("auth_session_token_abc", customCookies.firstOrNull { it.name == "AVS" }?.value)

        // 3. 图床域名：严禁携带 AVS
        val imageUrl = "${JmDomains.DEFAULT_IMAGE_HOSTS.first()}/media/photos/12345/00001.webp".toHttpUrl()
        val imageCookies = jar.loadForRequest(imageUrl)
        assertTrue(imageCookies.none { it.name.equals("AVS", ignoreCase = true) })

        // 4. 第三方陌生域名：严禁携带 AVS
        val thirdPartyUrl = "https://evil.example.com/steal".toHttpUrl()
        val thirdPartyCookies = jar.loadForRequest(thirdPartyUrl)
        assertTrue(thirdPartyCookies.none { it.name.equals("AVS", ignoreCase = true) })
    }

    @Test
    fun rejectsNonHttpsDefaultDomainAndMismatchedCustomSchemeOrPort() {
        val customDomain = "https://jm-custom.internal:8443"
        val jar = JmCookieJar(
            isTrustedApiUrl = { url -> JmCookieJar.isTrustedApiUrl(url, customDomain) },
        )
        jar.setAuthenticatedAvs("secret_avs_token")

        val defaultHost = JmDomains.DEFAULT_API_DOMAINS.first().toHttpUrl().host

        // 1. 默认 API 域降级为明文 HTTP：严禁携带 AVS
        val httpDefaultUrl = "http://$defaultHost/favorite".toHttpUrl()
        assertTrue(jar.loadForRequest(httpDefaultUrl).none { it.name.equals("AVS", ignoreCase = true) })

        // 2. 默认 API 域换端口：严禁携带 AVS
        val nonStandardPortDefaultUrl = "https://$defaultHost:8443/favorite".toHttpUrl()
        assertTrue(jar.loadForRequest(nonStandardPortDefaultUrl).none { it.name.equals("AVS", ignoreCase = true) })

        // 3. 自定义 API 域降级 HTTP（即使端口一致）：严禁携带 AVS
        val httpCustomUrl = "http://jm-custom.internal:8443/favorite".toHttpUrl()
        assertTrue(jar.loadForRequest(httpCustomUrl).none { it.name.equals("AVS", ignoreCase = true) })

        // 4. 自定义 API 域端口不一致：严禁携带 AVS
        val wrongPortCustomUrl = "https://jm-custom.internal:9443/favorite".toHttpUrl()
        assertTrue(jar.loadForRequest(wrongPortCustomUrl).none { it.name.equals("AVS", ignoreCase = true) })
        val defaultPortCustomUrl = "https://jm-custom.internal/favorite".toHttpUrl()
        assertTrue(jar.loadForRequest(defaultPortCustomUrl).none { it.name.equals("AVS", ignoreCase = true) })
    }

    @Test
    fun authoritativeSessionIgnoresAnonymousAvsOverwriteFromSetting() {
        val apiUrl = "${JmDomains.DEFAULT_API_DOMAINS.first()}/setting".toHttpUrl()
        val jar = JmCookieJar()
        jar.setAuthenticatedAvs("real_logged_in_avs")

        // 模拟 /setting 响应尝试覆盖匿名 AVS
        val guestCookie = Cookie.Builder()
            .name("AVS")
            .value("anonymous_guest_avs")
            .domain(apiUrl.host)
            .path("/")
            .expiresAt(System.currentTimeMillis() + 3_600_000L)
            .build()
        jar.saveFromResponse(apiUrl, listOf(guestCookie))

        val loaded = jar.loadForRequest(apiUrl)
        assertEquals("real_logged_in_avs", loaded.firstOrNull { it.name == "AVS" }?.value)
        assertTrue(jar.hasAuthenticatedSession())

        // 清除认证态后不再注入 AVS
        jar.clearAuthenticatedAvs()
        assertFalse(jar.hasAuthenticatedSession())
        assertTrue(jar.loadForRequest(apiUrl).none { it.name.equals("AVS", ignoreCase = true) })
    }

    @Test
    fun companionCookiesPersistAcrossColdStartAndClearWipesAllOnLogout() {
        val trustedApi = "${JmDomains.DEFAULT_API_DOMAINS.first()}/login".toHttpUrl()
        val otherTrustedApi = "${JmDomains.DEFAULT_API_DOMAINS.last()}/favorite".toHttpUrl()
        val imageUrl = "${JmDomains.DEFAULT_IMAGE_HOSTS.first()}/media/albums/100_3x4.jpg".toHttpUrl()

        val jar = JmCookieJar()
        jar.setAuthenticatedAvs("avs_primary_123")

        val shuntCookie = Cookie.Builder()
            .name("shunt")
            .value("2")
            .domain(trustedApi.host)
            .path("/")
            .expiresAt(System.currentTimeMillis() + 3_600_000L)
            .build()
        val routeCookie = Cookie.Builder()
            .name("JM_ROUTE")
            .value("node_alpha")
            .domain(trustedApi.host)
            .path("/")
            .expiresAt(System.currentTimeMillis() + 3_600_000L)
            .build()
        val expiredCookie = Cookie.Builder()
            .name("OLD_COOKIE")
            .value("gone")
            .domain(trustedApi.host)
            .path("/")
            .expiresAt(System.currentTimeMillis() - 1_000L)
            .build()
        jar.saveFromResponse(trustedApi, listOf(shuntCookie, routeCookie, expiredCookie))

        // 导出的伴随 Cookie 严格按可信 origin 过滤，不包含 AVS 也不包含过期 Cookie
        val trustedOrigin = JmDomains.DEFAULT_API_DOMAINS.first()
        val exported = jar.exportCompanionCookies(trustedOrigin)
        assertEquals(setOf("shunt", "JM_ROUTE"), exported.map { it.name }.toSet())
        assertTrue(exported.none { it.name.equals("AVS", ignoreCase = true) })

        // 冷启动恢复到全新 CookieJar
        val restoredJar = JmCookieJar()
        restoredJar.setAuthenticatedAvs("avs_primary_123")
        restoredJar.restoreCompanionCookies(exported, expectedOrigin = trustedOrigin)

        // 伴随 Cookie 仅在同源可信 API 域生效；跨镜像携带 AVS 但不越域泄露伴随 Cookie；图床不携带任何认证 Cookie
        val forSameOrigin = restoredJar.loadForRequest(trustedApi)
        assertEquals("avs_primary_123", forSameOrigin.firstOrNull { it.name == "AVS" }?.value)
        assertEquals("2", forSameOrigin.firstOrNull { it.name == "shunt" }?.value)
        assertEquals("node_alpha", forSameOrigin.firstOrNull { it.name == "JM_ROUTE" }?.value)

        val forOtherMirror = restoredJar.loadForRequest(otherTrustedApi)
        assertEquals("avs_primary_123", forOtherMirror.firstOrNull { it.name == "AVS" }?.value)
        assertTrue(forOtherMirror.none { it.name == "shunt" })

        val forImage = restoredJar.loadForRequest(imageUrl)
        assertTrue(forImage.isEmpty())

        // R5: logout 调用 clear() 后 AVS 与全部伴随 Cookie 均彻底清空
        restoredJar.clear()
        assertFalse(restoredJar.hasAuthenticatedSession())
        assertTrue(restoredJar.exportCompanionCookies(trustedOrigin).isEmpty())
        assertTrue(restoredJar.loadForRequest(trustedApi).isEmpty())
        assertTrue(restoredJar.loadForRequest(otherTrustedApi).isEmpty())
    }

    @Test
    fun domainScopedRestoredCompanionCookieMatchesTrustedSubdomain() {
        val trustedOrigin = JmDomains.DEFAULT_API_DOMAINS.first()
        val trustedUrl = "$trustedOrigin/login".toHttpUrl()
        val parentDomain = trustedUrl.host.substringAfter(".", trustedUrl.host)
        val futureMs = System.currentTimeMillis() + 3_600_000L
        val domainCookie = MangaStoredCookie(
            name = "cf_route",
            value = "node_alpha",
            domain = parentDomain,
            path = "/",
            expiresAt = futureMs,
            secure = true,
            httpOnly = true,
            hostOnly = false,
        )

        val restored = JmCookieJar()
        restored.setAuthenticatedAvs("avs_domain_scope_1")
        restored.restoreCompanionCookies(listOf(domainCookie), expectedOrigin = trustedOrigin)

        val loaded = restored.loadForRequest(trustedUrl)
        assertEquals("avs_domain_scope_1", loaded.firstOrNull { it.name == "AVS" }?.value)
        assertEquals("node_alpha", loaded.firstOrNull { it.name == "cf_route" }?.value)

        val exported = restored.exportCompanionCookies(trustedOrigin)
        assertEquals(listOf("cf_route"), exported.map { it.name })
    }

    @Test
    fun companionCookiesEnforceOriginWhitelistAndStrictSizeBounds() {
        val trustedOrigin = JmDomains.DEFAULT_API_DOMAINS.first()
        val trustedUrl = "$trustedOrigin/login".toHttpUrl()
        val evilUrl = "https://evil.attacker.invalid/login".toHttpUrl()
        val futureMs = System.currentTimeMillis() + 3_600_000L

        val jar = JmCookieJar()
        // 写入正常 Cookie、超长 name/value/path Cookie，以及恶意域 Cookie
        val normal = Cookie.Builder()
            .name("ok_route")
            .value("v1")
            .domain(trustedUrl.host)
            .path("/")
            .expiresAt(futureMs)
            .build()
        val oversizedName = Cookie.Builder()
            .name("n".repeat(JmCookieJar.MAX_COOKIE_NAME_LENGTH + 1))
            .value("x")
            .domain(trustedUrl.host)
            .path("/")
            .expiresAt(futureMs)
            .build()
        val oversizedValue = Cookie.Builder()
            .name("big_val")
            .value("v".repeat(JmCookieJar.MAX_COOKIE_VALUE_LENGTH + 1))
            .domain(trustedUrl.host)
            .path("/")
            .expiresAt(futureMs)
            .build()
        val oversizedPath = Cookie.Builder()
            .name("big_path")
            .value("ok")
            .domain(trustedUrl.host)
            .path("/" + "p".repeat(JmCookieJar.MAX_COOKIE_PATH_LENGTH))
            .expiresAt(futureMs)
            .build()
        val evilCookie = Cookie.Builder()
            .name("evil_sess")
            .value("steal")
            .domain(evilUrl.host)
            .path("/")
            .expiresAt(futureMs)
            .build()

        jar.saveFromResponse(trustedUrl, listOf(normal, oversizedName, oversizedValue, oversizedPath))
        jar.saveFromResponse(evilUrl, listOf(evilCookie))

        // 1. null / 空串 / 非法格式 / 不可信 origin 导出必须直接返回空列表（绝不回退扫全部 host）
        assertTrue(jar.exportCompanionCookies(null).isEmpty())
        assertTrue(jar.exportCompanionCookies("").isEmpty())
        assertTrue(jar.exportCompanionCookies("not a valid origin").isEmpty())
        assertTrue(jar.exportCompanionCookies("https://evil.attacker.invalid").isEmpty())
        assertTrue(jar.exportCompanionCookies(JmDomains.DEFAULT_IMAGE_HOSTS.first()).isEmpty())

        // 2. 可信 origin 导出仅保留合法尺寸条目，过滤掉超长 name/value/path
        val exported = jar.exportCompanionCookies(trustedOrigin)
        assertEquals(listOf("ok_route"), exported.map { it.name })

        // 3. 总体积上限 8192 与条数上限 16：写入 12 条各 900 字符 Cookie（总计 > 8192）
        val bulkJar = JmCookieJar()
        val bulkCookies = (1..12).map { idx ->
            Cookie.Builder()
                .name("c$idx")
                .value("x".repeat(900))
                .domain(trustedUrl.host)
                .path("/")
                .expiresAt(futureMs)
                .build()
        }
        bulkJar.saveFromResponse(trustedUrl, bulkCookies)
        val bounded = bulkJar.exportCompanionCookies(trustedOrigin)
        assertTrue("Expected bounded count < 12 due to 8192 cap, got ${bounded.size}", bounded.size in 1..9)
        val totalChars = bounded.sumOf { it.name.length + it.value.length + it.domain.length + it.path.length }
        assertTrue("Expected total chars <= 8192, got $totalChars", totalChars <= JmCookieJar.MAX_COMPANION_TOTAL_CHARS)

        // 4. restoreCompanionCookies 跳过不可信域名、超长 domain/value 及 AVS
        val restored = JmCookieJar()
        restored.restoreCompanionCookies(
            listOf(
                MangaStoredCookie(name = "AVS", value = "inject_attempt", domain = trustedUrl.host, expiresAt = futureMs),
                MangaStoredCookie(name = "evil", value = "bad", domain = "evil.attacker.invalid", expiresAt = futureMs),
                MangaStoredCookie(name = "huge_domain", value = "bad", domain = "a".repeat(260), expiresAt = futureMs),
                MangaStoredCookie(name = "huge_val", value = "z".repeat(1200), domain = trustedUrl.host, expiresAt = futureMs),
                MangaStoredCookie(name = "valid_restored", value = "yes", domain = trustedUrl.host, expiresAt = futureMs),
            ),
        )
        val loadedForTrusted = restored.loadForRequest(trustedUrl)
        assertEquals(listOf("valid_restored"), loadedForTrusted.map { it.name })
        assertTrue(restored.loadForRequest(evilUrl).isEmpty())
    }
}
