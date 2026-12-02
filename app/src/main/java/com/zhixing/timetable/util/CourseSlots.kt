package com.zhixing.timetable.util

import com.zhixing.timetable.vm.CourseItem

/**
 * 同一时段只画一张主卡，避免并排挤压；
 * 当同簇里还有其他「本周也要上」的课程或日程时，记录到 [conflicts] 里，
 * 让卡片角标和课程详情页可以提示并切换查看。
 */
data class CourseSlot(
    val primary: CourseItem,
    val conflicts: List<CourseItem> = emptyList()
) {
    val allCourses: List<CourseItem> get() = listOf(primary) + conflicts
}

internal object CourseSlots {

    fun build(dayCourses: List<CourseItem>, week: Int, showOtherWeek: Boolean): List<CourseSlot> {
        val candidates = if (showOtherWeek) dayCourses else dayCourses.filter { week in it.weeks }
        if (candidates.isEmpty()) return emptyList()
        val sorted = candidates.sortedBy { it.startSection }
        val slots = mutableListOf<CourseSlot>()
        var cluster = mutableListOf(sorted.first())
        var groupEnd = sorted.first().endSection

        fun flush() {
            val best = cluster.reduce { acc, item -> preferredCourse(acc, item, week) }
            val currentWeekConflicts = if (week in best.weeks) {
                cluster.filter { it.id != best.id && week in it.weeks }
                    .sortedWith(compareBy<CourseItem> { it.startSection }.thenBy { it.name })
            } else {
                emptyList()
            }
            slots += CourseSlot(primary = best, conflicts = currentWeekConflicts)
        }

        for (course in sorted.drop(1)) {
            if (course.startSection <= groupEnd) {
                groupEnd = maxOf(groupEnd, course.endSection)
                cluster.add(course)
            } else {
                flush()
                cluster = mutableListOf(course)
                groupEnd = course.endSection
            }
        }
        flush()
        return slots
    }

    /** a、b 谁更该露脸：本周优先 → 之后最近周 → 之前最近周 → 节次更长 → 课程名稳定兜底 */
    fun preferredCourse(a: CourseItem, b: CourseItem, week: Int): CourseItem {
        val aInWeek = a.weeks.contains(week)
        val bInWeek = b.weeks.contains(week)
        if (aInWeek != bInWeek) return if (aInWeek) a else b
        val aNext = a.weeks.filter { it > week }.minOrNull() ?: Int.MAX_VALUE
        val bNext = b.weeks.filter { it > week }.minOrNull() ?: Int.MAX_VALUE
        if (aNext != bNext) return if (aNext < bNext) a else b
        val aPrev = a.weeks.filter { it < week }.maxOrNull() ?: Int.MIN_VALUE
        val bPrev = b.weeks.filter { it < week }.maxOrNull() ?: Int.MIN_VALUE
        if (aPrev != bPrev) return if (aPrev > bPrev) a else b
        val aSpan = a.endSection - a.startSection
        val bSpan = b.endSection - b.startSection
        if (aSpan != bSpan) return if (aSpan >= bSpan) a else b
        return if (a.name <= b.name) a else b
    }
}
