package com.zhixing.timetable

import com.zhixing.timetable.notification.ServiceStartBackoff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceStartBackoffTest {

    @Test
    fun noFailureMeansNoDelay() {
        assertEquals(0L, ServiceStartBackoff.delayFor(0))
        assertEquals(0L, ServiceStartBackoff.delayFor(-1))
    }

    @Test
    fun delayGrowsWithFailuresAndCaps() {
        assertEquals(60_000L, ServiceStartBackoff.delayFor(1))
        assertEquals(120_000L, ServiceStartBackoff.delayFor(2))
        assertEquals(300_000L, ServiceStartBackoff.delayFor(3))
        assertEquals(900_000L, ServiceStartBackoff.delayFor(4))
        assertEquals(900_000L, ServiceStartBackoff.delayFor(99))
    }

    @Test
    fun nextAttemptIsAlwaysInTheFuture() {
        val now = 1_700_000_000_000L
        assertEquals(now, ServiceStartBackoff.nextAttemptAt(now, 0))
        assertTrue(ServiceStartBackoff.nextAttemptAt(now, 1) > now)
        assertTrue(ServiceStartBackoff.nextAttemptAt(now, 10) > now)
    }
}
