package com.zhixing.timetable

import com.zhixing.timetable.notification.ReminderSession
import com.zhixing.timetable.notification.ReminderTiming
import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.util.SectionTime
import com.zhixing.timetable.util.SectionTimes
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ReminderTimingTest {
    private val date = LocalDate.of(2026, 11, 20)
    private val zone = ZoneId.of("Asia/Shanghai")
    private fun at(hour: Int, minute: Int) = date.atTime(hour, minute)
        .atZone(zone).toInstant().toEpochMilli()

    @Test fun consecutiveSectionsEndAtLastSection() {
        val window = ReminderTiming.courseWindow(date, 3, 5, SectionTimes.DEFAULT, zone)!!
        assertEquals(at(9, 40), window.first)
        assertEquals(at(12, 0), window.second)
    }

    @Test fun singleSectionUsesItsOwnEnd() {
        assertEquals(at(10, 20),
            ReminderTiming.courseWindow(date, 3, 3, SectionTimes.DEFAULT, zone)!!.second)
    }

    @Test fun customScheduleCanCrossMidnight() {
        val window = ReminderTiming.courseWindow(date, 1, 2,
            listOf(SectionTime("23:00", "23:40"), SectionTime("23:50", "00:30")), zone)!!
        assertEquals(at(0, 30) + 86_400_000L, window.second)
    }

    @Test fun invalidSectionDoesNotSchedule() {
        assertNull(ReminderTiming.courseWindow(date, 0, 2, SectionTimes.DEFAULT, zone))
        assertNull(ReminderTiming.courseWindow(date, 5, 3, SectionTimes.DEFAULT, zone))
        assertNull(ReminderTiming.courseWindow(date, 3, 12, SectionTimes.DEFAULT, zone))
    }

    @Test fun sessionOnlyStartsTwentyMinutesBeforeClass() {
        val session = ReminderSession(1, "测试课程", "2教105", at(10, 0), at(10, 40))
        assertFalse(session.activeAt(at(9, 30)))
        assertFalse(session.activeAt(at(9, 40) - 1))
        assertTrue(session.activeAt(at(9, 40)))
        assertTrue(session.activeAt(at(10, 41)))
        assertFalse(session.activeAt(at(10, 42)))
    }

    @Test fun refreshRunsAfterMinuteChanges() {
        val start = at(10, 0)
        val end = at(10, 40)
        assertEquals(at(9, 51) + 100, ReminderTiming.nextRefreshAt(start, end, at(9, 50)))
        assertEquals(start + 100, ReminderTiming.nextRefreshAt(start, end, start - 2_000))
        assertEquals(at(10, 1) + 100, ReminderTiming.nextRefreshAt(start, end, start))
        assertEquals(end + 100, ReminderTiming.nextRefreshAt(start, end, end - 1))
    }

    @Test fun refreshFollowsActualAnchorIncludingSeconds() {
        val start = at(10, 0) + 30_000
        val end = at(10, 40) + 30_000
        assertEquals(at(10, 1) + 30_100,
            ReminderTiming.nextRefreshAt(start, end, at(10, 0) + 50_000))
    }

    @Test fun endedSessionWaitsForCleanupInsteadOfCountingZero() {
        val end = at(10, 40)
        assertEquals(at(10, 42), ReminderTiming.nextRefreshAt(at(10, 0), end, end))
    }

    private fun course(start: Int, end: Int) = CourseEntity(
        name = "测试课程", teacher = "老师", room = "2教105", campus = "罗文",
        dayOfWeek = 5, startSection = start, endSection = end,
        weeksRaw = "1-20周", weeks = "1,2", colorKey = "测试课程"
    )

    @Test fun consecutiveClassUsesFortyMinuteLessonsAndTenMinuteBreak() {
        val sections = ReminderTiming.sectionCourses(listOf(course(3, 4)), SectionTimes.DEFAULT.size)
        assertEquals(listOf(3, 4), sections.map { it.startSection })
        val windows = sections.map {
            ReminderTiming.courseWindow(date, it.startSection, it.endSection, SectionTimes.DEFAULT, zone)!!
        }
        assertEquals(40 * 60_000L, windows[0].second - windows[0].first)
        assertEquals(10 * 60_000L, windows[1].first - windows[0].second)
        assertEquals(40 * 60_000L, windows[1].second - windows[1].first)
        val session = ReminderSession(2, "测试课程", "2教105", windows[1].first,
            windows[1].second, ReminderTiming.breakStart(windows[0].second, windows[1].first))
        assertFalse(session.onBreakAt(at(10, 20) - 1))
        assertTrue(session.onBreakAt(at(10, 20)))
        assertTrue(session.onBreakAt(at(10, 30) - 1))
        assertFalse(session.onBreakAt(at(10, 30)))
        assertEquals(at(10, 30) + 100,
            ReminderTiming.nextRefreshAt(session.startMillis, session.endSafe, at(10, 29)))
    }

    @Test fun lunchBreakDoesNotStayInShortBreakState() {
        assertEquals(0L, ReminderTiming.breakStart(at(12, 0), at(14, 30)))
        assertEquals(0L, ReminderTiming.breakStart(null, at(10, 30)))
        assertEquals(0L, ReminderTiming.breakStart(at(11, 0), at(10, 30)))
    }

    @Test fun splittingDoesNotChangeTimetableOrAcceptInvalidSections() {
        val original = course(3, 5)
        assertEquals(3, ReminderTiming.sectionCourses(listOf(original), 11).size)
        assertEquals(5, original.endSection)
        assertTrue(ReminderTiming.sectionCourses(listOf(course(0, 2), course(3, 12)), 11).isEmpty())
    }
}
