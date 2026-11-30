package com.zhixing.timetable.network

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** 只输出状态码和固定原因，不把服务器HTML、地址或堆栈直接展示给用户。 */
object JwglErrors {
    fun credentialRejected(): String =
        "教务系统登录失败，可能是学校已更新密码。请到“设置 → 教务账号 → 更新教务密码”重新验证"

    fun http(code: Int): String {
        val reason = when (code) {
            500 -> "内部错误"
            502 -> "网关异常"
            503 -> "服务暂不可用"
            504 -> "网关超时"
            429 -> "请求过于频繁"
            403 -> "访问受限"
            404 -> "页面不存在"
            else -> "请求异常"
        }
        return "教务系统返回 $code（$reason），请稍后再试"
    }

    fun checkBody(body: String) {
        val text = body.trimStart()
        if (text.isBlank()) throw JwglException("教务系统返回空内容，请稍后再试")
        // 部分代理把错误页面以200返回，仅识别明确的错误页标题，避免误判正常页面脚本。
        val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(text)?.groupValues?.get(1).orEmpty()
        val code = Regex("\\b(500|502|503|504|429|403|404)\\b").find(title)?.value?.toIntOrNull()
        if (code != null) throw JwglException(http(code))
        if (Regex("bad gateway|service unavailable|internal server error|gateway time.?out|系统维护|系统异常|服务不可用", RegexOption.IGNORE_CASE).containsMatchIn(title))
            throw JwglException("教务系统返回服务异常页面，请稍后再试")
    }

    fun message(error: Exception): String = when (error) {
        is JwglException -> error.message ?: "教务系统返回异常，请稍后再试"
        is SocketTimeoutException -> "教务系统响应超时，请稍后再试"
        is UnknownHostException -> "暂时无法连接教务系统，请检查网络或稍后再试"
        is IOException -> "与教务系统的连接中断，请检查网络或稍后再试"
        else -> "教务系统请求未完成，请稍后再试"
    }
}
