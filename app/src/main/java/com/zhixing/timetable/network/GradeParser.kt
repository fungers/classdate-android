package com.zhixing.timetable.network

import org.json.JSONObject

data class GradeItem(
    val name: String,
    val score: String,
    val credits: String,
    val gradePoint: String,
    val year: String,
    val term: String,
    val nature: String,
    val exam: String,
    val courseId: String = ""
) {
    val unpublished: Boolean get() = score.trim() in setOf("", "未公布", "未出分", "暂无成绩", "待公布", "待录入", "--", "—")
    val level: GradeLevel get() {
        val numeric = score.toDoubleOrNull()
        return if (numeric != null) when {
            numeric >= 90 -> GradeLevel.EXCELLENT
            numeric >= 80 -> GradeLevel.GOOD
            numeric >= 60 -> GradeLevel.PASS
            else -> GradeLevel.FAIL
        } else when (score) {
            "优秀", "优" -> GradeLevel.EXCELLENT
            "良好", "良" -> GradeLevel.GOOD
            "中等", "中", "及格", "合格", "通过" -> GradeLevel.PASS
            "不及格", "不合格", "未通过" -> GradeLevel.FAIL
            else -> GradeLevel.NEUTRAL
        }
    }
    val yearLabel: String get() = year.toIntOrNull()?.let { "$it-${it + 1}" } ?: year
    val termLabel: String get() = when (term) {
        "3" -> "第一学期"
        "12" -> "第二学期"
        "16" -> "第三学期"
        else -> term
    }
    val failed: Boolean get() = level == GradeLevel.FAIL
}

enum class GradeLevel { EXCELLENT, GOOD, PASS, FAIL, NEUTRAL }

data class GradePage(val items: List<GradeItem>, val total: Int)

object GradeParser {
    fun parse(body: String): GradePage {
        val json = JSONObject(body)
        val rows = json.optJSONArray("items") ?: throw JwglException("教务系统未返回成绩列表，请稍后重试")
        fun value(row: JSONObject, key: String) = if (row.isNull(key)) "" else row.optString(key).trim()
        val items = (0 until rows.length()).map { index ->
            val row = rows.getJSONObject(index)
            GradeItem(
                name = value(row, "kcmc").ifBlank { "未命名课程" },
                score = value(row, "cj").ifBlank { "未公布" },
                credits = value(row, "xf"), gradePoint = value(row, "jd"),
                year = value(row, "xnm"), term = value(row, "xqm"),
                nature = value(row, "kcxzmc"), exam = value(row, "ksxz"),
                courseId = value(row, "kch_id").ifBlank { value(row, "kch") }
            )
        }
        return GradePage(items, json.optInt("totalCount", items.size).coerceAtLeast(items.size))
    }
}
