package com.zhixing.timetable

import com.zhixing.timetable.sync.DailySyncPolicy
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class DailySyncPolicyTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private fun time(value: String) = ZonedDateTime.parse(value + "+08:00[Asia/Shanghai]").toInstant().toEpochMilli()

    @Test fun beforeSevenWaitsWithoutRequest() {
        val now = time("2026-11-22T06:59:59")
        assertFalse(DailySyncPolicy.isDue(now, "", 0, zone))
        assertEquals(time("2026-11-22T07:00:00"), DailySyncPolicy.nextRun(now, "", 0, zone))
    }
    @Test fun sevenAndMissedMorningAreDue() {
        for (hour in listOf("07:00:00", "16:30:00", "23:59:59")) {
            assertTrue(DailySyncPolicy.isDue(time("2026-11-22T$hour"), "", 0, zone))
        }
    }
    @Test fun sameDayAttemptPreventsRepeatedAutomaticLogin() {
        val now = time("2026-11-22T12:00:00")
        assertFalse(DailySyncPolicy.isDue(now, "2026-11-22", 0, zone))
        assertEquals(time("2026-11-23T07:00:00"), DailySyncPolicy.nextRun(now, "2026-11-22", 0, zone))
    }
    @Test fun manualSuccessAfterSevenCountsForToday() {
        val now = time("2026-11-22T12:00:00")
        assertFalse(DailySyncPolicy.isDue(now, "", time("2026-11-22T07:00:00"), zone))
        assertTrue(DailySyncPolicy.isDue(now, "", time("2026-11-22T06:59:59"), zone))
    }
    @Test fun nextDateAllowsAnotherUpdate() {
        assertTrue(DailySyncPolicy.isDue(time("2026-11-23T07:00:00"), "2026-11-22", time("2026-11-22T09:00:00"), zone))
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
    @Test fun daylightSavingUsesLocalSevenRatherThanTwentyFourHourInterval() {
        val dst = ZoneId.of("America/New_York")
        val now = ZonedDateTime.of(2026, 10, 31, 8, 0, 0, 0, dst).toInstant().toEpochMilli()
        val expected = ZonedDateTime.of(2026, 11, 1, 7, 0, 0, 0, dst).toInstant().toEpochMilli()
        assertEquals(expected, DailySyncPolicy.nextRun(now, "2026-10-31", 0, dst))
    }

    @Test fun retainsSixHourRefreshAfterMorningAlreadyFinished() {
        val seven = time("2026-11-22T07:00:00")
        assertFalse(DailySyncPolicy.isDueOnOpen(time("2026-11-22T12:59:59"), "2026-11-22", seven, seven, zone))
        assertTrue(DailySyncPolicy.isDueOnOpen(time("2026-11-22T13:00:00"), "2026-11-22", seven, seven, zone))
    }
    @Test fun recentManualRefreshPreventsSixHourAutomaticRefresh() {
        assertFalse(DailySyncPolicy.isDueOnOpen(time("2026-11-22T14:00:00"), "2026-11-22",
            time("2026-11-22T12:00:00"), time("2026-11-22T07:00:00"), zone))
    }
    @Test fun closedServerWindowDoesNotTriggerStaleRefresh() {
        assertFalse(DailySyncPolicy.isDueOnOpen(time("2026-11-22T05:59:59"), "", 0, 0, zone))
        assertTrue(DailySyncPolicy.isDueOnOpen(time("2026-11-22T06:00:00"), "", 0, 0, zone))
    }
    @Test fun sixHourFailureDoesNotConsumeMorningUpdate() {
        assertTrue(DailySyncPolicy.isDueOnOpen(time("2026-11-22T07:00:00"), "", 0,
            time("2026-11-22T06:00:00"), zone))
    }
    @Test fun failedMorningAttemptDoesNotRetryOnEveryOpen() {
        assertFalse(DailySyncPolicy.isDueOnOpen(time("2026-11-22T08:00:00"), "2026-11-22", 0,
            time("2026-11-22T07:00:00"), zone))
        assertTrue(DailySyncPolicy.isDueOnOpen(time("2026-11-22T13:00:00"), "2026-11-22", 0,
            time("2026-11-22T07:00:00"), zone))
    }
}
