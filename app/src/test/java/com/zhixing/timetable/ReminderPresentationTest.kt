package com.zhixing.timetable

import com.zhixing.timetable.notification.ReminderPresentation
import com.zhixing.timetable.notification.ReminderSession
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderPresentationTest {
    private val minute = 60_000L
    private val start = 100 * minute
    private val end = 140 * minute

    @Test
    fun lessonCountdownDoesNotRewriteShortChipEveryMinute() {
        val session = ReminderSession(1, "高等数学", "2栋105", start, end)
        val first = ReminderPresentation.describe(session, 90 * minute)
        val later = ReminderPresentation.describe(session, 95 * minute)

        assertEquals("2栋105", first.shortText)
        assertEquals(first.shortText, later.shortText)
        assertEquals("即将上课", first.subLine)
        assertEquals(first.subLine, later.subLine)
    }

    @Test
    fun runningLessonUsesStableStateWhileSystemChronometerCountsDown() {
        val session = ReminderSession(1, "高等数学", "2栋105", start, end)
        val early = ReminderPresentation.describe(session, 101 * minute)
        val late = ReminderPresentation.describe(session, 125 * minute)

        assertEquals("上课中", early.shortText)
        assertEquals(early.shortText, late.shortText)
        assertEquals("正在上课", early.subLine)
        assertEquals(early.subLine, late.subLine)
    }

    @Test
    fun breakAndEventStatesRemainExplicit() {
        val lesson = ReminderSession(
            1,
            "高等数学",
            "2栋105",
            110 * minute,
            140 * minute,
            breakStartMillis = 100 * minute
        )
        val event = ReminderSession(2, "交材料", "辅导员办公室", start, end, isEvent = true)

        assertEquals("课间休息", ReminderPresentation.describe(lesson, 105 * minute).shortText)
        assertEquals("待开始", ReminderPresentation.describe(event, 95 * minute).shortText)
        assertEquals("日程即将开始", ReminderPresentation.describe(event, 95 * minute).subLine)
    }
}
