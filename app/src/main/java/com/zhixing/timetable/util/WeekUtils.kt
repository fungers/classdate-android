package com.zhixing.timetable.util

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * 周次、日期相关工具方法。
 */
object WeekUtils {

    /** 总节次数，用于绘制课表网格 */
    const val TOTAL_SECTIONS = 11

    /**
     * 解析教务返回的周次文本，例如：
     * 「1-16周」「第8周」「1-5周,7-16周」「1-3周(单)」「4-6周(双)」「1周,18周」
     */
    fun parseWeeks(raw: String): List<Int> {
        if (raw.isBlank()) return emptyList()
        val result = sortedSetOf<Int>()
        val text = raw
            .replace("第", "")
            .replace("周", "")
            .replace("（", "(")
            .replace("）", ")")
            .replace("，", ",")
            .replace("、", ",")
            .replace("；", ",")
            .replace(";", ",")
            .replace(" ", "")

        text.split(",").forEach { part ->
            if (part.isBlank()) return@forEach
            var oddOnly = false
            var evenOnly = false
            var piece = part
            if (piece.contains("(单)")) {
                oddOnly = true
                piece = piece.replace("(单)", "")
            }
            if (piece.contains("(双)")) {
                evenOnly = true
                piece = piece.replace("(双)", "")
            }
            if (piece.contains("单周")) {
                oddOnly = true
                piece = piece.replace("单周", "")
            }
            if (piece.contains("双周")) {
                evenOnly = true
                piece = piece.replace("双周", "")
            }
            piece = piece.replace("(", "").replace(")", "")

            val range = piece.split("-")
            val start = range.getOrNull(0)?.trim()?.toIntOrNull() ?: return@forEach
            val end = if (range.size > 1) (range[1].trim().toIntOrNull() ?: start) else start
            if (end < start) return@forEach
            for (week in start..end) {
                if (oddOnly && week % 2 == 0) continue
                if (evenOnly && week % 2 != 0) continue
                result.add(week)
            }
        }
        return result.toList()
    }

    /** 周次集合转成数据库里存的字符串 */
    fun weeksToCsv(weeks: List<Int>): String = weeks.joinToString(",")

    /** 数据库字符串还原成周次集合 */
    fun csvToWeeks(csv: String): List<Int> {
        if (csv.isBlank()) return emptyList()
        return csv.split(",").mapNotNull { it.trim().toIntOrNull() }
    }

    /**
     * 把周次列表格式化为精确可读的文字，保留单双周与跳周，不再把 `1-15(单)` 误显示成 `1-15`。
     * 例如：[9] → "第 9 周"，[1..16] → "第 1-16 周"，[1,3,5,7] → "第 1-7 周(单)"，[1..5,7..16] → "第 1-5、7-16 周"。
     */
    fun formatWeeks(weeks: List<Int>, weeksRaw: String = ""): String {
        val sorted = weeks.distinct().sorted()
        if (sorted.isEmpty()) return weeksRaw.ifBlank { "未标注周次" }
        if (sorted.size == 1) return "第 ${sorted.first()} 周"

        // 整段都是等差步长 2 且长度 >= 3 时，直接标明单/双周
        if (sorted.size >= 3 && sorted.zipWithNext().all { (a, b) -> b - a == 2 }) {
            val tag = if (sorted.first() % 2 != 0) "(单)" else "(双)"
            return "第 ${sorted.first()}-${sorted.last()} 周$tag"
        }

        // 拆成连续区间与单双周区间，保持紧凑准确
        val parts = mutableListOf<String>()
        var i = 0
        while (i < sorted.size) {
            // 先尝试连续区间 (step == 1)
            var j = i
            while (j + 1 < sorted.size && sorted[j + 1] == sorted[j] + 1) j++
            if (j > i) {
                parts += "${sorted[i]}-${sorted[j]}"
                i = j + 1
                continue
            }
            // 再尝试纯单/双周子段 (step == 2，长度 >= 3)
            var k = i
            while (k + 1 < sorted.size && sorted[k + 1] == sorted[k] + 2) k++
            if (k - i >= 2) {
                val tag = if (sorted[i] % 2 != 0) "(单)" else "(双)"
                parts += "${sorted[i]}-${sorted[k]}$tag"
                i = k + 1
                continue
            }
            parts += "${sorted[i]}"
            i++
        }
        return "第 ${parts.joinToString("、")} 周"
    }

    /** 计算指定日期属于第几周 */
    fun weekOf(start: LocalDate, date: LocalDate = LocalDate.now()): Int {
        val days = ChronoUnit.DAYS.between(start, date)
        return if (days < 0) 1 else (days / 7).toInt() + 1
    }

    /** 某一周的周一 */
    fun weekStart(start: LocalDate, week: Int): LocalDate = start.plusWeeks((week - 1).toLong())

    /** 某一周的日期范围文字：11.16 - 11.22 */
    fun rangeLabel(start: LocalDate, week: Int): String {
        val s = weekStart(start, week)
        val e = s.plusDays(6)
        return String.format("%02d.%02d - %02d.%02d", s.monthValue, s.dayOfMonth, e.monthValue, e.dayOfMonth)
    }

    /** 某周某天的日期，形如 11/16 */
    fun dateLabel(start: LocalDate, week: Int, dayOfWeek: Int): String {
        val d = weekStart(start, week).plusDays((dayOfWeek - 1).toLong())
        return "${d.monthValue}/${d.dayOfMonth}"
    }

    fun weekdayShort(day: Int): String = when (day) {
        1 -> "一"
        2 -> "二"
        3 -> "三"
        4 -> "四"
        5 -> "五"
        6 -> "六"
        else -> "日"
    }

    fun weekdayFull(day: Int): String = when (day) {
        1 -> "周一"
        2 -> "周二"
        3 -> "周三"
        4 -> "周四"
        5 -> "周五"
        6 -> "周六"
        else -> "周日"
    }

    /**
     * 估算开学第一周周一：优先匹配内置校历中的精确开学日，
     * 匹配不到时按学期名（如「2026-2027 第1学期」）或当前月份估算（9 月 / 2 月开学）。
     */
    fun estimateSemesterStart(semesterName: String?, today: LocalDate = LocalDate.now()): LocalDate {
        SchoolCalendars.termForSemesterName(semesterName)?.let { return it.start }
        val year = Regex("(\\d{4})").find(semesterName ?: "")?.groupValues?.get(1)?.toIntOrNull()
        val term = Regex("第(\\d)学期").find(semesterName ?: "")?.groupValues?.get(1)?.toIntOrNull() ?: 1
        val base = when {
            year != null && term == 2 -> LocalDate.of(year + 1, 2, 20)
            year != null -> LocalDate.of(year, 9, 1)
            today.monthValue == 1 -> LocalDate.of(today.year - 1, 9, 1)
            today.monthValue in 2..7 -> LocalDate.of(today.year, 2, 20)
            else -> LocalDate.of(today.year, 9, 1)
        }
        return base.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
}
