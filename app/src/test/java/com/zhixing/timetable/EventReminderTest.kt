package com.zhixing.timetable

import com.zhixing.timetable.notification.*
import com.zhixing.timetable.data.CourseEntity
import org.junit.Assert.*
import org.junit.Test

class EventReminderTest {
    private val m = 60_000L
    private val course = ReminderSession(1, "数学", "(东区)2栋105", 30 * m, 70 * m)
    private val event = course.copy(id = 2, courseName = "提交作业", isEvent = true)

    @Test
    fun courseBeforeStartUsesStableText() {
        val display = ReminderPresentation.describe(course, 10 * m)
        assertEquals("数学", display.title)
        assertEquals("2栋105", display.text)
        assertEquals("即将上课", display.subLine)
        assertEquals("2栋105", display.shortText)
    }

    @Test
    fun courseDuringAndAfterUseStableText() {
        assertEquals("即将上课", ReminderPresentation.describe(course, 29 * m).subLine)
        assertEquals("上课中", ReminderPresentation.describe(course, 30 * m).shortText)
        assertEquals("已下课", ReminderPresentation.describe(course, 70 * m).subLine)
    }

    @Test
    fun courseBreakUsesStableText() {
        val session = course.copy(breakStartMillis = 20 * m)
        assertEquals("课间休息", ReminderPresentation.describe(session, 25 * m).subLine)
        assertEquals("课间休息", ReminderPresentation.describe(session, 25 * m).shortText)
    }

    @Test
    fun eventBeforeDuringAfterUsesEventLanguage() {
        assertEquals("待开始", ReminderPresentation.describe(event, 10 * m).shortText)
        assertEquals("日程即将开始", ReminderPresentation.describe(event, 29 * m).subLine)
        assertEquals("日程进行中", ReminderPresentation.describe(event, 30 * m).subLine)
        assertEquals("已结束", ReminderPresentation.describe(event, 70 * m).shortText)
    }

    @Test
    fun eventPreservesFullLocationAndNeverHasClassBreak() {
        val session = event.copy(breakStartMillis = 20 * m)
        assertFalse(session.onBreakAt(25 * m))
        assertEquals("(东区)2栋105", ReminderPresentation.describe(session, 25 * m).text)
        assertEquals("日程地点", ReminderPresentation.describe(session.copy(room = ""), 25 * m).text)
    }

    @Test
    fun eventDoesNotSplitIntoLessons() {
        val item = CourseEntity(
            name = "日程",
            teacher = "",
            room = "",
            campus = "",
            dayOfWeek = 1,
            startSection = 1,
            endSection = 2,
            weeksRaw = "1周",
            weeks = "1",
            colorKey = "",
            isLocal = true,
            isEvent = true
        )
        assertEquals(listOf(item), ReminderTiming.sectionCourses(listOf(item), 11))
        assertEquals(2, ReminderTiming.sectionCourses(listOf(item.copy(isEvent = false)), 11).size)
    }

    @Test
    fun eventCannotReplaceActiveOrUpcomingCourse() {
        val activeEvent = event.copy(startMillis = 0, endMillis = 100 * m)
        assertEquals(course, ReminderRecoveryPolicy.selectSession(listOf(activeEvent, course), 35 * m))
        assertEquals(course, ReminderRecoveryPolicy.selectSession(listOf(activeEvent, course), 15 * m))
    }

    @Test
    fun eventSelectedWhenNoCourseWindowAndExpiresNormally() {
        assertEquals(
            event,
            ReminderRecoveryPolicy.selectSession(
                listOf(event, course.copy(startMillis = 150 * m, endMillis = 190 * m)),
                35 * m
            )
        )
        assertNull(ReminderRecoveryPolicy.selectSession(listOf(event), 72 * m))
        assertFalse(course.isEvent)
    }

    @Test
    fun eventTypeSurvivesProcessRecovery() {
        assertEquals(event, ReminderSessionCodec.decode(ReminderSessionCodec.encode(event)))
    }

    @Test
    fun oldSessionDefaultsToCourse() {
        val old = """{"id":1,"course":"数学","room":"","startMillis":1800000,"endMillis":4200000}"""
        assertFalse(ReminderSessionCodec.decode(old)!!.isEvent)
        assertNull(ReminderSessionCodec.decode("broken"))
    }
}
