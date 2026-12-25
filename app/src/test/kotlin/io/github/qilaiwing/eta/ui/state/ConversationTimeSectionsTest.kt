package io.github.qilaiwing.eta.ui.state

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationTimeSectionsTest {
    private val shanghai = TimeZone.getTimeZone("Asia/Shanghai")
    private val utc = TimeZone.getTimeZone("UTC")
    private val losAngeles = TimeZone.getTimeZone("America/Los_Angeles")

    @Test
    fun bucketForUsesLocalCalendarDayBoundaries() {
        val now = millis(2026, Calendar.JULY, 4, 19, 32, shanghai)

        assertEquals(
            ConversationTimeBucket.TODAY,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.JULY, 4, 0, 0, shanghai), now, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.TODAY,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.JULY, 4, 23, 59, shanghai), now, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.YESTERDAY,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.JULY, 3, 0, 0, shanghai), now, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.YESTERDAY,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.JULY, 3, 23, 59, shanghai), now, shanghai),
        )
        // 近 7 天 = 今天 + 前 6 个日历日；今天/昨天之外覆盖 2–6 天前。
        assertEquals(
            ConversationTimeBucket.LAST_7_DAYS,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.JULY, 2, 0, 0, shanghai), now, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.LAST_7_DAYS,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.JUNE, 28, 23, 59, shanghai), now, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.EARLIER,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.JUNE, 27, 23, 59, shanghai), now, shanghai),
        )
    }

    @Test
    fun bucketForHandlesYearAndMonthBoundaries() {
        val now = millis(2026, Calendar.JANUARY, 2, 10, 0, shanghai)

        assertEquals(
            ConversationTimeBucket.YESTERDAY,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.JANUARY, 1, 23, 0, shanghai), now, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.LAST_7_DAYS,
            ConversationTimeSections.bucketFor(millis(2025, Calendar.DECEMBER, 31, 23, 0, shanghai), now, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.LAST_7_DAYS,
            ConversationTimeSections.bucketFor(millis(2025, Calendar.DECEMBER, 27, 0, 0, shanghai), now, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.EARLIER,
            ConversationTimeSections.bucketFor(millis(2025, Calendar.DECEMBER, 26, 23, 59, shanghai), now, shanghai),
        )

        val newYear = millis(2026, Calendar.JANUARY, 1, 0, 5, shanghai)
        assertEquals(
            ConversationTimeBucket.TODAY,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.JANUARY, 1, 0, 0, shanghai), newYear, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.YESTERDAY,
            ConversationTimeSections.bucketFor(millis(2025, Calendar.DECEMBER, 31, 23, 59, shanghai), newYear, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.LAST_7_DAYS,
            ConversationTimeSections.bucketFor(millis(2025, Calendar.DECEMBER, 30, 0, 0, shanghai), newYear, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.LAST_7_DAYS,
            ConversationTimeSections.bucketFor(millis(2025, Calendar.DECEMBER, 26, 0, 0, shanghai), newYear, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.EARLIER,
            ConversationTimeSections.bucketFor(millis(2025, Calendar.DECEMBER, 25, 23, 59, shanghai), newYear, shanghai),
        )
    }

    @Test
    fun bucketForUsesInjectedTimeZone() {
        val now = millis(2026, Calendar.JULY, 5, 0, 30, utc)
        val timestamp = millis(2026, Calendar.JULY, 4, 23, 30, utc)

        // UTC 下跨日，上海时区仍是同一天。
        assertEquals(
            ConversationTimeBucket.YESTERDAY,
            ConversationTimeSections.bucketFor(timestamp, now, utc),
        )
        assertEquals(
            ConversationTimeBucket.TODAY,
            ConversationTimeSections.bucketFor(timestamp, now, shanghai),
        )
    }

    @Test
    fun bucketForHandlesDaylightSavingTransitions() {
        // 2026-03-08 美国太平洋时间进入夏令时。
        val springNow = millis(2026, Calendar.MARCH, 9, 0, 30, losAngeles)
        assertEquals(
            ConversationTimeBucket.YESTERDAY,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.MARCH, 8, 0, 30, losAngeles), springNow, losAngeles),
        )
        assertEquals(
            ConversationTimeBucket.LAST_7_DAYS,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.MARCH, 7, 23, 30, losAngeles), springNow, losAngeles),
        )
        assertEquals(
            ConversationTimeBucket.LAST_7_DAYS,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.MARCH, 3, 0, 0, losAngeles), springNow, losAngeles),
        )
        assertEquals(
            ConversationTimeBucket.EARLIER,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.MARCH, 2, 23, 59, losAngeles), springNow, losAngeles),
        )

        // 2026-11-01 美国太平洋时间退出夏令时。
        val fallNow = millis(2026, Calendar.NOVEMBER, 2, 0, 30, losAngeles)
        assertEquals(
            ConversationTimeBucket.YESTERDAY,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.NOVEMBER, 1, 0, 30, losAngeles), fallNow, losAngeles),
        )
        assertEquals(
            ConversationTimeBucket.LAST_7_DAYS,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.OCTOBER, 31, 23, 30, losAngeles), fallNow, losAngeles),
        )
        assertEquals(
            ConversationTimeBucket.LAST_7_DAYS,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.OCTOBER, 27, 0, 0, losAngeles), fallNow, losAngeles),
        )
        assertEquals(
            ConversationTimeBucket.EARLIER,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.OCTOBER, 26, 23, 59, losAngeles), fallNow, losAngeles),
        )
    }

    @Test
    fun futureTimestampsBelongToToday() {
        val now = millis(2026, Calendar.JULY, 4, 12, 0, shanghai)

        assertEquals(
            ConversationTimeBucket.TODAY,
            ConversationTimeSections.bucketFor(now + 60_000L, now, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.TODAY,
            ConversationTimeSections.bucketFor(millis(2026, Calendar.JULY, 5, 0, 0, shanghai), now, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.TODAY,
            ConversationTimeSections.bucketFor(millis(2030, Calendar.JANUARY, 1, 0, 0, shanghai), now, shanghai),
        )
    }

    @Test
    fun zeroAndInvalidTimestampsBelongToEarlier() {
        val now = millis(2026, Calendar.JULY, 4, 12, 0, shanghai)

        assertEquals(
            ConversationTimeBucket.EARLIER,
            ConversationTimeSections.bucketFor(0L, now, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.EARLIER,
            ConversationTimeSections.bucketFor(-1L, now, shanghai),
        )
        assertEquals(
            ConversationTimeBucket.EARLIER,
            ConversationTimeSections.bucketFor(Long.MIN_VALUE, now, shanghai),
        )
    }

    @Test
    fun partitionKeepsBucketOrderUpdatedAtDescendingAndOmitsEmptyBuckets() {
        val now = millis(2026, Calendar.JULY, 4, 12, 0, shanghai)
        val hourMillis = 60L * 60L * 1000L
        val items = listOf(
            Item("earlier-old", millis(2026, Calendar.JUNE, 1, 8, 0, shanghai)),
            Item("today-old", now - 2 * hourMillis),
            Item("yesterday-2", millis(2026, Calendar.JULY, 3, 8, 0, shanghai)),
            Item("last7-a", millis(2026, Calendar.JUNE, 30, 8, 0, shanghai)),
            Item("today-new", now - hourMillis),
            Item("earlier-invalid", 0L),
            Item("last7-b", millis(2026, Calendar.JULY, 2, 10, 0, shanghai)),
            Item("yesterday-1", millis(2026, Calendar.JULY, 3, 23, 0, shanghai)),
            Item("earlier-7d", millis(2026, Calendar.JUNE, 27, 12, 0, shanghai)),
            Item("today-future", now + hourMillis),
        )

        val sections = ConversationTimeSections.partition(
            items = items,
            updatedAtMillis = Item::updatedAt,
            nowMillis = now,
            timeZone = shanghai,
        )

        assertEquals(
            listOf(
                ConversationTimeBucket.TODAY,
                ConversationTimeBucket.YESTERDAY,
                ConversationTimeBucket.LAST_7_DAYS,
                ConversationTimeBucket.EARLIER,
            ),
            sections.map { it.bucket },
        )
        assertEquals(
            listOf("today-future", "today-new", "today-old"),
            sections[0].conversations.map { it.id },
        )
        assertEquals(
            listOf("yesterday-1", "yesterday-2"),
            sections[1].conversations.map { it.id },
        )
        assertEquals(
            listOf("last7-b", "last7-a"),
            sections[2].conversations.map { it.id },
        )
        assertEquals(
            listOf("earlier-7d", "earlier-old", "earlier-invalid"),
            sections[3].conversations.map { it.id },
        )
    }

    @Test
    fun partitionOmitsEmptyBucketsAndHandlesEmptyInput() {
        val now = millis(2026, Calendar.JULY, 4, 12, 0, shanghai)
        val items = listOf(
            Item("today", millis(2026, Calendar.JULY, 4, 9, 0, shanghai)),
            Item("earlier", millis(2026, Calendar.JUNE, 1, 9, 0, shanghai)),
        )

        val sections = ConversationTimeSections.partition(
            items = items,
            updatedAtMillis = Item::updatedAt,
            nowMillis = now,
            timeZone = shanghai,
        )

        assertEquals(
            listOf(ConversationTimeBucket.TODAY, ConversationTimeBucket.EARLIER),
            sections.map { it.bucket },
        )
        assertTrue(
            ConversationTimeSections.partition(
                items = emptyList<Item>(),
                updatedAtMillis = Item::updatedAt,
                nowMillis = now,
                timeZone = shanghai,
            ).isEmpty(),
        )
    }

    private data class Item(val id: String, val updatedAt: Long)

    private fun millis(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        zone: TimeZone,
    ): Long = Calendar.getInstance(zone).apply {
        clear()
        set(year, month, day, hour, minute, 0)
    }.timeInMillis
}
