package com.zhixing.timetable.network

import org.jsoup.nodes.Document
import java.time.LocalDate

/**
 * 课表该查哪个学年学期。
 *
 * 学校页面上「学期」的默认选中项不一定是当前学期，有时会停在「第 2 学期」或上一个学年，
 * 照着它查就会得到一份空课表。所以先按日期算出当前学期，查不到再依次换其他组合。
 */
object TimetableSemester {

    /** 秋季学期（9 月开学）：正方 xqm = 3 */
    const val AUTUMN = "3"

    /** 春季学期（2 月开学）：正方 xqm = 12 */
    const val SPRING = "12"

    /** 8 月之后算新学年 */
    fun academicYear(today: LocalDate): String =
        if (today.monthValue >= 8) today.year.toString() else (today.year - 1).toString()

    /** 2—7 月是春季学期，其余月份按秋季学期查 */
    fun term(today: LocalDate): String =
        if (today.monthValue in 2..7) SPRING else AUTUMN

    fun otherTerm(term: String): String = if (term == SPRING) AUTUMN else SPRING

    /**
     * 按优先级列出要试的「学年 to 学期」：
     * 1. 按日期算出的当前学年学期；
     * 2. 同一学年的另一个学期；
     * 3. 页面默认选中的组合；
     * 4. 页面里出现过的其他学年 + 当前学期。
     */
    fun candidates(document: Document, today: LocalDate): List<Pair<String, String>> {
        val year = academicYear(today)
        val term = term(today)
        val result = linkedSetOf(year to term, year to otherTerm(term))

        val selectedYear = document.selectFirst("select#xnm option[selected]")?.attr("value")?.trim().orEmpty()
        val selectedTerm = document.selectFirst("select#xqm option[selected]")?.attr("value")?.trim().orEmpty()
        if (selectedYear.isNotBlank() || selectedTerm.isNotBlank()) {
            val selected = selectedYear.ifBlank { year } to selectedTerm.ifBlank { term }
            result += selected
            result += selected.first to otherTerm(selected.second)
        }

        document.select("select#xnm option").forEach { option ->
            val value = option.attr("value").trim()
            if (value.isNotBlank() && value != year) result += value to term
        }
        return result.toList()
    }

    /**
     * 依次查候选学年学期，返回第一份有课的结果；全空时返回第一份空结果，交给上层提示。
     */
    suspend fun firstWithCourses(
        candidates: List<Pair<String, String>>,
        fetch: suspend (year: String, term: String) -> TimetableFetchResult
    ): TimetableFetchResult? {
        var firstEmpty: TimetableFetchResult? = null
        for ((year, term) in candidates) {
            val result = fetch(year, term)
            if (result.courses.isNotEmpty()) return result
            if (firstEmpty == null) firstEmpty = result
        }
        return firstEmpty
    }

    /** 「2026-2027 第1学期」这种给页面看的学期名 */
    fun label(document: Document, year: String, term: String): String {
        val yearText = document.selectFirst("select#xnm option[value=\"$year\"]")
            ?.text()?.trim().orEmpty().ifBlank { year }
        val termText = document.selectFirst("select#xqm option[value=\"$term\"]")
            ?.text()?.trim().orEmpty().ifBlank { if (term == SPRING) "2" else "1" }
        return "$yearText 第${termText}学期"
    }
}
