package io.github.qilaiwing.eta.ui.state

import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.TimeZone

/** 侧栏「历史对话」按本地日历日划分的时间分区，顺序即展示顺序。 */
internal enum class ConversationTimeBucket(
    val storageKey: String,
) {
    TODAY("today"),
    YESTERDAY("yesterday"),
    LAST_7_DAYS("last_7_days"),
    EARLIER("earlier"),
}

internal data class ConversationTimeSection<T>(
    val bucket: ConversationTimeBucket,
    val conversations: List<T>,
)

/**
 * 纯逻辑时间分区器：口径与 [ConversationTimeLabels] 对齐。
 *
 * - 今天：本地日历日与当前相同（含未来时间戳）；
 * - 昨天：当前日历日前 1 天；
 * - 近 7 天：今天 + 前 6 个日历日，即今天/昨天之外距当前 2–6 天的本地日历日；
 * - 更早：距当前 7 天及以上的日历日，以及 0 / 负数等异常时间戳。
 *
 * 桶内保持 `updatedAt` 倒序，空桶不返回；所有计算显式使用注入的 now 与时区，避免依赖系统时区。
 */
internal object ConversationTimeSections {
    fun bucketFor(
        timestampMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): ConversationTimeBucket {
        if (timestampMillis <= 0L) return ConversationTimeBucket.EARLIER
        val zoneId = timeZone.toZoneId()
        val nowDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val targetDate = Instant.ofEpochMilli(timestampMillis).atZone(zoneId).toLocalDate()
        return bucketForDates(targetDate, nowDate)
    }

    fun <T> partition(
        items: List<T>,
        updatedAtMillis: (T) -> Long,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault(),
    ): List<ConversationTimeSection<T>> {
        if (items.isEmpty()) return emptyList()
        val zoneId = timeZone.toZoneId()
        val nowDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val grouped = LinkedHashMap<ConversationTimeBucket, MutableList<T>>()
        items
            .sortedByDescending(updatedAtMillis)
            .forEach { item ->
                val timestamp = updatedAtMillis(item)
                val bucket = if (timestamp <= 0L) {
                    ConversationTimeBucket.EARLIER
                } else {
                    val targetDate = Instant.ofEpochMilli(timestamp).atZone(zoneId).toLocalDate()
                    bucketForDates(targetDate, nowDate)
                }
                grouped.getOrPut(bucket) { mutableListOf() }.add(item)
            }
        return ConversationTimeBucket.entries.mapNotNull { bucket ->
            grouped[bucket]?.takeIf { it.isNotEmpty() }?.let { conversations ->
                ConversationTimeSection(bucket = bucket, conversations = conversations)
            }
        }
    }

    private fun bucketForDates(targetDate: LocalDate, nowDate: LocalDate): ConversationTimeBucket {
        val dayDelta = ChronoUnit.DAYS.between(targetDate, nowDate)
        return when {
            dayDelta <= 0L -> ConversationTimeBucket.TODAY
            dayDelta == 1L -> ConversationTimeBucket.YESTERDAY
            dayDelta in 2L..6L -> ConversationTimeBucket.LAST_7_DAYS
            else -> ConversationTimeBucket.EARLIER
        }
    }
}
