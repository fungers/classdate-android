package com.zhixing.timetable

import com.zhixing.timetable.notification.*
import com.zhixing.timetable.data.CourseEntity
import org.junit.Assert.*
import org.junit.Test

class EventReminderTest {
    private val m = 60_000L
    private val course = ReminderSession(1, "数学", "(罗文)2教105", 30*m, 70*m)
    private val event = course.copy(id = 2, courseName = "提交作业", isEvent = true)

    @Test fun courseBeforeStartStaysUnchanged() {
        val d = ReminderPresentation.describe(course, 10*m)
        assertEquals("数学", d.title)
        assertEquals("2教105", d.text)
        assertEquals("20分上课", d.subLine)
        assertEquals("2教105", d.shortText)
    }
    @Test fun courseDuringAndAfterStayUnchanged() {
        assertEquals("马上上课", ReminderPresentation.describe(course, 29*m).subLine)
        assertEquals("40分下课", ReminderPresentation.describe(course, 30*m).shortText)
        assertEquals("已下课", ReminderPresentation.describe(course, 70*m).subLine)
    }
    @Test fun courseBreakStaysUnchanged() {
        val s = course.copy(breakStartMillis = 20*m)
        assertEquals("课间休息 · 5分后上课", ReminderPresentation.describe(s, 25*m).subLine)
        assertEquals("课间休息", ReminderPresentation.describe(s, 25*m).shortText)
    }
    @Test fun eventBeforeDuringAfterUsesEventLanguage() {
        assertEquals("20分后开始", ReminderPresentation.describe(event, 10*m).shortText)
        assertEquals("即将开始", ReminderPresentation.describe(event, 29*m).subLine)
        assertEquals("进行中 · 40分后结束", ReminderPresentation.describe(event, 30*m).subLine)
        assertEquals("已结束", ReminderPresentation.describe(event, 70*m).shortText)
    }
    @Test fun eventPreservesFullLocationAndNeverHasClassBreak() {
        val s = event.copy(breakStartMillis = 20*m)
        assertFalse(s.onBreakAt(25*m))
        assertEquals("(罗文)2教105", ReminderPresentation.describe(s, 25*m).text)
        assertEquals("日程提醒", ReminderPresentation.describe(s.copy(room = ""), 25*m).text)
    }
    @Test fun eventDoesNotSplitIntoLessons() {
        val c = CourseEntity(name="日程",teacher="",room="",campus="",dayOfWeek=1,
            startSection=1,endSection=2,weeksRaw="1周",weeks="1",colorKey="",isLocal=true,isEvent=true)
        assertEquals(listOf(c), ReminderTiming.sectionCourses(listOf(c), 11))
        assertEquals(2, ReminderTiming.sectionCourses(listOf(c.copy(isEvent=false)), 11).size)
    }
    @Test fun eventCannotReplaceActiveOrUpcomingCourse() {
        val activeEvent = event.copy(startMillis=0, endMillis=100*m)
        assertEquals(course, ReminderRecoveryPolicy.selectSession(listOf(activeEvent, course), 35*m))
        assertEquals(course, ReminderRecoveryPolicy.selectSession(listOf(activeEvent, course), 15*m))
    }
    @Test fun eventSelectedWhenNoCourseWindowAndExpiresNormally() {
        assertEquals(event, ReminderRecoveryPolicy.selectSession(listOf(event, course.copy(startMillis=150*m,endMillis=190*m)), 35*m))
        assertNull(ReminderRecoveryPolicy.selectSession(listOf(event), 72*m))
        assertFalse(course.isEvent)
    }
    @Test fun eventTypeSurvivesProcessRecovery() {
        assertEquals(event, ReminderSessionCodec.decode(ReminderSessionCodec.encode(event)))
    }
    @Test fun oldSessionDefaultsToCourse() {
        val old = """{"id":1,"course":"数学","room":"","startMillis":1800000,"endMillis":4200000}"""
        assertFalse(ReminderSessionCodec.decode(old)!!.isEvent)
        assertNull(ReminderSessionCodec.decode("broken"))
    }
}
