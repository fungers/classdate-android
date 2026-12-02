package com.zhixing.timetable.notification

import com.zhixing.timetable.util.SectionTime
import com.zhixing.timetable.data.CourseEntity
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** 提醒的时间规则，供服务、闹钟与恢复会话共用。 */
object ReminderTiming {
    const val LEAD_MINUTES = 20
    const val PRE_MS = LEAD_MINUTES * 60_000L
    const val GRACE_MS = 2 * 60_000L

    fun preMs(leadMinutes: Int = LEAD_MINUTES): Long =
        leadMinutes.coerceIn(5, 60) * 60_000L

    fun offsetMinutes(leadMinutes: Int = LEAD_MINUTES): List<Int> =
        listOf(leadMinutes.coerceIn(5, 60), 5, 1, 0).distinct().sortedDescending()

    /** 只拆提醒，不改变课表卡片：连堂课每个节次各自上下课。 */
    fun sectionCourses(courses: List<CourseEntity>, sectionCount: Int): List<CourseEntity> =
        courses.flatMap { course ->
            if (course.startSection < 1 || course.endSection < course.startSection ||
                course.endSection > sectionCount) emptyList()
            else if (course.isEvent || course.customStartTime.isNotBlank() && course.customEndTime.isNotBlank()) listOf(course)
            else (course.startSection..course.endSection).map { section ->
                course.copy(startSection = section, endSection = section)
            }
        }.sortedBy { it.startSection }

    fun breakStart(previousEnd: Long?, nextStart: Long, leadMinutes: Int = LEAD_MINUTES): Long =
        previousEnd?.takeIf { nextStart - it in 0..preMs(leadMinutes) } ?: 0L

    /** 连堂课从首节开始，一直算到末节结束；支持跨午夜。 */
    fun courseWindow(
        date: LocalDate,
        startSection: Int,
        endSection: Int,
        times: List<SectionTime>,
        zone: ZoneId = ZoneId.systemDefault()
    ): Pair<Long, Long>? {
        val first = times.getOrNull(startSection - 1) ?: return null
        val last = times.getOrNull(endSection - 1) ?: return null
        if (endSection < startSection) return null
        val start = runCatching { LocalTime.parse(first.start) }.getOrNull() ?: return null
        val end = runCatching { LocalTime.parse(last.end) }.getOrNull() ?: return null
        val endDate = if (end <= start) date.plusDays(1) else date
        return date.atTime(start).atZone(zone).toInstant().toEpochMilli() to
            endDate.atTime(end).atZone(zone).toInstant().toEpochMilli()
    }

    /** 自定义课程按整段时间提醒，普通课程仍按学校节次拆分。 */
    fun courseWindow(date: LocalDate, course: CourseEntity, times: List<SectionTime>,
        zone: ZoneId = ZoneId.systemDefault()): Pair<Long, Long>? {
        val custom = com.zhixing.timetable.util.CourseTimeRules.customRange(course.customStartTime, course.customEndTime)
        if (custom != null) {
            return date.atTime(custom.first).atZone(zone).toInstant().toEpochMilli() to
                date.atTime(custom.second).atZone(zone).toInstant().toEpochMilli()
        }
        return courseWindow(date, course.startSection, course.endSection, times, zone)
    }

    /** 向上取整分钟数变小的边界，稍后 100ms 刷新，避免边界前仍读到旧数字。 */
    fun nextRefreshAt(start: Long, end: Long, now: Long): Long {
        if (now >= end) return end + GRACE_MS
        val anchor = if (now < start) start else end
        val remaining = anchor - now
        val toBoundary = (remaining - 1L) % 60_000L + 1L
        return now + toBoundary + 100L
    }
}
