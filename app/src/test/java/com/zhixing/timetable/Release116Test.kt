package com.zhixing.timetable

import com.zhixing.timetable.data.XgxtCache
import com.zhixing.timetable.data.XgxtSnapshot
import com.zhixing.timetable.network.GradeItem
import com.zhixing.timetable.network.GradeSummarizer
import com.zhixing.timetable.network.XgAidTask
import com.zhixing.timetable.network.XgBatch
import com.zhixing.timetable.network.XgFlow
import com.zhixing.timetable.network.XgFlowPage
import com.zhixing.timetable.network.XgNotice
import com.zhixing.timetable.network.XgPersonInfo
import com.zhixing.timetable.network.XgScore
import com.zhixing.timetable.network.XgService
import com.zhixing.timetable.notification.ClassReminder
import com.zhixing.timetable.notification.ReminderPresentation
import com.zhixing.timetable.notification.ReminderSession
import com.zhixing.timetable.notification.ReminderSessionCodec
import com.zhixing.timetable.notification.ReminderTiming
import com.zhixing.timetable.util.CourseSlots
import com.zhixing.timetable.util.SchoolCalendars
import com.zhixing.timetable.util.WeekUtils
import com.zhixing.timetable.vm.CourseItem
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalDate
import java.time.ZoneId

class Release116Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun formatWeeksPreservesOddEvenAndGaps() {
        assertEquals("第 9 周", WeekUtils.formatWeeks(listOf(9)))
        assertEquals("第 1-16 周", WeekUtils.formatWeeks((1..16).toList()))
        assertEquals("第 1-15 周(单)", WeekUtils.formatWeeks((1..15 step 2).toList()))
        assertEquals("第 2-16 周(双)", WeekUtils.formatWeeks((2..16 step 2).toList()))
        assertEquals("第 1-5、7-16 周", WeekUtils.formatWeeks((1..5).toList() + (7..16).toList()))
        assertEquals("第 1、18 周", WeekUtils.formatWeeks(listOf(1, 18)))
        assertEquals("未标注周次", WeekUtils.formatWeeks(emptyList(), ""))
    }

    @Test
    fun estimateSemesterStartUsesBuiltInCalendar() {
        assertEquals(LocalDate.of(2026, 8, 31), WeekUtils.estimateSemesterStart("2026-2027 第1学期"))
        assertEquals(LocalDate.of(2027, 2, 22), WeekUtils.estimateSemesterStart("2026-2027 第2学期"))
        assertEquals(LocalDate.of(2025, 9, 8), WeekUtils.estimateSemesterStart("2025-2026 第1学期"))
        assertEquals(LocalDate.of(2026, 3, 9), WeekUtils.estimateSemesterStart("2025-2026 第2学期"))
        assertNull(SchoolCalendars.termForSemesterName("2030-2031 第1学期"))
    }

    @Test
    fun courseSlotsDetectSameWeekConflictsWithoutSplittingColumns() {
        val a = CourseItem(1, "u", "高数", "王", "1教101", "", 1, 1, 2, "1-16周", (1..16).toList())
        val b = CourseItem(2, "u", "物理实验", "李", "实201", "", 1, 1, 2, "1-8周", (1..8).toList())
        val c = CourseItem(3, "u", "形势与政策", "张", "2教301", "", 1, 1, 2, "10-12周", (10..12).toList())

        val week5 = CourseSlots.build(listOf(a, b, c), week = 5, showOtherWeek = true)
        assertEquals(1, week5.size)
        assertEquals(1, week5.first().conflicts.size)
        assertEquals(setOf(1L, 2L), week5.first().allCourses.map { it.id }.toSet())

        val week9 = CourseSlots.build(listOf(a, b, c), week = 9, showOtherWeek = true)
        assertEquals(1, week9.size)
        assertTrue(week9.first().conflicts.isEmpty())
        assertEquals(1L, week9.first().primary.id)
    }

    @Test
    fun gradeSummaryDeduplicatesRetakesAndCalculatesWeightedGpa() {
        val items = listOf(
            GradeItem("高等数学", "50", "4.0", "0.0", "2025", "3", "必修", "正常考试", "M01"),
            GradeItem("高等数学", "72", "4.0", "2.2", "2025", "3", "必修", "补考", "M01"),
            GradeItem("大学英语", "90", "2.0", "4.0", "2025", "3", "必修", "正常考试", "E01"),
            GradeItem("线性代数", "55", "3.0", "0.0", "2025", "3", "必修", "正常考试", "L01"),
            GradeItem("大学物理", "未出分", "3.0", "", "2026", "3", "必修", "", "P01")
        )
        val summary = GradeSummarizer.summarize(items)
        assertEquals(6.0, summary.earnedCredits, 0.001) // 高数补考过 4.0 + 英语 2.0
        assertEquals(1, summary.failedCount) // 线代未通过
        assertEquals(4, summary.publishedCount)
        assertEquals(1, summary.pendingCount)
        // (4.0*2.2 + 2.0*4.0 + 3.0*0.0) / (4+2+3) = 16.8 / 9
        assertEquals(16.8 / 9.0, summary.weightedGpa!!, 0.001)
    }

    @Test
    fun customLeadMinutesAdjustWindowAndOffsets() {
        assertEquals(listOf(30, 5, 1, 0), ReminderTiming.offsetMinutes(30))
        assertEquals(listOf(10, 5, 1, 0), ReminderTiming.offsetMinutes(10))
        val m = 60_000L
        val session = ReminderSession(1, "高数", "2教105", 40 * m, 80 * m, leadMinutes = 30)
        assertFalse(session.activeAt(9 * m))
        assertTrue(session.activeAt(10 * m))
        val decoded = ReminderSessionCodec.decode(ReminderSessionCodec.encode(session))!!
        assertEquals(30, decoded.leadMinutes)
    }

    @Test
    fun absoluteReminderStyleKeepsStableSignatureWithinSamePhase() {
        val zone = ZoneId.of("Asia/Shanghai")
        val date = LocalDate.of(2026, 12, 3)
        val start = date.atTime(8, 50).atZone(zone).toInstant().toEpochMilli()
        val end = date.atTime(9, 30).atZone(zone).toInstant().toEpochMilli()
        val session = ReminderSession(10, "计算机网络", "(罗文)实706", start, end)

        val before1 = ReminderPresentation.describe(session, start - 15 * 60_000L, ReminderPresentation.STYLE_ABSOLUTE, zone)
        val before2 = ReminderPresentation.describe(session, start - 5 * 60_000L, ReminderPresentation.STYLE_ABSOLUTE, zone)
        assertEquals("08:50 上课", before1.subLine)
        assertEquals(before1, before2)

        val during1 = ReminderPresentation.describe(session, start + 5 * 60_000L, ReminderPresentation.STYLE_ABSOLUTE, zone)
        val during2 = ReminderPresentation.describe(session, start + 25 * 60_000L, ReminderPresentation.STYLE_ABSOLUTE, zone)
        assertEquals("09:30 下课", during1.subLine)
        assertEquals("09:30下课", during1.shortText)
        assertEquals(during1, during2)

        val sig1 = ClassReminder.signatureOf(session, start + 5 * 60_000L, ReminderPresentation.STYLE_ABSOLUTE)
        val sig2 = ClassReminder.signatureOf(session, start + 25 * 60_000L, ReminderPresentation.STYLE_ABSOLUTE)
        assertEquals(sig1, sig2)
    }

    @Test
    fun xgxtCacheSavesLoadsAndIsolatesByAccount() {
        val cache = XgxtCache(tempFolder.newFolder("xgxt"))
        val snapshot = XgxtSnapshot(
            person = XgPersonInfo("张三", "2501", "计科1班", "13800000000", "男", "****1234"),
            batches = listOf(XgBatch("b1", "2025-2026", true)),
            scores = listOf(XgScore("2025-2026", "92.5", "3.8", "3", "40", "15", "2", "5")),
            selectedBatchId = "b1",
            flows = XgFlowPage(1, listOf(XgFlow("f1", "请假", 2, "学生请假", "2026-11-01", "2026-11-02", "NO1"))),
            flowRole = 1,
            aidTasks = listOf(XgAidTask("t1", "国家励志奖学金", "说明", 2, "f2", 2)),
            notices = listOf(XgNotice("n1", "放假通知", "2026-11-20", "学工处", "管理员", true)),
            services = listOf(XgService("学生请假", "sys/bpm/drawup", "m1")),
            savedAtMillis = 1_700_000_000_000L
        )
        cache.save("2501", snapshot)
        assertEquals(snapshot, cache.load("2501"))
        assertNull(cache.load("2502"))
        cache.remove("2501")
        assertNull(cache.load("2501"))
    }
}
