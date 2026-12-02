package com.zhixing.timetable

import com.zhixing.timetable.network.RawCourse
import com.zhixing.timetable.network.TimetableFetchResult
import com.zhixing.timetable.network.TimetableSemester
import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TimetableSemesterTest {

    private fun page(xnmSelected: String = "", xqmSelected: String = ""): Document {
        fun option(selected: String, value: String, text: String): String {
            val flag = if (value == selected) " selected=\"selected\"" else ""
            return "<option value=\"$value\"$flag>$text</option>"
        }
        val html = """
            <html><body>
              <select id="xnm">
                ${option(xnmSelected, "2026", "2026-2027")}
                ${option(xnmSelected, "2025", "2025-2026")}
              </select>
              <select id="xqm">
                ${option(xqmSelected, "3", "1")}
                ${option(xqmSelected, "12", "2")}
              </select>
            </body></html>
        """
        return Jsoup.parse(html)
    }

    @Test
    fun academicYearSwitchesInAugust() {
        assertEquals("2026", TimetableSemester.academicYear(LocalDate.of(2026, 8, 1)))
        assertEquals("2025", TimetableSemester.academicYear(LocalDate.of(2026, 7, 31)))
        assertEquals("2026", TimetableSemester.academicYear(LocalDate.of(2027, 1, 5)))
    }

    @Test
    fun termFollowsMonth() {
        assertEquals(TimetableSemester.AUTUMN, TimetableSemester.term(LocalDate.of(2026, 12, 2)))
        assertEquals(TimetableSemester.AUTUMN, TimetableSemester.term(LocalDate.of(2027, 1, 20)))
        assertEquals(TimetableSemester.SPRING, TimetableSemester.term(LocalDate.of(2027, 2, 22)))
        assertEquals(TimetableSemester.SPRING, TimetableSemester.term(LocalDate.of(2027, 7, 1)))
    }

    @Test
    fun staleSelectedSecondTermDoesNotWin() {
        // 学校页面停在「第 2 学期」，但当前其实是第 1 学期
        val doc = page(xnmSelected = "2026", xqmSelected = "12")
        val candidates = TimetableSemester.candidates(doc, LocalDate.of(2026, 12, 2))
        assertEquals("2026" to "3", candidates.first())
        assertEquals("2026" to "12", candidates[1])
    }

    @Test
    fun staleSelectedPreviousYearDoesNotWin() {
        val doc = page(xnmSelected = "2025", xqmSelected = "3")
        val candidates = TimetableSemester.candidates(doc, LocalDate.of(2026, 12, 2))
        assertEquals("2026" to "3", candidates.first())
        val currentYearOtherTerm = candidates.indexOf("2026" to "12")
        val staleYear = candidates.indexOf("2025" to "3")
        assertTrue("当前学年的两个学期都应先于旧学年", currentYearOtherTerm in 0 until staleYear)
    }

    @Test
    fun springDatePrefersSpringTerm() {
        val doc = page(xnmSelected = "2025", xqmSelected = "3")
        val candidates = TimetableSemester.candidates(doc, LocalDate.of(2026, 3, 5))
        assertEquals("2025" to "12", candidates.first())
        assertEquals("2025" to "3", candidates[1])
    }

    @Test
    fun pageWithoutSelectionStillTriesBothTerms() {
        val candidates = TimetableSemester.candidates(page(), LocalDate.of(2026, 12, 2))
        assertEquals("2026" to "3", candidates[0])
        assertEquals("2026" to "12", candidates[1])
        assertEquals("2025" to "3", candidates.last())
    }

    @Test
    fun emptyTermFallsBackToNextCandidate() = runBlocking {
        val tried = mutableListOf<Pair<String, String>>()
        val result = TimetableSemester.firstWithCourses(listOf("2026" to "3", "2026" to "12")) { year, term ->
            tried += year to term
            if (term == "3") {
                TimetableFetchResult(semesterName = "2026-2027 第1学期")
            } else {
                TimetableFetchResult(courses = listOf(course()), semesterName = "2026-2027 第2学期")
            }
        }
        assertEquals(listOf("2026" to "3", "2026" to "12"), tried)
        assertEquals("2026-2027 第2学期", result?.semesterName)
        assertEquals(1, result?.courses?.size)
    }

    @Test
    fun stopsAtFirstCandidateWithCourses() = runBlocking {
        val tried = mutableListOf<Pair<String, String>>()
        val result = TimetableSemester.firstWithCourses(listOf("2026" to "3", "2026" to "12")) { year, term ->
            tried += year to term
            TimetableFetchResult(courses = listOf(course()), semesterName = "2026-2027 第1学期")
        }
        assertEquals(listOf("2026" to "3"), tried)
        assertEquals("2026-2027 第1学期", result?.semesterName)
    }

    @Test
    fun allEmptyReturnsFirstEmptyResult() = runBlocking {
        val result = TimetableSemester.firstWithCourses(listOf("2026" to "3", "2026" to "12")) { _, term ->
            TimetableFetchResult(semesterName = "第$term 学期")
        }
        assertEquals("第3 学期", result?.semesterName)
        assertTrue(result?.courses?.isEmpty() == true)
    }

    private fun course() = RawCourse(
        name = "高等数学",
        teacher = "张老师",
        room = "1教101",
        campus = "",
        dayOfWeek = 1,
        startSection = 1,
        endSection = 2,
        weeksRaw = "1-16周"
    )

    @Test
    fun labelUsesOptionText() {
        val doc = page()
        assertEquals("2026-2027 第1学期", TimetableSemester.label(doc, "2026", "3"))
        assertEquals("2026-2027 第2学期", TimetableSemester.label(doc, "2026", "12"))
    }
}
