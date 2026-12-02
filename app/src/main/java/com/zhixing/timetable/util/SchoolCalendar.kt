package com.zhixing.timetable.util

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 一个学期的周次编排：从 start 那个周一开始算第 1 周，共 weeks 周。
 */
data class CalendarTerm(
    val name: String,
    val start: LocalDate,
    val weeks: Int
) {
    val end: LocalDate get() = start.plusWeeks(weeks.toLong()).minusDays(1)

    fun weekStart(week: Int): LocalDate = start.plusWeeks((week - 1).toLong())

    fun weekEnd(week: Int): LocalDate = weekStart(week).plusDays(6)

    fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)

    /** date 落在这个学期里时返回第几周（从 1 开始），否则 null。 */
    fun weekOf(date: LocalDate): Int? =
        if (contains(date)) (ChronoUnit.DAYS.between(start, date) / 7).toInt() + 1 else null
}

/** 寒暑假，同样是整周发布。 */
data class CalendarBreak(
    val name: String,
    val start: LocalDate,
    val end: LocalDate
) {
    val weeks: Int get() = ((ChronoUnit.DAYS.between(start, end) + 1) / 7).toInt()

    fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)
}

/**
 * 一个学年的校历：第一学期、寒假、第二学期、暑假依次排列。
 */
data class AcademicCalendar(
    val id: String,
    val label: String,
    val firstTerm: CalendarTerm,
    val winterBreak: CalendarBreak,
    val secondTerm: CalendarTerm,
    val summerBreak: CalendarBreak
) {
    val terms: List<CalendarTerm> get() = listOf(firstTerm, secondTerm)

    val startDate: LocalDate get() = firstTerm.start

    val endDate: LocalDate get() = summerBreak.end

    fun contains(date: LocalDate): Boolean = !date.isBefore(startDate) && !date.isAfter(endDate)

    fun termOf(date: LocalDate): CalendarTerm? = terms.firstOrNull { it.contains(date) }

    fun weekOf(date: LocalDate): Int? = termOf(date)?.weekOf(date)
}

/**
 * 学校发布的校历，数据来自 https://www.gxvnu.edu.cn/xl.htm 上每年的校历文件。
 * 新的学年发布后在这里补一条。
 */
object SchoolCalendars {

    /** 新学年排前面。 */
    val ALL: List<AcademicCalendar> = listOf(
        AcademicCalendar(
            id = "2026-2027",
            label = "2026—2027",
            firstTerm = CalendarTerm("第 1 学期", LocalDate.of(2026, 8, 31), 19),
            winterBreak = CalendarBreak("寒假", LocalDate.of(2027, 1, 11), LocalDate.of(2027, 2, 21)),
            secondTerm = CalendarTerm("第 2 学期", LocalDate.of(2027, 2, 22), 19),
            summerBreak = CalendarBreak("暑假", LocalDate.of(2027, 7, 5), LocalDate.of(2027, 8, 29))
        ),
        AcademicCalendar(
            id = "2025-2026",
            label = "2025—2026",
            firstTerm = CalendarTerm("第 1 学期", LocalDate.of(2025, 9, 8), 19),
            winterBreak = CalendarBreak("寒假", LocalDate.of(2026, 1, 19), LocalDate.of(2026, 3, 8)),
            secondTerm = CalendarTerm("第 2 学期", LocalDate.of(2026, 3, 9), 19),
            summerBreak = CalendarBreak("暑假", LocalDate.of(2026, 7, 20), LocalDate.of(2026, 9, 6))
        )
    )

    /** 包含这一天的学年；两个学年的假期有重叠时，取较新的那个。 */
    fun forDate(date: LocalDate): AcademicCalendar =
        ALL.firstOrNull { it.contains(date) } ?: ALL.first()

    /** 按教务学期名（如「2026-2027 第1学期」）查找内置校历里对应的学期。 */
    fun termForSemesterName(semesterName: String?): CalendarTerm? {
        if (semesterName.isNullOrBlank()) return null
        val yearMatch = Regex("(\\d{4})\\s*[-—–~]\\s*(\\d{4})").find(semesterName)
        val startYear = yearMatch?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("(\\d{4})").find(semesterName)?.groupValues?.get(1)?.toIntOrNull()
            ?: return null
        val id = "$startYear-${startYear + 1}"
        val calendar = ALL.firstOrNull { it.id == id } ?: return null
        val term = Regex("第\\s*([12一二])\\s*学期").find(semesterName)?.groupValues?.get(1)
        return when (term) {
            "2", "二" -> calendar.secondTerm
            "1", "一" -> calendar.firstTerm
            else -> null
        }
    }
}
