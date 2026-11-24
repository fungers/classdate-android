package com.zhixing.timetable.network

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

/**
 * 课表解析器：优先解析教务返回的 JSON（正方新版接口），
 * 若返回的是 HTML 课表表格，则用 Jsoup 兜底解析。
 */
object TimetableParser {

    /** 解析 JSON 课表（kbList 数组），格式异常时给出可读提示 */
    fun parseJson(json: String): TimetableFetchResult {
        return try {
            parseJsonInternal(json)
        } catch (e: JwglException) {
            throw e
        } catch (e: Exception) {
            throw JwglException("教务系统返回的课表数据格式异常，请稍后再试")
        }
    }

    private fun parseJsonInternal(json: String): TimetableFetchResult {
        val root = JSONObject(json)
        val xsxx: JSONObject? = root.optJSONObject("xsxx")

        val studentName = xsxx?.optString("XM").orEmpty()
        val studentNo = xsxx?.optString("XH").orEmpty().ifBlank { xsxx?.optString("XH_ID").orEmpty() }
        val className = xsxx?.optString("BJMC").orEmpty()

        val xnmc = xsxx?.optString("XNMC").orEmpty()
        val xqmmc = xsxx?.optString("XQMMC").orEmpty()
        val semesterName = buildString {
            if (xnmc.isNotBlank()) append(xnmc)
            if (xqmmc.isNotBlank()) {
                if (isNotEmpty()) append(' ')
                append("第").append(xqmmc).append("学期")
            }
        }

        val courses = mutableListOf<RawCourse>()
        val kbList: JSONArray? = root.optJSONArray("kbList")
        if (kbList != null) {
            for (i in 0 until kbList.length()) {
                val item = kbList.optJSONObject(i) ?: continue
                val course = parseKbItem(item) ?: continue
                courses.add(course)
            }
        }

        // 去掉完全重复的条目（同一门课同一时间同一周次）
        val unique = courses.distinctBy {
            "${it.name}|${it.dayOfWeek}|${it.startSection}|${it.endSection}|${it.weeksRaw}|${it.room}"
        }

        return TimetableFetchResult(
            courses = unique,
            studentName = studentName,
            studentNo = studentNo,
            className = className,
            semesterName = semesterName
        )
    }

    /** 解析单条 kbList 记录 */
    private fun parseKbItem(item: JSONObject): RawCourse? {
        val name = item.optString("kcmc").trim()
        if (name.isBlank()) return null

        val day = item.optString("xqj").trim().toIntOrNull() ?: return null
        if (day !in 1..7) return null

        val sectionText = item.optString("jcs").trim()
            .ifBlank { item.optString("jc").trim() }
        val (start, end) = parseSections(sectionText) ?: return null

        val teacher = item.optString("xm").trim().ifBlank { item.optString("jsxm").trim() }
        val room = item.optString("cdmc").trim().ifBlank { "未排地点" }
        val campus = item.optString("xqmc").trim()
        val weeksRaw = item.optString("zcd").trim().ifBlank { "1-20周" }

        return RawCourse(
            name = name,
            teacher = teacher,
            room = room,
            campus = campus,
            dayOfWeek = day,
            startSection = start,
            endSection = end,
            weeksRaw = weeksRaw
        )
    }

    /** 从「1-3节」这类文本里取出起止节次 */
    private fun parseSections(text: String): Pair<Int, Int>? {
        val numbers = Regex("\\d+").findAll(text).map { it.value.toIntOrNull() ?: -1 }.toList()
        if (numbers.isEmpty()) return null
        val start = numbers[0]
        val end = numbers.getOrNull(1) ?: start
        if (start <= 0) return null
        return start to maxOf(start, end)
    }

    /**
     * HTML 课表兜底解析（部分学校/老版本教务返回的是表格）。
     * 表格结构：第一行是星期表头，之后每行对应一节课。
     */
    fun parseHtml(html: String): TimetableFetchResult {
        val doc: Document = Jsoup.parse(html)
        val table = doc.selectFirst("table#kbtable")
            ?: doc.selectFirst("table.kb")
            ?: doc.selectFirst("#kbtable")
        if (table == null) throw JwglException("教务系统返回的课表页面异常，请稍后再试")

        val courses = mutableListOf<RawCourse>()
        val rows = table.select("tr")
        var sectionIndex = 0
        for (row in rows) {
            val cells = row.select("td,th")
            if (cells.isEmpty()) continue
            // 表头行（包含“星期一”等）跳过
            val rowText = cells.joinToString("") { it.text() }
            if (rowText.contains("星期") || rowText.contains("节次") && cells.any { it.text().contains("星期") }) {
                continue
            }
            sectionIndex++
            for (day in 1..7) {
                val cell = cells.getOrNull(day) ?: continue
                parseHtmlCell(cell.text(), day, sectionIndex)?.let { courses.add(it) }
            }
        }

        return TimetableFetchResult(
            courses = courses.distinctBy { "${it.name}|${it.dayOfWeek}|${it.startSection}|${it.weeksRaw}|${it.room}" }
        )
    }

    /** 解析单个单元格里的文字，形如「课程名 教师 1-16周 教室」 */
    private fun parseHtmlCell(text: String, day: Int, section: Int): RawCourse? {
        val lines = text.split("\n", " ").map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        val name = lines.first()
        if (name.contains("未排")) return null
        val weeksLine = lines.firstOrNull { it.contains("周") } ?: ""
        val room = lines.lastOrNull { it.contains("教") || it.contains("楼") || it.contains("室") } ?: ""
        val teacher = lines.getOrNull(1)?.takeIf { it != weeksLine && it != room } ?: ""
        return RawCourse(
            name = name,
            teacher = teacher,
            room = room.ifBlank { "未排地点" },
            campus = "",
            dayOfWeek = day,
            startSection = section,
            endSection = section,
            weeksRaw = weeksLine.ifBlank { "1-20周" }
        )
    }
}
