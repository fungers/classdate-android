package com.zhixing.timetable

import com.zhixing.timetable.sync.DailySyncPolicy
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class DailySyncPolicyTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private fun time(value: String) = ZonedDateTime.parse(value + "+08:00[Asia/Shanghai]").toInstant().toEpochMilli()

    @Test fun closedServerWindowDoesNotTriggerOrConsumeToday() {
        val now = time("2026-11-22T05:59:59")
        assertFalse(DailySyncPolicy.isDue(now, "", 0, zone))
        assertFalse(DailySyncPolicy.isDueOnOpen(now, "", 0, 0, zone))
    }

    @Test fun firstOpenAfterSixTriggersOnceForToday() {
        for (hour in listOf("06:00:00", "08:30:00", "23:59:59")) {
            val now = time("2026-11-22T$hour")
            assertTrue(DailySyncPolicy.isDue(now, "", 0, zone))
            assertTrue(DailySyncPolicy.isDueOnOpen(now, "", 0, 0, zone))
        }
    }

    @Test fun sameDayAttemptPreventsRepeatedAutomaticRefresh() {
        val six = time("2026-11-22T06:00:00")
        assertFalse(DailySyncPolicy.isDue(time("2026-11-22T12:00:00"), "2026-11-22", 0, zone))
        assertFalse(DailySyncPolicy.isDueOnOpen(time("2026-11-22T14:00:00"), "2026-11-22", six, six, zone))
        assertFalse(DailySyncPolicy.isDueOnOpen(time("2026-11-22T22:00:00"), "2026-11-22", six, six, zone))
    }

    @Test fun manualSuccessAfterSixCountsForToday() {
        val now = time("2026-11-22T12:00:00")
        assertFalse(DailySyncPolicy.isDue(now, "", time("2026-11-22T06:00:00"), zone))
        assertTrue(DailySyncPolicy.isDue(now, "", time("2026-11-22T05:59:59"), zone))
    }

    @Test fun nextDateAllowsAnotherUpdateAfterSix() {
        assertTrue(DailySyncPolicy.isDue(time("2026-11-23T06:00:00"), "2026-11-22", time("2026-11-22T09:00:00"), zone))
        assertFalse(DailySyncPolicy.isDue(time("2026-11-23T00:01:00"), "2026-11-22", 0, zone))
    }

    @Test fun accountHistoryDoesNotCarryToAnotherAccount() {
        val now = time("2026-11-22T08:00:00")
        assertFalse(DailySyncPolicy.isDue(now, "2026-11-22", 0, zone))
        assertTrue(DailySyncPolicy.isDue(now, "", 0, zone))
    }

    @Test fun futureTimestampDoesNotSuppressUpdateAfterClockCorrection() {
        val now = time("2026-11-22T08:00:00")
        assertTrue(DailySyncPolicy.isDue(now, "2026-11-23", time("2026-11-23T08:00:00"), zone))
    }
}
