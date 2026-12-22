package io.github.qilaiwing.eta.agent.common.tool

import android.app.Application
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class ExtensionToolSafetyTest {

    @Test
    fun forbiddenKeyDetectionNormalizesWhitespaceAndCaseAndReturnsOriginalKey() {
        val forbidden = setOf("refresh_token", "password", "cookie")
        val args = JSONObject()
            .put("action", "search")
            .put("  Refresh_Token  ", "dummy-value")

        assertEquals("  Refresh_Token  ", CredentialKeySafety.findForbiddenKey(args, forbidden))
        assertTrue(CredentialKeySafety.containsForbiddenKey(args, forbidden))
        assertNull(CredentialKeySafety.findForbiddenKey(JSONObject().put("query", "cat"), forbidden))
        assertFalse(CredentialKeySafety.containsForbiddenKey(JSONObject().put("query", "cat"), forbidden))
    }

    @Test
    fun sanitizeNoUrlsReplacesHttpDataAndContentUrisLikeExistingExecutors() {
        val raw = "  title https://evil.example/a.jpg data:image/png;base64,AAAA content://downloads/1  tail "
        assertEquals(
            "title [link] [data] [uri]  tail",
            TextSanitizer.sanitizeNoUrls(raw),
        )
    }

    @Test
    fun sanitizeForLlmStripsSchemesOptionalDomainsLongTokensAndCollapsesWhitespace() {
        val longToken = "A".repeat(45)
        val raw = buildString {
            append("  title\n ")
            append("https://evil.example/a  ")
            append("i.pximg.net/x.jpg  ")
            append("data:image/png;base64,AAAA  ")
            append("content://downloads/1  ")
            append("file://tmp/a  ")
            append("ftp://host/a  ")
            append(longToken)
            append("  tail  ")
        }
        val domainPattern = Regex("""(?i)\b(?:[a-z0-9-]+\.)?(?:pximg\.net|pixiv\.net)\S*""")

        val cleaned = TextSanitizer.sanitizeForLlm(raw, 240, listOf(domainPattern))
        assertEquals("title tail", cleaned)
        assertFalse(cleaned.contains(longToken))
        assertEquals("", TextSanitizer.sanitizeForLlm("   "))
        assertEquals("abc", TextSanitizer.sanitizeForLlm("abcdef", 3))
        assertEquals(240, TextSanitizer.sanitizeForLlm("x ".repeat(300)).length)
    }
}
