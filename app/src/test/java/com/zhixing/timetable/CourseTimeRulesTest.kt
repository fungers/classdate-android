package com.zhixing.timetable

import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.notification.ReminderTiming
import com.zhixing.timetable.util.CourseTimeRules
import com.zhixing.timetable.util.SectionTimes
import com.zhixing.timetable.widget.WidgetSupport
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class CourseTimeRulesTest {
    private fun course(start: String = "", end: String = "") = CourseEntity(
        id = 99, name = "自习", teacher = "", room = "", campus = "", dayOfWeek = 2,
        startSection = 3, endSection = 4, weeksRaw = "9周", weeks = "9", colorKey = "自习",
        isLocal = true, customStartTime = start, customEndTime = end
    )

    @Test fun defaultsToViewedWeekIncludingFutureWeek() {
        assertEquals("9周", CourseTimeRules.defaultWeeks(9))
        assertEquals("18周", CourseTimeRules.defaultWeeks(18))
        assertEquals("1周", CourseTimeRules.defaultWeeks(0))
    }

    @Test fun emptyTimeFollowsSchoolSchedule() {
        assertTrue(CourseTimeRules.validCustomRange("", ""))
        assertNull(CourseTimeRules.customRange("", ""))
        assertEquals(2, ReminderTiming.sectionCourses(listOf(course()), 11).size)
    }

    @Test fun validatesCustomTimeWithoutChangingSchoolSchedule() {
        assertTrue(CourseTimeRules.validCustomRange("09:15", "10:45"))
        assertEquals("09:40", SectionTimes.DEFAULT[2].start)
        assertEquals("11:10", SectionTimes.DEFAULT[3].end)
    }

    @Test fun rejectsMissingInvalidOrReversedTimes() {
        for ((start, end) in listOf("09:15" to "", "" to "10:45", "25:00" to "26:00",
            "09:60" to "10:45", "10:45" to "09:15", "09:15" to "09:15")) {
            assertFalse("$start-$end", CourseTimeRules.validCustomRange(start, end))
        }
    }

    @Test fun customLessonIsOneReminderWindowWithoutArtificialBreak() {
        val lesson = course("09:15", "10:45")
        assertEquals(listOf(lesson), ReminderTiming.sectionCourses(listOf(lesson), 11))
        val date = LocalDate.of(2026, 11, 24)
        val zone = ZoneId.of("Asia/Shanghai")
        val window = ReminderTiming.courseWindow(date, lesson, SectionTimes.DEFAULT, zone)!!
        assertEquals(date.atTime(9, 15).atZone(zone).toInstant().toEpochMilli(), window.first)
        assertEquals(90 * 60_000L, window.second - window.first)
    }

    @Test fun ordinaryCourseRetainsOriginalReminderTimes() {
        val date = LocalDate.of(2026, 11, 24)
        assertEquals(ReminderTiming.courseWindow(date, 3, 4, SectionTimes.DEFAULT),
            ReminderTiming.courseWindow(date, course(), SectionTimes.DEFAULT))
    }

    @Test fun widgetUsesSameCustomTimesAsReminder() {
        assertEquals("09:15 - 10:45", WidgetSupport.timeRange(course("09:15", "10:45"), SectionTimes.DEFAULT))
        assertEquals("09:40 - 11:10", WidgetSupport.timeRange(course(), SectionTimes.DEFAULT))
    }

    @Test fun customTimeDoesNotModifyOtherCourses() {
        val ordinary = course()
        val custom = ordinary.copy(id = 100, customStartTime = "09:15", customEndTime = "10:45")
        assertEquals("", ordinary.customStartTime)
        assertEquals(3, ReminderTiming.sectionCourses(listOf(ordinary, custom), 11).size)
    }
}
