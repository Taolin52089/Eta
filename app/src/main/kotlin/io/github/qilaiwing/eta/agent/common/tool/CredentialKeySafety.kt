package io.github.qilaiwing.eta.agent.common.tool

import org.json.JSONObject

/**
 * 工具参数敏感凭据 key 的统一归一化与匹配。
 */
internal object CredentialKeySafety {
    fun normalizeKey(raw: String): String = raw.trim().lowercase()

    fun findForbiddenKey(args: JSONObject, forbiddenKeys: Set<String>): String? {
        val keys = args.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (normalizeKey(key) in forbiddenKeys) return key
        }
        return null
    }

    fun containsForbiddenKey(args: JSONObject, forbiddenKeys: Set<String>): Boolean =
        findForbiddenKey(args, forbiddenKeys) != null
}
