package com.zhixing.timetable

import com.zhixing.timetable.data.GradeCache
import com.zhixing.timetable.network.*
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.time.LocalDate

class GradeOverviewTest {
    private fun grade(name: String, score: String = "未出分", year: String = "2026", term: String = "3", id: String = "") =
        GradeItem(name, score, "2", "", year, term, "", "", id)

    @Test fun usesOfficialCurrentYearEvenWhenNoScoresExistForIt() {
        val (year, term) = GradeOverviewParser.semester("""<select id="xnm"><option value="2026" selected>2026-2027</option></select>
            <select id="xqm"><option value="3" selected>1</option></select>""")
        assertEquals("2026", year)
        assertEquals("3", term)
        assertEquals("2025", GradeOverviewParser.currentAcademicYear(LocalDate.of(2026, 7, 31)))
        assertEquals("2026", GradeOverviewParser.currentAcademicYear(LocalDate.of(2026, 8, 1)))
    }

    @Test fun includesPracticeCoursesAndDeduplicatesRepeatedTimetableSessions() {
        val courses = GradeOverviewParser.pendingCourses("""{"kbList":[
            {"kcmc":"数据结构","kch_id":"a","xf":"3","xnm":"2026","xqm":"3"},
            {"kcmc":"数据结构","kch_id":"a","xf":"3"}],
            "sjkList":[{"kcmc":"实训","xf":"1","year":"2099"},{"kcmc":"数据结构","xf":"3"}],
            "jxhjkcList":[{"kcmc":"实践教学"}]}""", "2026", "3")
        assertEquals(listOf("数据结构", "实训", "实践教学"), courses.map { it.name })
        assertTrue(courses.all { it.unpublished && it.year == "2026" && it.term == "3" })
        assertEquals("3", courses.first().credits)
    }

    @Test fun mergesBySemesterAndIdWithoutDroppingRetakesOrDifferentCourses() {
        val scores = listOf(grade("旧名称", "59", id = "a"), grade("旧名称", "75", id = "a"))
        val courses = listOf(grade("新名称", id = "a"), grade("旧名称", term = "12", id = "a"),
            grade("旧名称", id = "b"), grade("旧名称", year = "2025", id = "a"))
        val merged = GradeOverviewParser.merge(scores, courses)
        assertEquals(5, merged.size)
        assertEquals(2, merged.count { !it.unpublished })
        assertEquals(3, merged.count { it.unpublished })
    }

    @Test fun oldCacheWithoutCourseIdCanMatchByNormalizedName() {
        val merged = GradeOverviewParser.merge(listOf(grade("大学 英语", "优秀")), listOf(grade("大学英语", id = "eng")))
        assertEquals(1, merged.size)
        assertEquals("优秀", merged.single().score)
    }

    @Test fun descendingOrderIsNumericAndUnknownScoresStayLast() {
        val sorted = GradeOrdering.sorted(listOf(grade("A", "9"), grade("B", "100"), grade("C", "80"),
            grade("D", "未出分"), grade("E", "优秀"), grade("F", "良好"), grade("G", "免修")), GradeSort.SCORE_DESC)
        assertEquals(listOf("100", "优秀", "良好", "80", "9"), sorted.take(5).map { it.score })
        assertTrue(sorted.takeLast(2).all { it.level == GradeLevel.NEUTRAL })
        assertEquals("免修", sorted.last().score)
    }

    @Test fun semesterOrderIsNewestFirst() {
        val result = GradeOrdering.sorted(listOf(grade("A", year = "2025"), grade("B", term = "3"), grade("C", term = "12")), GradeSort.SEMESTER)
        assertEquals(listOf("C", "B", "A"), result.map { it.name })
    }

    @Test fun persistsCourseMetadataAlongWithPendingRecords() {
        val directory = Files.createTempDirectory("grade-overview").toFile()
        try {
            GradeCache(directory).save("preview", listOf(grade("课程", id = "abc")), 123L, "2026", "3", true)
            val saved = GradeCache(directory).load("preview")!!
            assertEquals("2026", saved.currentYear)
            assertEquals("3", saved.currentTerm)
            assertTrue(saved.coursesLoaded)
            assertEquals("abc", saved.items.single().courseId)
            assertTrue(saved.items.single().unpublished)
        } finally { directory.deleteRecursively() }
    }

    @Test(expected = JwglException::class) fun errorPayloadIsNotAnEmptyCourseList() {
        GradeOverviewParser.pendingCourses("""{"message":"未授权"}""", "2026", "3")
    }
}
