package io.github.qilaiwing.eta.agent.manga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JmDomainPoolTest {

    @Test
    fun exponentialBackoffCooldownAndRecoveryOnSuccess() {
        var nowMs = 1_000_000L
        val pool = JmDomainPool(
            defaultDomains = listOf("https://a.example", "https://b.example", "https://c.example"),
            clockMs = { nowMs },
        )

        // 1 次失败不进入冷却，但排在 0 失败域名之后
        pool.reportFailure("https://a.example")
        assertFalse(pool.isCoolingDown("https://a.example"))
        assertEquals("https://b.example", pool.orderedCandidates().first())

        // 第 2 次连续失败进入 60s 冷却
        pool.reportFailure("https://a.example")
        assertTrue(pool.isCoolingDown("https://a.example"))
        assertEquals(60_000L, pool.cooldownRemainingMs("https://a.example"))
        assertFalse("https://a.example" in pool.orderedCandidates())

        // 第 3 次 -> 120s；第 4 次 -> 240s；第 5 次 -> 480s；第 6 次封顶 600s
        pool.reportFailure("https://a.example")
        assertEquals(120_000L, pool.cooldownRemainingMs("https://a.example"))
        pool.reportFailure("https://a.example")
        assertEquals(240_000L, pool.cooldownRemainingMs("https://a.example"))
        pool.reportFailure("https://a.example")
        assertEquals(480_000L, pool.cooldownRemainingMs("https://a.example"))
        pool.reportFailure("https://a.example")
        assertEquals(600_000L, pool.cooldownRemainingMs("https://a.example"))

        // 冷却到期后重新可用，成功一次立即清零并提升优先级
        nowMs += 600_001L
        assertFalse(pool.isCoolingDown("https://a.example"))
        pool.reportSuccess("https://a.example")
        assertEquals("https://a.example", pool.orderedCandidates().first())
    }

    @Test
    fun customOverridePinsSingleDomainAndAllCoolingFallsBackBySoonestExpiry() {
        var nowMs = 5_000_000L
        val pool = JmDomainPool(
            defaultDomains = listOf("https://d1.example", "https://d2.example"),
            clockMs = { nowMs },
        )

        // 两个域名先后冷却，d1 到期更早
        pool.reportFailure("https://d1.example")
        pool.reportFailure("https://d1.example")
        nowMs += 10_000L
        pool.reportFailure("https://d2.example")
        pool.reportFailure("https://d2.example")

        val fallback = pool.orderedCandidates()
        assertEquals(listOf("https://d1.example", "https://d2.example"), fallback)

        // 自定义域名生效时锁定仅使用自定义域名
        pool.setCustomOverride("https://custom.example/")
        assertEquals(listOf("https://custom.example"), pool.orderedCandidates())

        // 清空自定义域名恢复池排序
        pool.setCustomOverride("")
        assertEquals(2, pool.orderedCandidates().size)
    }

    @Test
    fun dynamicPreferredPinsHealthyLoginOriginAheadOfHigherSuccessCount() {
        val pool = JmDomainPool(
            defaultDomains = listOf("https://d1.example", "https://d2.example", "https://d3.example"),
        )
        repeat(5) { pool.reportSuccess("https://d1.example") }
        assertEquals("https://d1.example", pool.orderedCandidates().first())

        // R4: 登录成功域设为 dynamicPreferred，即使 d1 历史成功次数更高，健康的 d3 也必须优先
        pool.setDynamicPreferred("https://d3.example/")
        assertEquals("https://d3.example", pool.orderedCandidates().first())

        // 一旦 pinned 域失败，自动回落让健康域排在前面
        pool.reportFailure("https://d3.example")
        assertEquals("https://d1.example", pool.orderedCandidates().first())
    }

    @Test
    fun verifiedFallbackPreferredDomainTakesPrecedenceOverMismatchedCustomOverrideUntilCustomChanges() {
        val pool = JmDomainPool(
            defaultDomains = listOf("https://d1.example", "https://d2.example"),
        )
        pool.setCustomOverride("https://custom.example")
        assertEquals(listOf("https://custom.example"), pool.orderedCandidates())

        // 受控校验判定自定义域不匹配，回退到已验证默认域 d2
        pool.setDynamicPreferred("https://d2.example")
        assertEquals(listOf("https://d2.example"), pool.orderedCandidates())

        // 配置未变化时重复 applyConfig 不清除回退首选
        pool.setCustomOverride("https://custom.example")
        assertEquals(listOf("https://d2.example"), pool.orderedCandidates())

        // 用户重新配置自定义域时清除旧首选，改用新自定义域
        pool.setCustomOverride("https://custom2.example")
        assertEquals(listOf("https://custom2.example"), pool.orderedCandidates())

        // 清空自定义域后恢复默认池（重新配置自定义域时已清除旧动态首选，两默认域均可用）
        pool.setCustomOverride("")
        assertEquals(
            setOf("https://d1.example", "https://d2.example"),
            pool.orderedCandidates().toSet(),
        )
    }
}
