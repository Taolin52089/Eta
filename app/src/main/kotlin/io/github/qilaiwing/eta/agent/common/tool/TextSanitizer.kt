package io.github.qilaiwing.eta.agent.common.tool

/**
 * 面向 LLM 的工具输出文本清洗：
 * - [sanitizeNoUrls] 保留 `[link]` / `[data]` / `[uri]` 占位符的替换语义；
 * - [sanitizeForLlm] 剥离 URL/URI、可选的业务域名模式与超长不透明 token/base64 片段，并压缩空白与截断。
 */
internal object TextSanitizer {
    private val HTTP_URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)
    private val DATA_URL_REGEX = Regex("""data:[a-zA-Z0-9/+.-]+;base64,[A-Za-z0-9+/=]+""", RegexOption.IGNORE_CASE)
    private val CONTENT_URI_REGEX = Regex("""content://\S+""", RegexOption.IGNORE_CASE)

    private val URL_OR_URI_REGEX = Regex(
        """(?i)\b(?:https?://|data:|content://|file://|ftp://)\S+""",
    )
    private val LONG_OPAQUE_TOKEN_REGEX = Regex("""[A-Za-z0-9+/_-]{40,}={0,2}""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun sanitizeNoUrls(raw: String): String =
        raw.replace(HTTP_URL_REGEX, "[link]")
            .replace(DATA_URL_REGEX, "[data]")
            .replace(CONTENT_URI_REGEX, "[uri]")
            .trim()

    fun sanitizeForLlm(
        raw: String,
        maxChars: Int = 240,
        extraStripPatterns: List<Regex> = emptyList(),
    ): String {
        if (raw.isBlank()) return ""
        var cleaned = URL_OR_URI_REGEX.replace(raw, " ")
        for (pattern in extraStripPatterns) {
            cleaned = pattern.replace(cleaned, " ")
        }
        cleaned = LONG_OPAQUE_TOKEN_REGEX.replace(cleaned, " ")
        cleaned = WHITESPACE_REGEX.replace(cleaned, " ").trim()
        return cleaned.take(maxChars)
    }
}
