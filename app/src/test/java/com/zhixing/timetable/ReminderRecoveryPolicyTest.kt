package com.zhixing.timetable

import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.notification.ClassReminderScheduler
import com.zhixing.timetable.notification.ReminderRecoveryPolicy
import com.zhixing.timetable.notification.ReminderSession
import com.zhixing.timetable.util.SectionTimes
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ReminderRecoveryPolicyTest {
    private val minute = 60_000L
    private fun session(id: Int, start: Long, end: Long) = ReminderSession(id, "测试", "", start, end)

    @Test fun nextClassRefreshSchedulesOnlyBeforeNextRealClassBeyondWindow() {
        val zone = ZoneId.of("Asia/Shanghai")
        val startDate = LocalDate.of(2026, 8, 31) // 第1周周一
        val today = LocalDate.of(2026, 9, 5) // 第1周周六
        val now = today.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val course = CourseEntity(
            ownerId = "u",
            name = "高等数学",
            teacher = "王",
            room = "1教101",
            campus = "",
            dayOfWeek = 1, // 周一
            startSection = 1, // 08:00
            endSection = 2,
            weeksRaw = "1-16周",
            weeks = (1..16).joinToString(","),
            colorKey = "k"
        )
        // today + 8 = 2026-09-13 (周日)，之后第一节课是 2026-09-14 (第3周周一) 08:00，提前 20+2 分钟 = 07:38
        val expected = LocalDate.of(2026, 9, 14).atTime(7, 38).atZone(zone).toInstant().toEpochMilli()
        assertEquals(
            expected,
            ClassReminderScheduler.nextClassRefreshAt(
                now = now,
                today = today,
                startDate = startDate,
                courses = listOf(course),
                sectionTimes = SectionTimes.DEFAULT,
                leadMinutes = 20,
                zone = zone
            )
        )
    }

    @Test fun nextClassRefreshReturnsNullWhenNoFutureCoursesExist() {
        val zone = ZoneId.of("Asia/Shanghai")
        val startDate = LocalDate.of(2026, 8, 31)
        val today = LocalDate.of(2027, 1, 15) // 学期结束后
        val now = today.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val course = CourseEntity(
            ownerId = "u",
            name = "高等数学",
            teacher = "王",
            room = "1教101",
            campus = "",
            dayOfWeek = 1,
            startSection = 1,
            endSection = 2,
            weeksRaw = "1-16周",
            weeks = (1..16).joinToString(","),
            colorKey = "k"
        )
        assertNull(
            ClassReminderScheduler.nextClassRefreshAt(
                now = now,
                today = today,
                startDate = startDate,
                courses = listOf(course),
                sectionTimes = SectionTimes.DEFAULT,
                leadMinutes = 20,
                zone = zone
            )
        )
    }

    @Test fun backupExistsBeforeFirstSessionIsCreated() {
        assertEquals(21 * minute, ReminderRecoveryPolicy.nextAttempt(0, listOf(20 * minute, 35 * minute)))
    }

    @Test fun noClassesDoesNotCreatePollingJob() {
        assertNull(ReminderRecoveryPolicy.nextAttempt(10 * minute, emptyList()))
        assertNull(ReminderRecoveryPolicy.nextAttempt(10 * minute, listOf(0, 9 * minute, 10 * minute)))
    }

    @Test fun lateRecoveryAdvancesToNextFutureTrigger() {
        assertEquals(36 * minute, ReminderRecoveryPolicy.nextAttempt(22 * minute,
            listOf(20 * minute, 35 * minute, 39 * minute)))
    }

    @Test fun futureSessionDoesNotAppearBeforeTwentyMinuteWindow() {
        val next = session(1, 60 * minute, 100 * minute)
        assertNull(ReminderRecoveryPolicy.selectSession(listOf(next), 40 * minute - 1))
        assertEquals(next, ReminderRecoveryPolicy.selectSession(listOf(next), 40 * minute))
    }

    @Test fun nextLessonCannotReplaceCurrentLessonEarly() {
        val current = session(1, 0, 40 * minute)
        val next = session(2, 50 * minute, 90 * minute)
        assertEquals(current, ReminderRecoveryPolicy.selectSession(listOf(next, current), 35 * minute))
    }

    @Test fun missedHandoverRecoversNextLessonDuringTenMinuteBreak() {
        val current = session(1, 0, 40 * minute)
        val next = session(2, 50 * minute, 90 * minute).copy(breakStartMillis = 40 * minute)
        val recovered = ReminderRecoveryPolicy.selectSession(listOf(current, next), 40 * minute)!!
        assertEquals(next, recovered)
        assertTrue(recovered.onBreakAt(45 * minute))
        assertFalse(recovered.onBreakAt(50 * minute))
        assertEquals(next, ReminderRecoveryPolicy.selectSession(listOf(current, next), 50 * minute))
    }

    @Test fun expiredSessionCannotBeResurrected() {
        val ended = session(1, 0, 40 * minute)
        assertEquals(ended, ReminderRecoveryPolicy.selectSession(listOf(ended), 42 * minute - 1))
        assertNull(ReminderRecoveryPolicy.selectSession(listOf(ended), 42 * minute))
    }

    @Test fun longLunchGapLeavesNoLiveSession() {
        assertNull(ReminderRecoveryPolicy.selectSession(listOf(session(1, 0, 40 * minute),
            session(2, 180 * minute, 220 * minute)), 60 * minute))
    }
}
