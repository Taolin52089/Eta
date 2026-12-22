package io.github.qilaiwing.eta.ui.components.chat

import io.github.qilaiwing.eta.agent.manga.MangaActivityPayload
import io.github.qilaiwing.eta.agent.manga.MangaAlbumDetail
import io.github.qilaiwing.eta.agent.manga.MangaCheckinPayload
import io.github.qilaiwing.eta.agent.manga.MangaDownloadSummary
import io.github.qilaiwing.eta.agent.manga.MangaFavoriteActionPayload
import io.github.qilaiwing.eta.agent.manga.MangaToolCatalog
import io.github.qilaiwing.eta.agent.pixiv.PixivActivityPayload
import io.github.qilaiwing.eta.agent.pixiv.PixivCardBookmark
import io.github.qilaiwing.eta.agent.pixiv.PixivCardIllust
import io.github.qilaiwing.eta.agent.pixiv.PixivToolCatalog
import io.github.qilaiwing.eta.ui.model.AgentMessageUi
import io.github.qilaiwing.eta.ui.model.ThinkingMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityMessageUi
import io.github.qilaiwing.eta.ui.model.ToolActivityStatusUi
import io.github.qilaiwing.eta.ui.model.UserMessageUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DimensionDeckTimelineHelperTest {

    private fun pixivBrowseMsg(
        id: String,
        action: String = PixivActivityPayload.ACTION_SEARCH,
        status: ToolActivityStatusUi = ToolActivityStatusUi.Success,
        authRequired: Boolean = false,
        confirmRequired: Boolean = false,
        errorMessage: String = "",
        detail: PixivCardIllust? = null,
        bookmark: PixivCardBookmark? = null,
    ): ToolActivityMessageUi = ToolActivityMessageUi(
        id = id,
        toolName = PixivToolCatalog.TOOL_NAME,
        status = status,
        argumentsSummary = action,
        resultSummary = null,
        command = PixivActivityPayload(
            action = action,
            authRequired = authRequired,
            confirmRequired = confirmRequired,
            errorMessage = errorMessage,
            detail = detail,
            bookmark = bookmark,
        ).encode(),
    )

    private fun mangaBrowseMsg(
        id: String,
        action: String = MangaActivityPayload.ACTION_SEARCH,
        status: ToolActivityStatusUi = ToolActivityStatusUi.Success,
        loginRequired: Boolean = false,
        confirmRequired: Boolean = false,
        errorMessage: String? = null,
        album: MangaAlbumDetail? = null,
        download: MangaDownloadSummary? = null,
        favoriteAction: MangaFavoriteActionPayload? = null,
        checkin: MangaCheckinPayload? = null,
    ): ToolActivityMessageUi = ToolActivityMessageUi(
        id = id,
        toolName = MangaToolCatalog.TOOL_NAME,
        status = status,
        argumentsSummary = action,
        resultSummary = null,
        command = MangaActivityPayload(
            action = action,
            loginRequired = loginRequired,
            confirmRequired = confirmRequired,
            errorMessage = errorMessage,
            album = album,
            download = download,
            favoriteAction = favoriteAction,
            checkin = checkin,
        ).encode(),
    )

    @Test
    fun collapsesEarlierBrowseCardsPerUserTurnKeepingOnlyLastStandalone() {
        val turn1Search1 = pixivBrowseMsg("pixiv-1", PixivActivityPayload.ACTION_SEARCH)
        val turn1Artist2 = pixivBrowseMsg("pixiv-2", PixivActivityPayload.ACTION_ARTIST)
        val turn2Browse1 = mangaBrowseMsg("manga-1", MangaActivityPayload.ACTION_BROWSE)
        val turn2Search2 = mangaBrowseMsg("manga-2", MangaActivityPayload.ACTION_SEARCH)

        val entries = listOf(
            UserMessageUi("u1", "找画师"),
            ThinkingMessageUi("t1", "先搜一下", isStreaming = false),
            turn1Search1,
            ThinkingMessageUi("t2", "再查主页", isStreaming = false),
            turn1Artist2,
            AgentMessageUi("a1", "这是画师作品"),
            UserMessageUi("u2", "换个本子"),
            turn2Browse1,
            turn2Search2,
            AgentMessageUi("a2", "找到啦"),
        ).toTimelineEntries()

        // Turn 1: u1, WorkProcess([t1, pixiv-1, t2]), Message(pixiv-2), a1
        // Turn 2: u2, WorkProcess([manga-1]), Message(manga-2), a2
        assertEquals(8, entries.size)
        val work1 = entries[1] as AgentTimelineEntry.WorkProcess
        assertEquals(listOf("t1", "pixiv-1", "t2"), work1.messages.map { it.id })
        assertEquals("pixiv-2", ((entries[2] as AgentTimelineEntry.Message).message).id)

        val work2 = entries[5] as AgentTimelineEntry.WorkProcess
        assertEquals(listOf("manga-1"), work2.messages.map { it.id })
        assertEquals("manga-2", ((entries[6] as AgentTimelineEntry.Message).message).id)
    }

    @Test
    fun neverCollapsesRunningConfirmAuthErrorOrActionCards() {
        val searchOk = pixivBrowseMsg("pixiv-ok", PixivActivityPayload.ACTION_SEARCH)
        val runningNext = pixivBrowseMsg("pixiv-run", PixivActivityPayload.ACTION_ARTIST, status = ToolActivityStatusUi.Running)
        val authErr = pixivBrowseMsg("pixiv-auth", PixivActivityPayload.ACTION_BOOKMARKS, authRequired = true)
        val failedErr = mangaBrowseMsg("manga-fail", MangaActivityPayload.ACTION_SEARCH, status = ToolActivityStatusUi.Failed)
        val confirmCard = pixivBrowseMsg(
            "pixiv-confirm",
            PixivActivityPayload.ACTION_BOOKMARK,
            confirmRequired = true,
            bookmark = PixivCardBookmark(bookmarkAction = "remove", illustId = "123", confirmed = false),
        )
        val detailCard = pixivBrowseMsg(
            "pixiv-detail",
            PixivActivityPayload.ACTION_ILLUST,
            detail = PixivCardIllust(id = "123", title = "Art"),
        )
        val mangaReadCard = mangaBrowseMsg(
            "manga-read",
            MangaActivityPayload.ACTION_READ,
            album = MangaAlbumDetail(albumId = "456", title = "Comic"),
        )
        val mangaDownloadCard = mangaBrowseMsg(
            "manga-dl",
            MangaActivityPayload.ACTION_DOWNLOAD,
            download = MangaDownloadSummary(albumId = "456", albumTitle = "Comic"),
        )
        val mangaCheckinCard = mangaBrowseMsg(
            "manga-checkin",
            MangaActivityPayload.ACTION_CHECKIN,
            checkin = MangaCheckinPayload(message = "Checked in"),
        )

        val messages = listOf(
            UserMessageUi("u1", "操作"),
            searchOk,
            runningNext,
            authErr,
            failedErr,
            confirmCard,
            detailCard,
            mangaReadCard,
            mangaDownloadCard,
            mangaCheckinCard,
        )

        assertTrue(isCollapsibleBrowseToolMessage(searchOk))
        assertFalse(isCollapsibleBrowseToolMessage(runningNext))
        assertFalse(isCollapsibleBrowseToolMessage(authErr))
        assertFalse(isCollapsibleBrowseToolMessage(failedErr))
        assertFalse(isCollapsibleBrowseToolMessage(confirmCard))
        assertFalse(isCollapsibleBrowseToolMessage(detailCard))
        assertFalse(isCollapsibleBrowseToolMessage(mangaReadCard))
        assertFalse(isCollapsibleBrowseToolMessage(mangaDownloadCard))
        assertFalse(isCollapsibleBrowseToolMessage(mangaCheckinCard))

        val entries = messages.toTimelineEntries()
        assertEquals(10, entries.size)
        assertTrue(entries.all { it is AgentTimelineEntry.Message })
    }

    @Test
    fun keepsLastCardPerToolInSameTurnWithoutCrossToolSuppression() {
        val mangaBrowse = mangaBrowseMsg("manga-browse-1", MangaActivityPayload.ACTION_BROWSE)
        val pixivSearch = pixivBrowseMsg("pixiv-search-1", PixivActivityPayload.ACTION_SEARCH)

        val entries = listOf(
            UserMessageUi("u1", "一边看禁漫榜单一边搜 Pixiv"),
            mangaBrowse,
            pixivSearch,
            AgentMessageUi("a1", "两个都帮老师找出来啦"),
        ).toTimelineEntries()

        assertEquals(4, entries.size)
        assertEquals("manga-browse-1", (entries[1] as AgentTimelineEntry.Message).message.id)
        assertEquals("pixiv-search-1", (entries[2] as AgentTimelineEntry.Message).message.id)
    }

    @Test
    fun foldsSameToolAcrossIntermediateAgentMessageWithinSameUserTurn() {
        val pixivSearch = pixivBrowseMsg("pixiv-search-1", PixivActivityPayload.ACTION_SEARCH)
        val pixivArtist = pixivBrowseMsg("pixiv-artist-2", PixivActivityPayload.ACTION_ARTIST)

        val entries = listOf(
            UserMessageUi("u1", "找 wlop 主页"),
            pixivSearch,
            AgentMessageUi("a-mid", "找到画师 UID 了，我去拉取他的主页作品～"),
            pixivArtist,
            AgentMessageUi("a-final", "已展示画师主页"),
        ).toTimelineEntries()

        assertEquals(5, entries.size)
        val collapsedWork = entries[1] as AgentTimelineEntry.WorkProcess
        assertEquals(listOf("pixiv-search-1"), collapsedWork.messages.map { it.id })
        assertEquals("a-mid", (entries[2] as AgentTimelineEntry.Message).message.id)
        assertEquals("pixiv-artist-2", (entries[3] as AgentTimelineEntry.Message).message.id)
        assertEquals("a-final", (entries[4] as AgentTimelineEntry.Message).message.id)
    }

    @Test
    fun safelySkipsEmptyAndLegacyMalformedCommands() {
        val nullCmd = ToolActivityMessageUi(
            id = "p-null",
            toolName = PixivToolCatalog.TOOL_NAME,
            status = ToolActivityStatusUi.Success,
            argumentsSummary = "search",
            resultSummary = null,
            command = null,
        )
        val blankCmd = ToolActivityMessageUi(
            id = "m-blank",
            toolName = MangaToolCatalog.TOOL_NAME,
            status = ToolActivityStatusUi.Success,
            argumentsSummary = "search",
            resultSummary = null,
            command = "   ",
        )
        val legacyCmd = ToolActivityMessageUi(
            id = "p-legacy",
            toolName = PixivToolCatalog.TOOL_NAME,
            status = ToolActivityStatusUi.Success,
            argumentsSummary = "search",
            resultSummary = null,
            command = "legacy-plain-text-not-json",
        )
        val validNext = pixivBrowseMsg("p-ok", PixivActivityPayload.ACTION_SEARCH)

        assertFalse(isCollapsibleBrowseToolMessage(nullCmd))
        assertFalse(isCollapsibleBrowseToolMessage(blankCmd))
        assertFalse(isCollapsibleBrowseToolMessage(legacyCmd))

        val entries = listOf(
            UserMessageUi("u1", "查记录"),
            nullCmd,
            blankCmd,
            legacyCmd,
            validNext,
        ).toTimelineEntries()

        assertEquals(5, entries.size)
        assertTrue(entries.all { it is AgentTimelineEntry.Message })
    }
}
