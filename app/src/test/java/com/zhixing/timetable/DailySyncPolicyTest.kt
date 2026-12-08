package com.zhixing.timetable

import com.zhixing.timetable.sync.DailySyncPolicy
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class DailySyncPolicyTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private fun time(value: String) = ZonedDateTime.parse(value + "+08:00[Asia/Shanghai]").toInstant().toEpochMilli()

    @Test fun closedServerWindowHasNoSlotAndDoesNotTrigger() {
        val now = time("2026-11-22T05:59:59")
        assertNull(DailySyncPolicy.slotKey(now, zone))
        assertNull(DailySyncPolicy.slotStart(now, zone))
        assertFalse(DailySyncPolicy.isDue(now, "", 0, zone))
        assertFalse(DailySyncPolicy.isDueOnOpen(now, "", 0, 0, zone))
    }

    @Test fun splitsDayIntoMorningNoonAndEveningSlots() {
        assertEquals("2026-11-22#06", DailySyncPolicy.slotKey(time("2026-11-22T06:00:00"), zone))
        assertEquals("2026-11-22#06", DailySyncPolicy.slotKey(time("2026-11-22T11:59:59"), zone))
        assertEquals("2026-11-22#12", DailySyncPolicy.slotKey(time("2026-11-22T12:00:00"), zone))
        assertEquals("2026-11-22#12", DailySyncPolicy.slotKey(time("2026-11-22T17:59:59"), zone))
        assertEquals("2026-11-22#18", DailySyncPolicy.slotKey(time("2026-11-22T18:00:00"), zone))
        assertEquals("2026-11-22#18", DailySyncPolicy.slotKey(time("2026-11-22T23:59:59"), zone))
    }

    @Test fun refreshesOncePerSlotAcrossMorningNoonAndEvening() {
        val morning = time("2026-11-22T08:00:00")
        assertTrue(DailySyncPolicy.isDueOnOpen(morning, "", 0, 0, zone))
        // 同在早上时段再次打开不重复刷新
        assertFalse(DailySyncPolicy.isDueOnOpen(time("2026-11-22T11:30:00"), "2026-11-22#06", morning, morning, zone))

        // 中午 12 点进入第二时段，首次打开自动刷新
        val noon = time("2026-11-22T12:00:00")
        assertTrue(DailySyncPolicy.isDueOnOpen(noon, "2026-11-22#06", morning, morning, zone))
        // 下午 5 点半仍在中午时段，不重复刷新
        assertFalse(DailySyncPolicy.isDueOnOpen(time("2026-11-22T17:30:00"), "2026-11-22#12", noon, noon, zone))

        // 下午 6 点进入第三时段，首次打开自动刷新
        val evening = time("2026-11-22T18:00:00")
        assertTrue(DailySyncPolicy.isDueOnOpen(evening, "2026-11-22#12", noon, noon, zone))
        // 晚上 10 点仍在傍晚时段，不重复刷新
        assertFalse(DailySyncPolicy.isDueOnOpen(time("2026-11-22T22:00:00"), "2026-11-22#18", evening, evening, zone))
    }

    @Test fun manualSuccessCountsOnlyForCurrentSlot() {
        val noonSuccess = time("2026-11-22T12:15:00")
        // 12 点时段内手动同步过，不再自动刷
        assertFalse(DailySyncPolicy.isDue(time("2026-11-22T15:00:00"), "", noonSuccess, zone))
        // 到 18 点新时段仍会自动刷
        assertTrue(DailySyncPolicy.isDue(time("2026-11-22T18:00:00"), "", noonSuccess, zone))
        // 11:59 手动同步不抵扣 12:00 时段
        assertTrue(DailySyncPolicy.isDue(time("2026-11-22T12:00:00"), "", time("2026-11-22T11:59:59"), zone))
    }

    @Test fun nextDateResetsAtSixAfterClosedWindow() {
        assertFalse(DailySyncPolicy.isDue(time("2026-11-23T00:01:00"), "2026-11-22#18", 0, zone))
        assertTrue(DailySyncPolicy.isDue(time("2026-11-23T06:00:00"), "2026-11-22#18", time("2026-11-22T20:00:00"), zone))
    }

    @Test fun accountHistoryDoesNotCarryToAnotherAccount() {
        val now = time("2026-11-22T08:00:00")
        assertFalse(DailySyncPolicy.isDue(now, "2026-11-22#06", 0, zone))
        assertTrue(DailySyncPolicy.isDue(now, "", 0, zone))
    }

    @Test fun futureTimestampDoesNotSuppressUpdateAfterClockCorrection() {
        val now = time("2026-11-22T08:00:00")
        assertTrue(DailySyncPolicy.isDue(now, "2026-11-23#06", time("2026-11-23T08:00:00"), zone))
    }
}
