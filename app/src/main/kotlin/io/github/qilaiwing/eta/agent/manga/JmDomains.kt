package io.github.qilaiwing.eta.agent.manga

import kotlin.math.min

/**
 * 经 Phase 0 实测验证的移动端 API 域名池与图床域名池。
 *
 * 绝不把会触发 Cloudflare Challenge 的网页站（如 18comic.vip）放进 API 池。
 */
internal object JmDomains {
    val DEFAULT_API_DOMAINS: List<String> = listOf(
        "https://www.cdngwc.club",
        "https://www.cdngwc.net",
        "https://www.cdnhjk.net",
    )

    val DEFAULT_IMAGE_HOSTS: List<String> = listOf(
        "https://cdn-msp.jmdanjonproxy.xyz",
        "https://cdn-msp12.jmdanjonproxy.xyz",
        "https://cdn-msp2.jmdanjonproxy.xyz",
        "https://cdn-msp3.jmdanjonproxy.xyz",
    )
}

/**
 * 域名健康度与指数退避冷却池：
 * - 连续失败 >= 2 次进入冷却：60s -> 120s -> 240s -> 480s -> 上限 600s；
 * - 成功一次立即清零失败计数并提升优先级；
 * - 当自定义域名非空时，优先（且仅）使用自定义域名；
 * - 若所有域名都在冷却中，按最早过期时间回退尝试，避免永久锁死。
 */
internal class JmDomainPool(
    private val defaultDomains: List<String>,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private data class DomainHealth(
        var consecutiveFailures: Int = 0,
        var cooldownUntilMs: Long = 0L,
        var successCount: Int = 0,
    )

    private val lock = Any()
    private val healthMap = LinkedHashMap<String, DomainHealth>()
    private var customOverride: String? = null
    private var dynamicPreferred: String? = null

    init {
        defaultDomains.forEach { domain ->
            val clean = normalize(domain)
            if (clean.isNotEmpty()) {
                healthMap[clean] = DomainHealth()
            }
        }
    }

    fun setCustomOverride(origin: String?) {
        val clean = origin?.let(::normalize)?.takeIf { it.isNotEmpty() }
        synchronized(lock) {
            // 用户切换自定义域时清除旧动态首选，避免沿用上一自定义域的会话域；
            // 同一自定义域保持不变时保留动态首选，以便受控校验回退到已验证可信域后业务请求可继续使用该域。
            if (clean != customOverride && clean != null) {
                dynamicPreferred = null
            }
            customOverride = clean
            if (clean != null && clean !in healthMap) {
                healthMap[clean] = DomainHealth()
            }
        }
    }

    fun setDynamicPreferred(origin: String?) {
        val clean = origin?.let(::normalize)?.takeIf { it.isNotEmpty() }
        synchronized(lock) {
            dynamicPreferred = clean
            if (clean != null && clean !in healthMap) {
                healthMap[clean] = DomainHealth()
            }
        }
    }

    /**
     * 返回当前轮次应尝试的有序候选域名列表。
     */
    fun orderedCandidates(): List<String> = synchronized(lock) {
        val override = customOverride
        if (override != null) {
            // 自定义域被受控校验判定不匹配并回退到已验证可信域时，dynamicPreferred 指向回退域，
            // 优先使用该已验证域恢复会话；用户重新配置自定义域时会清空 dynamicPreferred。
            val fallbackPreferred = dynamicPreferred
            if (fallbackPreferred != null && fallbackPreferred != override) {
                return listOf(fallbackPreferred)
            }
            return listOf(override)
        }
        val now = clockMs()
        val orderedBase = LinkedHashSet<String>()
        dynamicPreferred?.let { orderedBase.add(it) }
        defaultDomains.forEach { d ->
            val clean = normalize(d)
            if (clean.isNotEmpty()) orderedBase.add(clean)
        }
        if (orderedBase.isEmpty()) return emptyList()

        val active = mutableListOf<String>()
        val cooling = mutableListOf<String>()
        for (domain in orderedBase) {
            val health = healthMap.getOrPut(domain) { DomainHealth() }
            if (health.cooldownUntilMs <= now) {
                active.add(domain)
            } else {
                cooling.add(domain)
            }
        }
        // 可用域名按失败次数少优先、已钉选首选域（健康态）优先、成功次数多优先排序
        val preferred = dynamicPreferred
        val sortedActive = active.sortedWith(
            compareBy<String> { healthMap[it]?.consecutiveFailures ?: 0 }
                .thenBy { if (preferred != null && it == preferred) 0 else 1 }
                .thenByDescending { healthMap[it]?.successCount ?: 0 },
        )
        if (sortedActive.isNotEmpty()) {
            return sortedActive
        }
        // 全部处于冷却时，按冷却最快到期的顺序兜底尝试
        return cooling.sortedBy { healthMap[it]?.cooldownUntilMs ?: Long.MAX_VALUE }
    }

    fun knownOrigins(): List<String> = synchronized(lock) {
        healthMap.keys.toList()
    }

    fun reportSuccess(domain: String) {
        val clean = normalize(domain)
        if (clean.isEmpty()) return
        synchronized(lock) {
            val health = healthMap.getOrPut(clean) { DomainHealth() }
            health.consecutiveFailures = 0
            health.cooldownUntilMs = 0L
            health.successCount += 1
        }
    }

    fun reportFailure(domain: String) {
        val clean = normalize(domain)
        if (clean.isEmpty()) return
        synchronized(lock) {
            val now = clockMs()
            val health = healthMap.getOrPut(clean) { DomainHealth() }
            health.consecutiveFailures += 1
            if (health.consecutiveFailures >= FAILURE_THRESHOLD) {
                val exponent = (health.consecutiveFailures - FAILURE_THRESHOLD).coerceAtMost(6)
                val cooldownSec = min(BASE_COOLDOWN_SEC shl exponent, MAX_COOLDOWN_SEC)
                health.cooldownUntilMs = now + cooldownSec * 1_000L
            }
        }
    }

    fun isCoolingDown(domain: String): Boolean {
        val clean = normalize(domain)
        synchronized(lock) {
            val health = healthMap[clean] ?: return false
            return health.cooldownUntilMs > clockMs()
        }
    }

    fun cooldownRemainingMs(domain: String): Long {
        val clean = normalize(domain)
        synchronized(lock) {
            val health = healthMap[clean] ?: return 0L
            return (health.cooldownUntilMs - clockMs()).coerceAtLeast(0L)
        }
    }

    fun resetHealth() {
        synchronized(lock) {
            healthMap.values.forEach {
                it.consecutiveFailures = 0
                it.cooldownUntilMs = 0L
                it.successCount = 0
            }
        }
    }

    private fun normalize(raw: String): String = raw.trim().trimEnd('/')

    companion object {
        const val FAILURE_THRESHOLD = 2
        const val BASE_COOLDOWN_SEC = 60L
        const val MAX_COOLDOWN_SEC = 600L
    }
}
