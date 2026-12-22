package io.github.qilaiwing.eta.agent.pixiv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PixivUrlParserTest {

    @Test
    fun parsesIllustUrlsAndShorthands() {
        assertEquals(
            ParsedPixivTarget.Illust("12345678"),
            PixivUrlParser.parse("https://www.pixiv.net/artworks/12345678"),
        )
        assertEquals(
            ParsedPixivTarget.Illust("987654321"),
            PixivUrlParser.parse("https://www.pixiv.net/en/artworks/987654321#1"),
        )
        assertEquals(
            ParsedPixivTarget.Illust("555666"),
            PixivUrlParser.parse("https://pixiv.net/i/555666"),
        )
        assertEquals(
            ParsedPixivTarget.Illust("777888"),
            PixivUrlParser.parse("https://www.pixiv.net/member_illust.php?mode=medium&illust_id=777888"),
        )
        assertEquals(
            ParsedPixivTarget.Illust("11223344"),
            PixivUrlParser.parse("https://i.pximg.net/img-original/img/2026/01/02/12/00/00/11223344_p0.png"),
        )
        assertEquals(
            ParsedPixivTarget.Illust("22334455"),
            PixivUrlParser.parse("https://i-cf.pximg.net/img-master/img/2026/01/02/22334455_p2_master1200.jpg"),
        )
        assertEquals(
            ParsedPixivTarget.Illust("424242"),
            PixivUrlParser.parse("pid:424242"),
        )
        assertEquals(
            ParsedPixivTarget.Illust("424242"),
            PixivUrlParser.parse("PID=424242"),
        )
        assertEquals(
            ParsedPixivTarget.Illust("999000"),
            PixivUrlParser.parse("pixiv: 999000"),
        )
        assertEquals(
            ParsedPixivTarget.Illust("12345678"),
            PixivUrlParser.parse("www.pixiv.net/artworks/12345678"),
        )
    }

    @Test
    fun parsesArtistUrlsAndShorthands() {
        assertEquals(
            ParsedPixivTarget.Artist("10086"),
            PixivUrlParser.parse("https://www.pixiv.net/users/10086"),
        )
        assertEquals(
            ParsedPixivTarget.Artist("10086"),
            PixivUrlParser.parse("https://www.pixiv.net/en/users/10086/illustrations"),
        )
        assertEquals(
            ParsedPixivTarget.Artist("2048"),
            PixivUrlParser.parse("https://www.pixiv.net/u/2048"),
        )
        assertEquals(
            ParsedPixivTarget.Artist("3096"),
            PixivUrlParser.parse("https://www.pixiv.net/member.php?id=3096"),
        )
        assertEquals(
            ParsedPixivTarget.Artist("4096"),
            PixivUrlParser.parse("uid:4096"),
        )
    }

    @Test
    fun parsesAndDecodesTagUrls() {
        assertEquals(
            ParsedPixivTarget.TagSearch("ブルーアーカイブ"),
            PixivUrlParser.parse("https://www.pixiv.net/tags/%E3%83%96%E3%83%AB%E3%83%BC%E3%82%A2%E3%83%BC%E3%82%AB%E3%82%A4%E3%83%96/artworks"),
        )
        assertEquals(
            ParsedPixivTarget.TagSearch("C++"),
            PixivUrlParser.parse("https://www.pixiv.net/en/tags/C++/illustrations"),
        )
        assertEquals(
            ParsedPixivTarget.TagSearch("Blue Archive"),
            PixivUrlParser.parse("https://www.pixiv.net/tags/Blue%20Archive/artworks"),
        )
    }

    @Test
    fun rejectsDirtyStringsAndNonPixivHosts() {
        assertNull(PixivUrlParser.parseStrictNumericId("abc12345"))
        assertNull(PixivUrlParser.parseStrictNumericId("12345abc"))
        assertNull(PixivUrlParser.parseStrictNumericId("12345678901234567"))
        assertNull(PixivUrlParser.parseIllustId("please open 123456"))
        assertNull(PixivUrlParser.parseArtistId("artist 999"))
        assertNull(PixivUrlParser.parse("https://example.com/artworks/123456"))
        assertNull(PixivUrlParser.parse("https://evil-pixiv.net/artworks/123456"))
        assertNull(PixivUrlParser.parse("javascript:alert(1)"))
        assertEquals("123456", PixivUrlParser.parseStrictNumericId("  123456  "))
    }
}
