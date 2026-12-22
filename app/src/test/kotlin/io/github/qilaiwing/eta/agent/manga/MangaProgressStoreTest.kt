package io.github.qilaiwing.eta.agent.manga

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class MangaProgressStoreTest {

    @Before
    fun setUp() {
        MangaProgressStore.resetForTesting(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        MangaProgressStore.resetForTesting(RuntimeEnvironment.getApplication())
    }

    @Test
    fun saveLoadCommitSyncAndRemoveWork() {
        val context = RuntimeEnvironment.getApplication()
        val p = MangaProgress(
            albumId = "1494553",
            chapterId = "1494553",
            chapterIndex = 1,
            chapterTitle = "第1话",
            pageIndex = 12,
            pageCount = 30,
            updatedAt = 2_000L,
        )
        MangaProgressStore.save(context, p, commitSync = true)

        val loaded = MangaProgressStore.get(context, "1494553")
        assertNotNull(loaded)
        assertEquals(12, loaded!!.pageIndex)
        assertEquals(13, loaded.displayPageNumber)
        assertEquals(loaded, MangaProgressStore.progressFlow(context).value["1494553"])

        MangaProgressStore.remove(context, "1494553")
        assertNull(MangaProgressStore.get(context, "1494553"))
    }

    @Test
    fun enforces200EntryLruCapByUpdatedAt() {
        val context = RuntimeEnvironment.getApplication()
        for (i in 1..205) {
            MangaProgressStore.save(
                context = context,
                progress = MangaProgress(
                    albumId = i.toString(),
                    chapterId = i.toString(),
                    chapterIndex = 1,
                    pageIndex = i % 10,
                    pageCount = 20,
                    updatedAt = i.toLong() * 100L,
                ),
                commitSync = false,
            )
        }
        val all = MangaProgressStore.progressFlow(context).value
        assertEquals(MangaProgressStore.MAX_ENTRIES, all.size)
        // 最早的 1..5 应被淘汰，6..205 保留
        for (evicted in 1..5) {
            assertNull("Album $evicted should be evicted", all[evicted.toString()])
        }
        for (kept in 6..205) {
            assertNotNull("Album $kept should be kept", all[kept.toString()])
        }
    }
}
