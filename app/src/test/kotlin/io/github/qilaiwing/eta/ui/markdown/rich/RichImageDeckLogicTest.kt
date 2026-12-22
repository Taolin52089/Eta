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
}
