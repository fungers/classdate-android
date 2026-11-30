package com.zhixing.timetable

import com.zhixing.timetable.sync.SyncOutcome
import com.zhixing.timetable.sync.dailySyncSummary
import org.junit.Assert.*
import org.junit.Test

class SyncOutcomeTest {
    @Test fun successfulSyncReportsBothResults() {
        val summary = dailySyncSummary(SyncOutcome(), SyncOutcome(2))
        assertTrue(summary.contains("课表：更新完成，无变化"))
        assertTrue(summary.contains("成绩：更新完成，有2项变化"))
    }
    @Test fun failureNeverAppearsAsUnchanged() {
        val message = SyncOutcome(failed = true).description()
        assertTrue(message.contains("失败"))
        assertFalse(message.contains("无变化"))
        assertTrue(dailySyncSummary(SyncOutcome(), SyncOutcome(failed = true)).contains("成绩：更新失败"))
    }
    @Test fun firstBaselineAndSkippedSyncAreExplicit() {
        assertTrue(SyncOutcome(baseline = true).description().contains("首次"))
        val skipped = dailySyncSummary(null, null)
        assertTrue(skipped.contains("本次未执行"))
        assertFalse(skipped.contains("无变化"))
    }
}
