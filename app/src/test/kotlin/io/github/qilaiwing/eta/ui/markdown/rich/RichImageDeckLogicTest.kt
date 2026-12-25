package io.github.qilaiwing.eta.ui.markdown.rich

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 富格式牌堆纯逻辑回归：索引钳制、背景牌循环、姿态循环、拖拽阻尼与阈值切换。 */
class RichImageDeckLogicTest {

    @Test
    fun clampDeckIndexHandlesEmptyAndOutOfRange() {
        assertEquals(0, clampDeckIndex(3, 0))
        assertEquals(0, clampDeckIndex(-1, 0))
        assertEquals(0, clampDeckIndex(-3, 5))
        assertEquals(2, clampDeckIndex(2, 3))
        assertEquals(4, clampDeckIndex(9, 5))
    }

    @Test
    fun deckPoseIndexCyclesAcrossThreeAsymmetricPoses() {
        assertEquals(0, deckPoseIndex(0))
        assertEquals(1, deckPoseIndex(1))
        assertEquals(2, deckPoseIndex(2))
        assertEquals(0, deckPoseIndex(3))
        assertEquals(2, deckPoseIndex(5))
        assertEquals(2, deckPoseIndex(-1))
        assertEquals(0, deckPoseIndex(-3))
    }

    @Test
    fun deckBackgroundIndicesWrapAndMatchItemCount() {
        assertEquals(emptyList<Int>(), deckBackgroundIndices(0, 0))
        assertEquals(emptyList<Int>(), deckBackgroundIndices(0, 1))
        assertEquals(listOf(1), deckBackgroundIndices(0, 2))
        assertEquals(listOf(0), deckBackgroundIndices(1, 2))
        assertEquals(listOf(1, 2), deckBackgroundIndices(0, 3))
        assertEquals(listOf(2, 3), deckBackgroundIndices(1, 4))
        assertEquals(listOf(0, 1), deckBackgroundIndices(3, 4))
    }

    @Test
    fun dampenedDeckDragDeltaReducesOnlyAtBoundary() {
        assertEquals(10f, dampenedDeckDragDelta(10f, atBoundary = false), 0.0001f)
        assertEquals(3f, dampenedDeckDragDelta(10f, atBoundary = true), 0.0001f)
        assertEquals(-3f, dampenedDeckDragDelta(-10f, atBoundary = true), 0.0001f)
    }

    @Test
    fun resolveDeckSwipeTargetRespectsThresholdAndBoundaries() {
        assertNull(resolveDeckSwipeTarget(currentIndex = 0, itemCount = 1, dragOffsetPx = 100f, thresholdPx = 46f))
        assertNull(resolveDeckSwipeTarget(currentIndex = 0, itemCount = 3, dragOffsetPx = 45f, thresholdPx = 46f))
        assertNull(resolveDeckSwipeTarget(currentIndex = 0, itemCount = 3, dragOffsetPx = -45f, thresholdPx = 46f))
        assertNull(resolveDeckSwipeTarget(currentIndex = 0, itemCount = 3, dragOffsetPx = 80f, thresholdPx = 46f))
        assertNull(resolveDeckSwipeTarget(currentIndex = 2, itemCount = 3, dragOffsetPx = -80f, thresholdPx = 46f))
        assertNull(resolveDeckSwipeTarget(currentIndex = 1, itemCount = 3, dragOffsetPx = -80f, thresholdPx = 0f))

        assertEquals(
            1,
            resolveDeckSwipeTarget(currentIndex = 0, itemCount = 3, dragOffsetPx = -46f, thresholdPx = 46f),
        )
        assertEquals(
            0,
            resolveDeckSwipeTarget(currentIndex = 1, itemCount = 3, dragOffsetPx = 46f, thresholdPx = 46f),
        )
        assertEquals(
            2,
            resolveDeckSwipeTarget(currentIndex = 1, itemCount = 3, dragOffsetPx = -120f, thresholdPx = 46f),
        )
    }

    @Test
    fun imageDeckPageCountUses18PerPageWithAtLeastOnePage() {
        assertEquals(1, imageDeckPageCount(0))
        assertEquals(1, imageDeckPageCount(1))
        assertEquals(1, imageDeckPageCount(18))
        assertEquals(2, imageDeckPageCount(19))
        assertEquals(2, imageDeckPageCount(36))
        assertEquals(3, imageDeckPageCount(37))
        assertEquals(4, imageDeckPageCount(55))
    }

    @Test
    fun imageDeckPageItemsSlices18PerPageAndClampsOutOfRange() {
        val items = (0 until 40).toList()

        val page0 = imageDeckPageItems(items, pageIndex = 0)
        assertEquals(18, page0.size)
        assertEquals(0, page0.first())
        assertEquals(17, page0.last())

        val page1 = imageDeckPageItems(items, pageIndex = 1)
        assertEquals(18, page1.size)
        assertEquals(18, page1.first())
        assertEquals(35, page1.last())

        val page2 = imageDeckPageItems(items, pageIndex = 2)
        assertEquals(4, page2.size)
        assertEquals(36, page2.first())
        assertEquals(39, page2.last())

        assertEquals(page0, imageDeckPageItems(items, pageIndex = -3))
        assertEquals(page2, imageDeckPageItems(items, pageIndex = 99))
        assertEquals(emptyList<Int>(), imageDeckPageItems(emptyList<Int>(), pageIndex = 0))
    }

    @Test
    fun imageDeckPageStartReturnsGlobalIndexForPreviewAndBounds() {
        assertEquals(0, imageDeckPageStart(pageIndex = 0, itemCount = 40))
        assertEquals(18, imageDeckPageStart(pageIndex = 1, itemCount = 40))
        assertEquals(36, imageDeckPageStart(pageIndex = 2, itemCount = 40))
        assertEquals(0, imageDeckPageStart(pageIndex = -1, itemCount = 40))
        assertEquals(36, imageDeckPageStart(pageIndex = 9, itemCount = 40))
        assertEquals(0, imageDeckPageStart(pageIndex = 0, itemCount = 0))
    }

    @Test
    fun pageSwipeNeverCrossesPageBoundary() {
        val pageSize = imageDeckPageItems((0 until 40).toList(), pageIndex = 1).size
        assertEquals(18, pageSize)
        // 页内首张右滑、末张左滑都保持在当前页，不跨页。
        assertNull(resolveDeckSwipeTarget(currentIndex = 0, itemCount = pageSize, dragOffsetPx = 200f, thresholdPx = 46f))
        assertNull(resolveDeckSwipeTarget(currentIndex = pageSize - 1, itemCount = pageSize, dragOffsetPx = -200f, thresholdPx = 46f))
        assertEquals(17, resolveDeckSwipeTarget(currentIndex = 16, itemCount = pageSize, dragOffsetPx = -80f, thresholdPx = 46f))
    }
}
