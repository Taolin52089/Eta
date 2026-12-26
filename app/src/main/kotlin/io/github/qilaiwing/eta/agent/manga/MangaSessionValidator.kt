package io.github.qilaiwing.eta.agent.manga

/**
 * 禁漫会话受控校验结果状态机：
 * - [Valid]：至少一个可信 API 域（优先已登录权威域）确认当前会话可用，携带最新资料与轮换后的 AVS；
 * - [ConfirmedExpired]：服务端以 API JSON 明确返回“未登录”，且满足跨域确认规则；
 * - [Inconclusive]：网络超时、5xx、WAF/HTML 401/403、3xx 重定向、解密或解析异常等无法判定的情况。
 *   只有 [ConfirmedExpired] 才允许上层把会话标记为过期；[Inconclusive] 绝不删除或标记过期。
 */
internal sealed interface JmSessionVerification {
    data class Valid(val result: JmLoginResult) : JmSessionVerification

    data class ConfirmedExpired(
        val rejectingOrigins: List<String>,
        val reason: String,
    ) : JmSessionVerification

    data class Inconclusive(val error: MangaException?) : JmSessionVerification
}

/**
 * 禁漫会话确认与节流策略（纯函数，便于 JVM 单测直接验证边界）。
 */
internal object MangaSessionPolicy {
    /** 静默重验证节流间隔：5 分钟。 */
    const val VERIFY_THROTTLE_MS: Long = 5L * 60L * 1000L

    /** 网络/不可判定结果后的重试冷却，防止并发与轮询风暴：60 秒。 */
    const val VERIFY_RETRY_COOLDOWN_MS: Long = 60L * 1000L

    /** 单次受控校验最多探测的可信 API 域数量。 */
    const val MAX_VERIFY_ORIGINS: Int = 4

    /**
     * 生成受控校验候选域：已登录权威域 `apiOrigin` 优先，其次域名池已知域（含自定义域与内置默认池域），
     * 仅保留可信 HTTPS API origin（由 [isTrustedOrigin] 白名单判定），绝不包含图床或第三方域。
     */
    fun candidateOrigins(
        authoritativeOrigin: String,
        poolOrigins: List<String>,
        isTrustedOrigin: (String) -> Boolean,
    ): List<String> {
        val ordered = LinkedHashSet<String>()
        val authoritative = MangaConfig.normalizeOptionalOrigin(authoritativeOrigin)
        if (authoritative != null) ordered.add(authoritative)
        for (raw in poolOrigins) {
            val normalized = MangaConfig.normalizeOptionalOrigin(raw) ?: continue
            ordered.add(normalized)
        }
        return ordered
            .filter { origin -> runCatching { isTrustedOrigin(origin) }.getOrDefault(false) }
            .take(MAX_VERIFY_ORIGINS)
    }

    /**
     * 是否构成“服务端明确确认未登录”：
     * - 已登录权威域本身明确 JSON 拒绝，且没有其它域网络/5xx 噪音（全部受试域一致拒绝或权威域唯一受试）；
     * - 或权威域拒绝且有至少第二个独立可信域也明确 JSON 拒绝；
     * - 或至少两个独立可信 API 域明确 JSON 拒绝（即使另一镜像 DNS/超时不可达）。
     * 单个非权威域 401、单次网络/5xx/超时/WAF 均返回 false。
     */
    fun isConfirmedExpired(
        authoritativeOrigin: String,
        explicitRejectingOrigins: Set<String>,
        inconclusiveCount: Int,
    ): Boolean {
        if (explicitRejectingOrigins.isEmpty()) return false
        val authoritative = MangaConfig.normalizeOptionalOrigin(authoritativeOrigin)
        val authoritativeRejected = authoritative != null && authoritative in explicitRejectingOrigins
        if (authoritativeRejected && (explicitRejectingOrigins.size >= 2 || inconclusiveCount == 0)) {
            return true
        }
        return explicitRejectingOrigins.size >= 2
    }

    /** 校验请求间隔是否仍处于节流窗口内（距上次成功 < 5min 或距上次尝试 < 60s 且非强制）。 */
    fun isWithinThrottle(
        nowMs: Long,
        lastAttemptMs: Long,
        lastSuccessMs: Long,
        force: Boolean,
    ): Boolean {
        if (force || lastAttemptMs <= 0L) return false
        val cooldown = if (lastSuccessMs >= lastAttemptMs) {
            VERIFY_THROTTLE_MS
        } else {
            VERIFY_RETRY_COOLDOWN_MS
        }
        return nowMs - lastAttemptMs < cooldown
    }
}
