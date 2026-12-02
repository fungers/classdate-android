package com.zhixing.timetable

import com.zhixing.timetable.notification.LiveRefreshPolicy
import org.junit.Assert.*
import org.junit.Test

class LiveRefreshPolicyTest {
    @Test fun missingHeartbeatRequiresRecovery() {
        assertFalse(LiveRefreshPolicy.healthy(null, 100_000L))
    }

    @Test fun minuteRefreshAllowsSchedulingJitterButNotFrozenService() {
        assertTrue(LiveRefreshPolicy.healthy(100_000L, 160_100L))
        assertTrue(LiveRefreshPolicy.healthy(100_000L, 190_000L))
        assertFalse(LiveRefreshPolicy.healthy(100_000L, 190_001L))
    }

    @Test fun invalidClockOrderRequiresRecovery() {
        assertFalse(LiveRefreshPolicy.healthy(100_000L, 99_999L))
    }
}
