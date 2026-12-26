package io.github.qilaiwing.eta.ui.components

import io.github.qilaiwing.eta.data.model.ReasoningEffort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 思考强度滑块纯映射回归：索引/浮点值/档位一一对应，避免 Compose 手势测试脆弱。 */
class AgentModelPickerReasoningMappingTest {
    private val options = listOf(
        ReasoningEffort.OFF,
        ReasoningEffort.DEFAULT,
        ReasoningEffort.LOW,
        ReasoningEffort.MEDIUM,
        ReasoningEffort.HIGH,
    )

    @Test
    fun sliderStepsAndRangeMatchOptionCount() {
        assertEquals(3, reasoningEffortSliderSteps(5))
        assertEquals(0, reasoningEffortSliderSteps(2))
        assertEquals(0, reasoningEffortSliderSteps(1))
        assertEquals(0, reasoningEffortSliderSteps(0))
        assertEquals(0f..4f, reasoningEffortSliderRange(5))
        assertEquals(0f..1f, reasoningEffortSliderRange(2))
        assertEquals(0f..1f, reasoningEffortSliderRange(1))
        assertEquals(0f..1f, reasoningEffortSliderRange(0))
    }

    @Test
    fun sliderIndexResolvesExactAndNearestOption() {
        options.forEachIndexed { index, effort ->
            assertEquals(index, reasoningEffortSliderIndex(options, effort))
        }
        val sparse = listOf(ReasoningEffort.OFF, ReasoningEffort.LOW, ReasoningEffort.HIGH)
        assertEquals(1, reasoningEffortSliderIndex(sparse, ReasoningEffort.MEDIUM))
        assertEquals(1, reasoningEffortSliderIndex(sparse, ReasoningEffort.MINIMAL))
        assertEquals(2, reasoningEffortSliderIndex(sparse, ReasoningEffort.XHIGH))
        assertEquals(2, reasoningEffortSliderIndex(sparse, ReasoningEffort.MAX))
        assertEquals(0, reasoningEffortSliderIndex(emptyList(), ReasoningEffort.HIGH))
    }

    @Test
    fun sliderValueQuantizesToNearestOptionIndexAndClamps() {
        assertEquals(0, reasoningEffortIndexAtSliderValue(0f, 5))
        assertEquals(2, reasoningEffortIndexAtSliderValue(2f, 5))
        assertEquals(3, reasoningEffortIndexAtSliderValue(2.6f, 5))
        assertEquals(2, reasoningEffortIndexAtSliderValue(2.4f, 5))
        assertEquals(4, reasoningEffortIndexAtSliderValue(99f, 5))
        assertEquals(0, reasoningEffortIndexAtSliderValue(-3f, 5))
        assertEquals(0, reasoningEffortIndexAtSliderValue(Float.NaN, 5))
        assertEquals(0, reasoningEffortIndexAtSliderValue(Float.POSITIVE_INFINITY, 5))
        assertEquals(0, reasoningEffortIndexAtSliderValue(2f, 1))
        assertEquals(0, reasoningEffortIndexAtSliderValue(2f, 0))
    }

    @Test
    fun sliderPositionMapsToExpectedReasoningEffort() {
        assertEquals(ReasoningEffort.OFF, reasoningEffortAtSliderValue(options, 0f))
        assertEquals(ReasoningEffort.DEFAULT, reasoningEffortAtSliderValue(options, 1f))
        assertEquals(ReasoningEffort.LOW, reasoningEffortAtSliderValue(options, 2f))
        assertEquals(ReasoningEffort.MEDIUM, reasoningEffortAtSliderValue(options, 2.7f))
        assertEquals(ReasoningEffort.HIGH, reasoningEffortAtSliderValue(options, 4f))
        assertEquals(ReasoningEffort.HIGH, reasoningEffortAtSliderValue(options, 42f))
        assertEquals(ReasoningEffort.OFF, reasoningEffortAtSliderValue(options, -1f))
        assertNull(reasoningEffortAtSliderValue(emptyList(), 1f))
    }

    @Test
    fun draggingAcrossStopsProducesUniqueExpectedEfforts() {
        val sparse = listOf(ReasoningEffort.OFF, ReasoningEffort.DEFAULT, ReasoningEffort.HIGH)
        val samples = listOf(0f, 0.4f, 1.2f, 1.4f, 1.8f, 2f, 2f)
        val emitted = buildList {
            var last: ReasoningEffort? = null
            samples.forEach { raw ->
                val next = reasoningEffortAtSliderValue(sparse, raw)!!
                if (next != last) {
                    add(next)
                    last = next
                }
            }
        }
        assertEquals(
            listOf(ReasoningEffort.OFF, ReasoningEffort.DEFAULT, ReasoningEffort.HIGH),
            emitted,
        )
    }
}
