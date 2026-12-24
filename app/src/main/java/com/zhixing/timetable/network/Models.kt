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

/** 教务交互错误类型 */
enum class JwglErrorCode {
    GENERAL,
    BAD_CREDENTIAL,
    PASSWORD_CHANGE_REQUIRED,
    EVALUATION_REQUIRED,
    ACCOUNT_ACTION_REQUIRED,
    JWGL_BLOCKED,
    SESSION_EXPIRED,
    CHANGE_PWD_INVALID,
    CHANGE_PWD_FAILED,
    HTTP,
    SERVER_RESPONSE,
    NETWORK,
    TIMEOUT
}

/** 教务强制改密 / 改密页解析出的上下文与密码规则 */
data class PasswordResetInfo(
    val reason: String = "",
    val studentName: String = "",
    val username: String = "",
    val action: String = "/jwglxt/xtgl/mmgl_xgRsaMm.html",
    val mmsfjm: String = "1",
    val sfcyxmmkl: String = "1",
    val minLength: Int = 8,
    val maxLength: Int = 16,
    val referer: String = "${JwglxtClient.DEFAULT_BASE_URL}/xtgl/index_initMenu.html"
)

/** 教务改密请求结果 */
data class PasswordChangeResult(
    val ok: Boolean,
    val message: String,
    val studentName: String = ""
)

/** 教务交互过程中的业务异常（账号密码错误、会话失效、强制改密等） */
class JwglException(
    message: String,
    val code: JwglErrorCode = JwglErrorCode.GENERAL,
    val passwordReset: PasswordResetInfo? = null
) : Exception(message)
