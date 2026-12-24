package com.zhixing.timetable.network

import com.zhixing.timetable.SyncException
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** 只输出状态码和明确原因，不把服务器HTML、地址或堆栈直接展示给用户。 */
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
        if (text.isBlank()) throw JwglException("教务系统返回空内容，请稍后再试", JwglErrorCode.SERVER_RESPONSE)
        // 部分代理把错误页面以200返回，仅识别明确的错误页标题，避免误判正常页面脚本。
        val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .find(text)?.groupValues?.get(1).orEmpty()
        val code = Regex("\\b(500|502|503|504|429|403|404)\\b").find(title)?.value?.toIntOrNull()
        if (code != null) throw JwglException(http(code), JwglErrorCode.HTTP)
        if (Regex("bad gateway|service unavailable|internal server error|gateway time.?out|系统维护|系统异常|服务不可用", RegexOption.IGNORE_CASE).containsMatchIn(title))
            throw JwglException("教务系统返回服务异常页面，请稍后再试", JwglErrorCode.SERVER_RESPONSE)
    }

    fun codeOf(error: Exception): JwglErrorCode = when (error) {
        is JwglException -> error.code
        is SyncException -> error.code
        is SocketTimeoutException -> JwglErrorCode.TIMEOUT
        is IOException -> JwglErrorCode.NETWORK
        else -> JwglErrorCode.GENERAL
    }

    fun message(error: Exception): String = when (error) {
        is JwglException -> error.message?.takeIf { it.isNotBlank() } ?: "教务系统返回异常，请稍后再试"
        is SyncException -> error.message?.takeIf { it.isNotBlank() } ?: "教务系统请求未完成，请稍后再试"
        is SocketTimeoutException -> "教务系统响应超时，请稍后再试"
        is UnknownHostException -> "无法解析教务系统域名，请检查 Wi-Fi 或移动数据是否已联网后重试"
        is ConnectException -> "教务服务器拒绝了连接（可能正在维护或重启），请稍后再试"
        is SSLException -> "教务系统安全连接校验失败，请检查手机系统时间或稍后再试"
        is SocketException, is EOFException -> "与教务系统的连接被意外中断，请稍后重试"
        is IOException -> "网络请求失败，请检查网络或稍后再试"
        else -> {
            val raw = error.message?.trim().orEmpty()
            val readable = raw.isNotEmpty() &&
                raw.length <= 80 &&
                !raw.contains("http://", ignoreCase = true) &&
                !raw.contains("https://", ignoreCase = true) &&
                !raw.contains('\n') &&
                !raw.contains("Exception:")
            if (readable) raw else "教务系统请求未完成，请稍后再试"
        }
    }

    fun toSyncException(error: Exception): SyncException = when (error) {
        is SyncException -> error
        is JwglException -> SyncException(
            message = error.message?.takeIf { it.isNotBlank() } ?: "教务系统返回异常，请稍后再试",
            code = error.code,
            passwordReset = error.passwordReset
        )
        else -> SyncException(message(error), codeOf(error))
    }
}
