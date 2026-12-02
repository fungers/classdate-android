package com.zhixing.timetable.network

import org.json.JSONObject
import org.jsoup.Jsoup
import java.time.LocalDate

data class GradeOverview(
    val items: List<GradeItem>,
    val currentYear: String,
    val currentTerm: String,
    val coursesLoaded: Boolean
)

/** 当前学期课表只用于补充未出分课程，不把无排课解释为没有选课。 */
object GradeOverviewParser {
    fun currentAcademicYear(today: LocalDate = LocalDate.now()): String =
        (if (today.monthValue >= 8) today.year else today.year - 1).toString()

    fun semester(html: String): Pair<String, String> {
        val doc = Jsoup.parse(html)
        val year = doc.selectFirst("select#xnm option[selected]")?.attr("value").orEmpty()
            .takeIf { it.toIntOrNull() != null } ?: currentAcademicYear()
        val term = doc.selectFirst("select#xqm option[selected]")?.attr("value").orEmpty()
            .takeIf { it in setOf("3", "12", "16") }
            ?: if (LocalDate.now().monthValue in 2..7) "12" else "3"
        return year to term
    }

    fun pendingCourses(body: String, year: String, term: String): List<GradeItem> {
        val root = JSONObject(body)
        val lists = listOf("kbList", "sjkList", "jxhjkcList")
        if (lists.none { root.optJSONArray(it) != null }) throw JwglException("教务系统返回的未出分课程数据格式异常，请稍后再试")
        val courses = mutableListOf<GradeItem>()
        lists.forEach { key ->
            val rows = root.optJSONArray(key) ?: return@forEach
            for (index in 0 until rows.length()) {
                val row = rows.optJSONObject(index) ?: continue
                fun value(key: String) = if (row.isNull(key)) "" else row.optString(key).trim()
                val name = value("kcmc")
                if (name.isBlank()) continue
                // 实践课没有xnm/xqm，使用本次请求的学年学期；不依赖服务器的日历year字段。
                courses += GradeItem(name, "未出分", value("xf"), "", year, term,
                    value("kcxzmc"), "", value("kch_id").ifBlank { value("kch") })
            }
        }
        return merge(emptyList(), courses)
    }

    private fun sameCourse(a: GradeItem, b: GradeItem): Boolean {
        if (a.year != b.year || a.term != b.term) return false
        return if (a.courseId.isNotBlank() && b.courseId.isNotBlank()) a.courseId == b.courseId
        else a.name.filterNot(Char::isWhitespace) == b.name.filterNot(Char::isWhitespace)
    }

    /** 保留所有正式成绩和补考记录，补充的同名课表条目按学期去重。 */
    fun merge(grades: List<GradeItem>, courses: List<GradeItem>): List<GradeItem> {
        val result = grades.toMutableList()
        courses.forEach { course -> if (result.none { sameCourse(it, course) }) result += course }
        return result
    }
}

enum class GradeSort { SCORE_DESC, SEMESTER }

object GradeOrdering {
    private fun rank(grade: GradeItem): Double? = grade.score.toDoubleOrNull()?.takeIf { it.isFinite() }
        ?: when (grade.score) {
            "优秀", "优" -> 95.0
            "良好", "良" -> 85.0
            "中等", "中" -> 75.0
            "及格" -> 65.0
            "合格", "通过" -> 60.0
            "不及格", "不合格", "未通过" -> 0.0
            else -> null
        }

    fun sorted(items: List<GradeItem>, sort: GradeSort): List<GradeItem> {
        val semester = compareByDescending<GradeItem> { it.year }.thenByDescending { it.term.toIntOrNull() ?: 0 }.thenBy { it.name }
        return items.sortedWith(if (sort == GradeSort.SEMESTER) semester else
            compareBy<GradeItem> { rank(it) == null }.thenByDescending { rank(it) }.then(semester))
    }
}

data class GradeSummary(
    val earnedCredits: Double,
    val weightedGpa: Double?,
    val failedCount: Int,
    val publishedCount: Int,
    val pendingCount: Int
)

/**
 * 成绩汇总（本地估算）：
 * - 按「课程标识（缺失则去空白课名）+ 学年学期」合并正考与补考记录，避免同一门课补考后重复加学分或仍算挂科；
 * - 已修学分仅累加通过的课程；均绩估算 = Σ(学分 × 绩点) / Σ学分，仅纳入有效数值学分和绩点。
 */
object GradeSummarizer {
    private fun courseKey(item: GradeItem): String {
        val id = item.courseId.trim().ifBlank { item.name.filterNot(Char::isWhitespace) }
        return "${item.year}|${item.term}|$id"
    }

    fun summarize(items: List<GradeItem>): GradeSummary {
        val published = items.filter { !it.unpublished }
        val pendingCount = items.size - published.size
        if (published.isEmpty()) {
            return GradeSummary(0.0, null, 0, 0, pendingCount)
        }

        // 同课多次考试（如正考+补考）取最佳结果：优先通过，其次绩点更高
        val bestByCourse = published.groupBy(::courseKey).values.map { records ->
            records.maxWith(
                compareBy<GradeItem> { !it.failed }
                    .thenBy { it.gradePoint.toDoubleOrNull()?.takeIf(Double::isFinite) ?: -1.0 }
                    .thenBy { it.score.toDoubleOrNull()?.takeIf(Double::isFinite) ?: -1.0 }
            )
        }

        var earnedCredits = 0.0
        var gpaCreditSum = 0.0
        var gpaWeightedSum = 0.0
        var failedCount = 0

        bestByCourse.forEach { item ->
            val credits = item.credits.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
            val gp = item.gradePoint.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
            if (item.failed) {
                failedCount++
            } else if (credits != null) {
                earnedCredits += credits
            }
            if (credits != null && gp != null) {
                gpaCreditSum += credits
                gpaWeightedSum += credits * gp
            }
        }

        val weightedGpa = if (gpaCreditSum > 0.0) gpaWeightedSum / gpaCreditSum else null
        return GradeSummary(
            earnedCredits = earnedCredits,
            weightedGpa = weightedGpa,
            failedCount = failedCount,
            publishedCount = published.size,
            pendingCount = pendingCount
        )
    }
}
