package com.zhixing.timetable

import com.zhixing.timetable.notification.*
import com.zhixing.timetable.data.CourseEntity
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId

class EventReminderTest {
    private val m = 60_000L
    private val zone = ZoneId.of("Asia/Shanghai")
    private val course = ReminderSession(1, "数学", "(罗文)2教105", 30*m, 70*m)
    private val event = course.copy(id = 2, courseName = "提交作业", isEvent = true)

    private fun view(session: ReminderSession, now: Long) =
        ReminderPresentation.describe(session, now, zone)

    @Test fun courseBeforeStartStaysUnchanged() {
        val d = view(course, 10*m)
        assertEquals("数学", d.title)
        assertEquals("2教105", d.text)
        assertEquals("08:30 上课", d.subLine)
        assertEquals("2教105", d.shortText)
    }
    @Test fun courseDuringAndAfterStayUnchanged() {
        assertEquals("09:10 下课", view(course, 30*m).subLine)
        assertEquals("09:10下课", view(course, 30*m).shortText)
        assertEquals("已下课", view(course, 70*m).subLine)
    }
    @Test fun courseBreakShowsNextStartTime() {
        val s = course.copy(breakStartMillis = 20*m)
        assertEquals("课间休息 · 08:30 上课", view(s, 25*m).subLine)
        assertEquals("课间休息", view(s, 25*m).shortText)
    }
    @Test fun courseCopyIsStableWithinOneState() {
        // 同一状态内文案不随分钟变化，通知才会只在状态切换时重发
        assertEquals(view(course, 10*m).subLine, view(course, 29*m).subLine)
        assertEquals(view(course, 30*m).subLine, view(course, 69*m).subLine)
        assertNotEquals(view(course, 29*m).subLine, view(course, 30*m).subLine)
    }
    @Test fun notificationSignatureOnlyChangesWithState() {
        assertEquals(
            ClassReminder.signatureOf(course, 31*m),
            ClassReminder.signatureOf(course, 40*m)
        )
        assertNotEquals(
            ClassReminder.signatureOf(course, 10*m),
            ClassReminder.signatureOf(course, 35*m)
        )
    }
    @Test fun eventBeforeDuringAfterUsesEventLanguage() {
        assertEquals("08:30开始", view(event, 10*m).shortText)
        assertEquals("08:30 开始", view(event, 29*m).subLine)
        assertEquals("进行中 · 09:10 结束", view(event, 30*m).subLine)
        assertEquals("已结束", view(event, 70*m).shortText)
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
