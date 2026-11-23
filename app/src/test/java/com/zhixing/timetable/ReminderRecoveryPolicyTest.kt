package com.zhixing.timetable

import com.zhixing.timetable.notification.ReminderRecoveryPolicy
import com.zhixing.timetable.notification.ReminderSession
import org.junit.Assert.*
import org.junit.Test

class ReminderRecoveryPolicyTest {
    private val minute = 60_000L
    private fun session(id: Int, start: Long, end: Long) = ReminderSession(id, "测试", "", start, end)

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
