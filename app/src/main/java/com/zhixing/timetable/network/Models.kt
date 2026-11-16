package com.zhixing.timetable.network

/**
 * 教务课表解析出的原始课程（还未写入数据库）。
 */
data class RawCourse(
    val name: String,
    val teacher: String,
    val room: String,
    val campus: String,
    val dayOfWeek: Int,
    val startSection: Int,
    val endSection: Int,
    val weeksRaw: String
)

/**
 * 一次课表抓取的完整结果。
 */
data class TimetableFetchResult(
    val courses: List<RawCourse> = emptyList(),
    val studentName: String = "",
    val studentNo: String = "",
    val className: String = "",
    val semesterName: String = ""
)

/**
 * 登录后的学生信息。
 */
data class StudentInfo(
    val studentName: String = "",
    val studentNo: String = "",
    val className: String = ""
)

/** 教务交互过程中的业务异常（账号密码错误、会话失效等） */
class JwglException(message: String) : Exception(message)
