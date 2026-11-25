package com.zhixing.timetable.sync

import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.util.WeekUtils

/** 按实际课次比较，不依赖每次同步都会重新生成的数据库主键。 */
object TimetableChanges {
    enum class Kind { MOVED, ROOM, REMOVED, ADDED }
    data class Lesson(val name: String, val teacher: String, val week: Int, val day: Int,
        val start: Int, val end: Int, val room: String, val campus: String) {
        fun timeLabel() = "第${week}周${WeekUtils.weekdayFull(day)} ${start}—${end}节"
        fun placeLabel() = listOf(campus, room).filter { it.isNotBlank() }.distinct().joinToString(" ").ifBlank { "教室待定" }
    }
    data class Change(val kind: Kind, val before: Lesson?, val after: Lesson?) {
        fun description(): String {
            val name = (after ?: before)!!.name
            return when (kind) {
                Kind.MOVED -> "调课 · $name：${before!!.timeLabel()} → ${after!!.timeLabel()}，${after.placeLabel()}"
                Kind.ROOM -> "教室变更 · $name：${after!!.timeLabel()}，${before!!.placeLabel()} → ${after.placeLabel()}"
                Kind.REMOVED -> "停课或移除 · $name：${before!!.timeLabel()}，${before.placeLabel()}"
                Kind.ADDED -> "新增课次 · $name：${after!!.timeLabel()}，${after.placeLabel()}"
            }
        }
    }

    private fun expand(rows: List<CourseEntity>, owner: String): Set<Lesson> = rows
        .filter { it.ownerId == owner && !it.isLocal && !it.isEvent }
        .flatMap { row ->
            WeekUtils.csvToWeeks(row.weeks).ifEmpty { WeekUtils.parseWeeks(row.weeksRaw) }
                .filter { it > 0 }.map { week ->
                    Lesson(row.name.trim(), row.teacher.trim(), week, row.dayOfWeek,
                        row.startSection, row.endSection, row.room.trim(), row.campus.trim())
                }
        }.toSet()

    fun detect(old: List<CourseEntity>, fresh: List<CourseEntity>, owner: String): List<Change> {
        val previous = expand(old, owner)
        if (previous.isEmpty()) return emptyList()
        val next = expand(fresh, owner)
        val removed = (previous - next).toMutableList()
        val added = (next - previous).toMutableList()
        val changes = mutableListOf<Change>()
        // 只配对双方唯一的候选，避免同名多课次被随意配成调课。
        fun match(kind: Kind, predicate: (Lesson, Lesson) -> Boolean) {
            for (before in removed.toList()) {
                val candidates = added.filter { predicate(before, it) }
                val after = candidates.singleOrNull() ?: continue
                if (removed.count { predicate(it, after) } != 1) continue
                removed.remove(before)
                added.remove(after)
                changes += Change(kind, before, after)
            }
        }
        fun sameCourse(a: Lesson, b: Lesson) = a.name == b.name && a.teacher == b.teacher
        match(Kind.ROOM) { a, b -> sameCourse(a, b) && a.week == b.week && a.day == b.day && a.start == b.start && a.end == b.end }
        match(Kind.MOVED) { a, b -> sameCourse(a, b) && a.week == b.week }
        match(Kind.MOVED) { a, b -> sameCourse(a, b) && a.day == b.day && a.start == b.start && a.end == b.end }
        match(Kind.MOVED) { a, b -> sameCourse(a, b) }
        changes += removed.map { Change(Kind.REMOVED, it, null) }
        changes += added.map { Change(Kind.ADDED, null, it) }
        return changes.sortedWith(compareBy({ (it.after ?: it.before)!!.week },
            { (it.after ?: it.before)!!.day }, { (it.after ?: it.before)!!.start }, { it.kind.ordinal }))
    }
}
