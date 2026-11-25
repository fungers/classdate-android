package com.zhixing.timetable

import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.sync.TimetableChanges
import com.zhixing.timetable.sync.TimetableChanges.Kind
import org.junit.Assert.*
import org.junit.Test

class TimetableChangesTest {
    private val course = CourseEntity(ownerId = "a", name = "高等数学", teacher = "张老师",
        room = "101", campus = "主校区", dayOfWeek = 1, startSection = 1, endSection = 2,
        weeksRaw = "1-3周", weeks = "1,2,3", colorKey = "数学")
    private fun diff(old: List<CourseEntity>, fresh: List<CourseEntity>) = TimetableChanges.detect(old, fresh, "a")

    @Test fun unchangedAndReorderedSplitRowsDoNotNotify() {
        val fresh = listOf(course.copy(id = 98, weeks = "3,2"), course.copy(id = 99, weeks = "1"))
        assertTrue(diff(listOf(course), fresh).isEmpty())
        assertTrue(diff(listOf(course), listOf(course.copy(weeksRaw = "第1—3周"))).isEmpty())
    }
    @Test fun roomAndCampusChangesAreDetectedPerOccurrence() {
        val result = diff(listOf(course), listOf(course.copy(room = "202", campus = "新校区")))
        assertEquals(3, result.size)
        assertTrue(result.all { it.kind == Kind.ROOM })
        assertTrue(result.first().description().contains("101 → 新校区 202"))
    }
    @Test fun oneWeekMovedDoesNotMarkWholeCourseCancelled() {
        val result = diff(listOf(course), listOf(course.copy(weeks = "1,3"),
            course.copy(weeks = "2", dayOfWeek = 4, startSection = 5, endSection = 6, room = "303")))
        assertEquals(1, result.size)
        assertEquals(Kind.MOVED, result.single().kind)
        assertEquals(2, result.single().before!!.week)
        assertEquals(4, result.single().after!!.day)
        assertTrue(result.single().description().contains("303"))
    }
    @Test fun rescheduledToAnotherWeekIsMoved() {
        val result = diff(listOf(course.copy(weeks = "1")), listOf(course.copy(weeks = "2")))
        assertEquals(Kind.MOVED, result.single().kind)
    }
    @Test fun removedWeekAndNewCourseAreReported() {
        val result = diff(listOf(course), listOf(course.copy(weeks = "1,3"),
            course.copy(name = "大学英语", weeks = "2")))
        assertEquals(1, result.count { it.kind == Kind.REMOVED })
        assertEquals(1, result.count { it.kind == Kind.ADDED })
        assertEquals(2, result.first().before!!.week)
    }
    @Test fun initialSyncAndLocalOnlyBaselineAreSilent() {
        assertTrue(diff(emptyList(), listOf(course)).isEmpty())
        assertTrue(diff(listOf(course.copy(isLocal = true)), listOf(course)).isEmpty())
    }
    @Test fun manualEventsOtherAccountsAndDuplicateRowsAreIgnored() {
        val extras = listOf(course.copy(isLocal = true), course.copy(isEvent = true), course.copy(ownerId = "b"))
        assertTrue(diff(listOf(course) + extras, listOf(course, course)).isEmpty())
    }
    @Test fun ambiguousMovesDoNotInventPairings() {
        val old = listOf(course.copy(weeks = "1"), course.copy(weeks = "1", dayOfWeek = 2))
        val fresh = listOf(course.copy(weeks = "1", dayOfWeek = 3), course.copy(weeks = "1", dayOfWeek = 4))
        val result = diff(old, fresh)
        assertEquals(0, result.count { it.kind == Kind.MOVED })
        assertEquals(2, result.count { it.kind == Kind.REMOVED })
        assertEquals(2, result.count { it.kind == Kind.ADDED })
    }
}
