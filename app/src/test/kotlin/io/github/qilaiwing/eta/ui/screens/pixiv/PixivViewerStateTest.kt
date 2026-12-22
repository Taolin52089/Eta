package io.github.qilaiwing.eta.ui.screens.pixiv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PixivViewerStateTest {

    @Test
    fun drawerExtrasStartOnlyWhenVisibleOnCurrentIllustAndNotLoadedOrLoading() {
        assertTrue(
            shouldStartPixivDrawerExtrasLoad(
                drawerVisible = true,
                hasIllust = true,
                currentIllustId = "100",
                targetIllustId = "100",
                state = PixivDrawerExtrasLoadState.Idle,
            ),
        )
        assertTrue(
            shouldStartPixivDrawerExtrasLoad(
                drawerVisible = true,
                hasIllust = true,
                currentIllustId = "100",
                targetIllustId = "100",
                state = PixivDrawerExtrasLoadState.Failed,
            ),
        )
        assertFalse(
            shouldStartPixivDrawerExtrasLoad(
                drawerVisible = false,
                hasIllust = true,
                currentIllustId = "100",
                targetIllustId = "100",
                state = PixivDrawerExtrasLoadState.Idle,
            ),
        )
        assertFalse(
            shouldStartPixivDrawerExtrasLoad(
                drawerVisible = true,
                hasIllust = false,
                currentIllustId = "100",
                targetIllustId = "100",
                state = PixivDrawerExtrasLoadState.Idle,
            ),
        )
        assertFalse(
            shouldStartPixivDrawerExtrasLoad(
                drawerVisible = true,
                hasIllust = true,
                currentIllustId = "101",
                targetIllustId = "100",
                state = PixivDrawerExtrasLoadState.Idle,
            ),
        )
        assertFalse(
            shouldStartPixivDrawerExtrasLoad(
                drawerVisible = true,
                hasIllust = true,
                currentIllustId = "100",
                targetIllustId = "100",
                state = PixivDrawerExtrasLoadState.Loading,
            ),
        )
        assertFalse(
            shouldStartPixivDrawerExtrasLoad(
                drawerVisible = true,
                hasIllust = true,
                currentIllustId = "100",
                targetIllustId = "100",
                state = PixivDrawerExtrasLoadState.Loaded,
            ),
        )
    }

    @Test
    fun cancelingDrawerLoadResetsOnlyLoadingToIdle() {
        assertEquals(
            PixivDrawerExtrasLoadState.Idle,
            pixivDrawerExtrasStateAfterCancel(PixivDrawerExtrasLoadState.Loading),
        )
        assertEquals(
            PixivDrawerExtrasLoadState.Idle,
            pixivDrawerExtrasStateAfterCancel(PixivDrawerExtrasLoadState.Idle),
        )
        assertEquals(
            PixivDrawerExtrasLoadState.Failed,
            pixivDrawerExtrasStateAfterCancel(PixivDrawerExtrasLoadState.Failed),
        )
        assertEquals(
            PixivDrawerExtrasLoadState.Loaded,
            pixivDrawerExtrasStateAfterCancel(PixivDrawerExtrasLoadState.Loaded),
        )
    }

    @Test
    fun staleAsyncResultIsRejectedAfterIllustChanges() {
        assertTrue(isPixivAsyncResultCurrent("100", "100"))
        assertFalse(isPixivAsyncResultCurrent("100", "101"))
        assertFalse(isPixivAsyncResultCurrent("", ""))
        assertFalse(isPixivAsyncResultCurrent("", "100"))
    }
}
