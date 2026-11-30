package com.zhixing.timetable

import com.zhixing.timetable.network.GradeItem
import com.zhixing.timetable.sync.GradeChanges
import org.junit.Assert.*
import org.junit.Test

class GradeChangesTest {
    private fun grade(score: String) = GradeItem("数学", score, "3", "4", "2026", "3", "必修", "正常考试", "math")
    @Test fun firstSyncEstablishesBaseline() {
        assertTrue(GradeChanges.detect(null, listOf(grade("90"))).isEmpty())
    }
    @Test fun unchangedReorderedOrMissingRecordsDoNotAlert() {
        assertTrue(GradeChanges.detect(listOf(grade("90")), listOf(grade("90"))).isEmpty())
        assertTrue(GradeChanges.detect(listOf(grade("90")), emptyList()).isEmpty())
    }
    @Test fun newlyPublishedOrCorrectedGradeAlerts() {
        assertEquals(1, GradeChanges.detect(listOf(grade("未公布")), listOf(grade("90"))).size)
        assertEquals(1, GradeChanges.detect(emptyList(), listOf(grade("90"))).size)
        assertEquals(1, GradeChanges.detect(listOf(grade("90")), listOf(grade("95"))).size)
        assertTrue(GradeChanges.detect(emptyList(), listOf(grade("未公布"))).isEmpty())
    }
    @Test fun sameCourseInDifferentTermDoesNotHideNewGrade() {
        assertEquals(1, GradeChanges.detect(listOf(grade("90")), listOf(grade("90").copy(term = "12"))).size)
    }
}
