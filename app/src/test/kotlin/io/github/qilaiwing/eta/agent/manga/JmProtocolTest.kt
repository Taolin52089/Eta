package io.github.qilaiwing.eta.agent.manga

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class JmProtocolTest {

    @Test
    fun parseSettingSupportsBothPlainJsonAndEncryptedBase64() {
        val ts = 1764653100L
        val inner = """{"img_host":"https://cdn-msp.jmdanjonproxy.xyz/","jm3_version":"2.1.14","base_url":"https://www.cdngwc.club/"}"""

        val plainEnvelope = """{"code":200,"data":$inner}"""
        val parsedPlain = JmProtocol.parseSetting(plainEnvelope, ts)
        assertEquals("https://cdn-msp.jmdanjonproxy.xyz", parsedPlain.imgHost)
        assertEquals("2.1.14", parsedPlain.version)
        assertEquals("https://www.cdngwc.club", parsedPlain.baseUrl)

        val encryptedData = JmCrypto.encryptData(inner, ts, JmCrypto.APP_DATA_SECRET)
        val encryptedEnvelope = JSONObject().put("code", 200).put("data", encryptedData).toString()
        val parsedEncrypted = JmProtocol.parseSetting(encryptedEnvelope, ts)
        assertEquals(parsedPlain, parsedEncrypted)
    }

    @Test
    fun parseSearchExtractsItemsAndCategory() {
        val ts = 1764653200L
        val inner = """
            {
              "search_query": "蓝档",
              "total": "42",
              "content": [
                {
                  "id": "1494553",
                  "author": "画师A",
                  "name": "测试作品标题",
                  "category": {"id": "1", "title": "同人"},
                  "category_sub": {"id": "2", "title": "汉化"},
                  "adddate": "2026-12-01"
                }
              ]
            }
        """.trimIndent()
        val envelope = JSONObject()
            .put("code", 200)
            .put("data", JmCrypto.encryptData(inner, ts))
            .toString()

        val page = JmProtocol.parseSearch(envelope, ts, "蓝档", MangaSearchOrder.POPULAR, 2)
        assertEquals("蓝档", page.query)
        assertEquals("popular", page.order)
        assertEquals(2, page.page)
        assertEquals(42, page.total)
        assertEquals(1, page.items.size)
        assertEquals("1494553", page.items[0].albumId)
        assertEquals("同人 · 汉化", page.items[0].category)
    }

    @Test
    fun parseAlbumSynthesizesSingleChapterWhenSeriesEmptyAndSortsMultiChapters() {
        val ts = 1764653300L
        val singleInner = """
            {
              "id": "1494553",
              "name": "单话本",
              "author": ["作者1"],
              "tags": ["全彩", "中文"],
              "description": "简介内容",
              "total_views": "12345",
              "likes": "678",
              "total_photos": "24",
              "series": []
            }
        """.trimIndent()
        val singleEnv = JSONObject().put("code", 200).put("data", JmCrypto.encryptData(singleInner, ts)).toString()
        val single = JmProtocol.parseAlbum(singleEnv, ts, "1494553")
        assertEquals(1, single.chapters.size)
        assertEquals("1494553", single.chapters[0].chapterId)
        assertEquals(1, single.chapters[0].sort)

        val multiInner = """
            {
              "id": "200001",
              "name": "连载本",
              "author": ["作者2"],
              "tags": ["连载"],
              "series": [
                {"id": "200003", "name": "第三话", "sort": "3"},
                {"id": "200001", "name": "", "sort": "1"},
                {"id": "200002", "name": "第二话", "sort": "2"}
              ]
            }
        """.trimIndent()
        val multiEnv = JSONObject().put("code", 200).put("data", JmCrypto.encryptData(multiInner, ts)).toString()
        val multi = JmProtocol.parseAlbum(multiEnv, ts, "200001")
        assertEquals(listOf("200001", "200002", "200003"), multi.chapters.map { it.chapterId })
        assertEquals("第1话", multi.chapters[0].title)
    }

    @Test
    fun parseChapterAndScrambleIdTemplate() {
        val ts = 1764653400L
        val inner = """
            {
              "id": "1494553",
              "name": "测试章节",
              "images": ["00001.webp", "00002.webp"],
              "addtime": "1764600000",
              "series": []
            }
        """.trimIndent()
        val env = JSONObject().put("code", 200).put("data", JmCrypto.encryptData(inner, ts)).toString()
        val scrambleId = JmProtocol.parseScrambleIdFromTemplate("<script>var scramble_id = 220980;</script>")
        assertEquals(220980, scrambleId)
        assertEquals(JmScramble.DEFAULT_SCRAMBLE_ID, JmProtocol.parseScrambleIdFromTemplate("<html>no id</html>"))

        val chapter = JmProtocol.parseChapter(env, ts, "1494553", "1494553", scrambleId)
        assertEquals(listOf("00001.webp", "00002.webp"), chapter.images)
        assertEquals(220980, chapter.scrambleId)
    }

    @Test
    fun unwrapEnvelopeThrowsOnNon200Code() {
        val err = assertThrows(MangaException::class.java) {
            JmProtocol.unwrapObjectEnvelope("""{"code":404,"errorMsg":"不存在"}""", 1700000000L)
        }
        assertEquals(MangaErrorCode.NOT_FOUND, err.code)
    }

    @Test
    fun parseChapterStrictlyValidatesNumericIdsAndFallsBackToNumericRequestedId() {
        val ts = 1764653450L
        val badInner = """
            {
              "id": "../escape",
              "name": "异常章节",
              "images": ["00001.webp"],
              "addtime": "1764600000",
              "series": [
                {"id": "../bad", "name": "坏章节", "sort": "1"},
                {"id": "1494554", "name": "正常章节", "sort": "2"}
              ]
            }
        """.trimIndent()
        val badEnv = JSONObject().put("code", 200).put("data", JmCrypto.encryptData(badInner, ts)).toString()

        // 服务端非法 id 回退到合法的请求 id，且系列中的非法 id 被过滤
        val chapter = JmProtocol.parseChapter(badEnv, ts, "1494553", "1494553", 220980)
        assertEquals("1494553", chapter.chapterId)
        assertEquals("1494553", chapter.albumId)
        assertEquals(listOf("1494554"), chapter.series.map { it.chapterId })

        val noValidId = assertThrows(MangaException::class.java) {
            JmProtocol.parseChapter(badEnv, ts, "../escape", "../escape", 220980)
        }
        assertEquals(MangaErrorCode.NOT_FOUND, noValidId.code)
    }

    @Test
    fun parseAlbumDeduplicatesChapterIdsAndChapterFallbackUsesAlbumIdHint() {
        val ts = 1764653500L
        val dupInner = """
            {
              "id": "300001",
              "name": "去重测试",
              "series": [
                {"id": "300002", "name": "第二话A", "sort": "2"},
                {"id": "300001", "name": "第一话", "sort": "1"},
                {"id": "300002", "name": "第二话重复", "sort": "2"}
              ]
            }
        """.trimIndent()
        val env = JSONObject().put("code", 200).put("data", JmCrypto.encryptData(dupInner, ts)).toString()
        val album = JmProtocol.parseAlbum(env, ts, "300001")
        assertEquals(listOf("300001", "300002"), album.chapters.map { it.chapterId })

        val chapterInner = """
            {
              "id": "300002",
              "name": "第二话",
              "images": ["00001.webp"],
              "addtime": "1764600000",
              "series": [
                {"id": "999999", "name": "第一话", "sort": "1"},
                {"id": "300002", "name": "第二话", "sort": "2"}
              ]
            }
        """.trimIndent()
        val chEnv = JSONObject().put("code", 200).put("data", JmCrypto.encryptData(chapterInner, ts)).toString()
        val withHint = JmProtocol.parseChapter(chEnv, ts, "300002", albumIdHint = "300001", scrambleId = 220980)
        assertEquals("300001", withHint.albumId)
        val withoutHint = JmProtocol.parseChapter(chEnv, ts, "300002", albumIdHint = "", scrambleId = 220980)
        assertEquals("300002", withoutHint.albumId)
    }

    @Test
    fun resolveBrowseOrderParamOnlyAppendsTimeSuffixForPopular() {
        assertEquals("mv", JmProtocol.resolveBrowseOrderParam(MangaSearchOrder.POPULAR, MangaTimeRange.ALL))
        assertEquals("mv_t", JmProtocol.resolveBrowseOrderParam(MangaSearchOrder.POPULAR, MangaTimeRange.TODAY))
        assertEquals("mv_w", JmProtocol.resolveBrowseOrderParam(MangaSearchOrder.POPULAR, MangaTimeRange.WEEK))
        assertEquals("mv_m", JmProtocol.resolveBrowseOrderParam(MangaSearchOrder.POPULAR, MangaTimeRange.MONTH))
        // 非 popular 排序不拼接时间后缀（避免服务端静默回退到 mr）
        assertEquals("mr", JmProtocol.resolveBrowseOrderParam(MangaSearchOrder.LATEST, MangaTimeRange.WEEK))
        assertEquals("tf", JmProtocol.resolveBrowseOrderParam(MangaSearchOrder.LIKES, MangaTimeRange.MONTH))
        assertEquals("mp", JmProtocol.resolveBrowseOrderParam(MangaSearchOrder.PICTURES, MangaTimeRange.TODAY))
        assertEquals("tr", JmProtocol.resolveBrowseOrderParam(MangaSearchOrder.SCORE, MangaTimeRange.WEEK))
    }

    @Test
    fun parseBrowseHandlesNullCategorySubAndNumericTotal() {
        val ts = 1764653900L
        val inner = """
            {
              "search_query": "",
              "total": 290,
              "content": [
                {
                  "id": "287234",
                  "author": "画师A",
                  "name": "同人周榜作品",
                  "image": "",
                  "category": {"id": "1", "title": "同人"},
                  "category_sub": {"id": null, "title": null},
                  "adddate": "2026-11-30"
                }
              ]
            }
        """.trimIndent()
        val env = JSONObject().put("code", 200).put("data", JmCrypto.encryptData(inner, ts)).toString()
        val page = JmProtocol.parseBrowse(
            rawBody = env,
            timestampSec = ts,
            category = MangaBrowseCategory.DOUJIN,
            timeRange = MangaTimeRange.WEEK,
            order = MangaSearchOrder.POPULAR,
            page = 1,
        )
        assertEquals(true, page.isBrowse)
        assertEquals("doujin", page.category)
        assertEquals("week", page.timeRange)
        assertEquals("popular", page.order)
        assertEquals(290, page.total)
        assertEquals(1, page.items.size)
        assertEquals("287234", page.items[0].albumId)
        assertEquals("同人", page.items[0].category)
    }
}
