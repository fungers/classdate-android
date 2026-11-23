package com.zhixing.timetable.util

import java.time.LocalTime

/** 手动课程的独立时间，空值保留跟随学校作息的语义。 */
object CourseTimeRules {
    fun defaultWeeks(viewedWeek: Int): String = "${viewedWeek.coerceAtLeast(1)}周"

    fun customRange(start: String, end: String): Pair<LocalTime, LocalTime>? {
        if (!SectionTimes.isValid(start) || !SectionTimes.isValid(end)) return null
        val first = parse(start) ?: return null
        val last = parse(end) ?: return null
        return if (last > first) first to last else null
    }

    fun validCustomRange(start: String, end: String): Boolean =
        (start.isBlank() && end.isBlank()) || customRange(start, end) != null

    private fun parse(value: String): LocalTime? = runCatching {
        val parts = value.trim().split(":")
        LocalTime.of(parts[0].toInt(), parts[1].toInt())
    }.getOrNull()
}
