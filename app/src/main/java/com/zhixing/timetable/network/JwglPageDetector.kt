package com.zhixing.timetable.network

import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup

/**
 * 正方教务 HTML 页面识别与拦截信息提取（纯 Kotlin + Jsoup）。
 */
object JwglPageDetector {

    private val RESET_ACTION_REGEX = Regex(
        "action\\s*=\\s*[\"'][^\"']*(?:mmgl_xgRsaMm|mmgl_xgMm)",
        RegexOption.IGNORE_CASE
    )
    private val PWD_PATH_REGEX = Regex("mmgl_|xgmm|xgMm|pwdmgr", RegexOption.IGNORE_CASE)
    private val PWD_VISIBLE_REGEX = Regex(
        "请重置密码|密码保持不变已超过规定时间|修改初始密码|强制修改密码|请先修改密码|弱密码.{0,20}修改|密码已过期.{0,20}修改"
    )
    private val EVAL_PATH_REGEX = Regex("xspjgl|xspj_", RegexOption.IGNORE_CASE)
    private val EVAL_VISIBLE_REGEX = Regex(
        "请评价并提交|未完成(?:学生|教学)?评价|教学质量评价|请先完成.*评价"
    )
    private val ACCOUNT_VISIBLE_REGEX = Regex(
        "请填写密保问题|请绑定手机号码|强制绑定手机|完善个人信息|请先阅读.*用户协议"
    )
    private val BLOCKED_VISIBLE_REGEX = Regex("警告提示|无权访问|访问受限|账号已锁定|已冻结")
    private val TIMETABLE_XNM_REGEX = Regex("<select[^>]*id=[\"']xnm[\"']", RegexOption.IGNORE_CASE)
    private val RESET_PREFIX_REGEX = Regex("^请重置密码[！!]?\\s*")

    fun isPasswordResetPage(html: String): Boolean {
        if (html.isBlank()) return false
        if (RESET_ACTION_REGEX.containsMatchIn(html)) return true
        if (html.contains("xgMmQz.js", ignoreCase = true)) return true
        val doc = Jsoup.parse(html)
        return doc.selectFirst("input[name=ymm]") != null && doc.selectFirst("input[name=nmm]") != null
    }

    fun isLoginPage(html: String): Boolean {
        if (html.isBlank() || isPasswordResetPage(html)) return false
        val doc = Jsoup.parse(html)
        val input = doc.selectFirst("input#yhm") ?: return false
        return input.attr("type").lowercase() != "hidden"
    }

    fun parsePasswordResetPage(html: String, finalUrl: String = ""): PasswordResetInfo {
        val doc = Jsoup.parse(html)
        val preReason = doc.selectFirst("pre.alert-warning")?.text()?.trim().orEmpty()
        val reason = preReason.ifBlank {
            doc.selectFirst(".alert-warning")?.text()?.trim()
                ?.replace(RESET_PREFIX_REGEX, "")
                ?.trim()
                .orEmpty()
        }
        val studentName = doc.selectFirst("input.form-control[disabled]")?.attr("value")?.trim().orEmpty()
        val action = (doc.selectFirst("form#ajaxForm") ?: doc.selectFirst("form[action*=mmgl_xg]"))
            ?.attr("action")?.trim().orEmpty()
            .ifBlank { "/jwglxt/xtgl/mmgl_xgRsaMm.html" }
        val username = doc.selectFirst("input#yhm")?.attr("value")?.trim()
            ?.ifBlank { doc.selectFirst("input#sessionUserKey")?.attr("value")?.trim().orEmpty() }
            ?: doc.selectFirst("input#sessionUserKey")?.attr("value")?.trim().orEmpty()
        val mmsfjm = doc.selectFirst("input#mmsfjm")?.attr("value")?.trim().orEmpty().ifBlank { "1" }
        val sfcyxmmkl = doc.selectFirst("input#sfcyxmmkl")?.attr("value")?.trim().orEmpty().ifBlank { "1" }
        val minLength = doc.selectFirst("input#min")?.attr("value")?.trim()?.toIntOrNull()
            ?.takeIf { it > 0 } ?: 8
        val maxLength = doc.selectFirst("input#max")?.attr("value")?.trim()?.toIntOrNull()
            ?.takeIf { it > 0 } ?: 16
        val referer = finalUrl.trim().ifBlank { "${JwglxtClient.DEFAULT_BASE_URL}/xtgl/index_initMenu.html" }

        return PasswordResetInfo(
            reason = reason,
            studentName = studentName,
            username = username,
            action = action,
            mmsfjm = mmsfjm,
            sfcyxmmkl = sfcyxmmkl,
            minLength = minLength,
            maxLength = maxLength,
            referer = referer
        )
    }

    fun urlPathOf(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return ""
        val noScheme = trimmed.replace(Regex("^https?://[^/?#]+", RegexOption.IGNORE_CASE), "")
        return noScheme.substringBefore('#').substringBefore('?').ifEmpty { "/" }
    }

    fun detectLoginBlock(url: String, html: String): JwglException? {
        if (html.isBlank() || isLoginPage(html)) return null
        val path = urlPathOf(url)
        val doc = Jsoup.parse(html)
        val title = doc.title().trim().take(30)
        doc.select("script, style").remove()
        val visible = doc.text().trim()

        if (isPasswordResetPage(html) ||
            PWD_PATH_REGEX.containsMatchIn(path) ||
            PWD_VISIBLE_REGEX.containsMatchIn(visible)
        ) {
            val pwdReset = parsePasswordResetPage(html, url)
            val msg = if (pwdReset.reason.isNotBlank()) {
                "教务系统提示：${pwdReset.reason} 请先修改教务密码后再试"
            } else {
                "教务系统要求先修改密码，请先修改教务密码后再试"
            }
            return JwglException(msg, JwglErrorCode.PASSWORD_CHANGE_REQUIRED, pwdReset)
        }
        if (EVAL_PATH_REGEX.containsMatchIn(path) || EVAL_VISIBLE_REGEX.containsMatchIn(visible)) {
            return JwglException(
                "教务系统要求先完成学生评教，请先打开教务网页完成评教并提交后再试",
                JwglErrorCode.EVALUATION_REQUIRED
            )
        }
        if (ACCOUNT_VISIBLE_REGEX.containsMatchIn(visible)) {
            return JwglException(
                "教务系统要求先完善账号信息，请先打开教务网页按提示处理后再试",
                JwglErrorCode.ACCOUNT_ACTION_REQUIRED
            )
        }
        if (BLOCKED_VISIBLE_REGEX.containsMatchIn("$title ${visible.take(200)}")) {
            return JwglException(
                "教务系统拦截了本次访问，请先打开教务网页确认账号状态后再试",
                JwglErrorCode.JWGL_BLOCKED
            )
        }
        return null
    }

    fun isHomePage(html: String): Boolean {
        if (html.isBlank() || isLoginPage(html) || isPasswordResetPage(html)) return false
        if (detectLoginBlock("", html) != null) return false
        return html.contains("教学管理信息服务平台") ||
            html.contains("index_initMenu") ||
            html.contains("initMenu")
    }

    fun isTimetableIndex(html: String): Boolean {
        if (html.isBlank() || isLoginPage(html) || isPasswordResetPage(html)) return false
        return TIMETABLE_XNM_REGEX.containsMatchIn(html)
    }

    fun extractPageHint(html: String): String {
        if (html.isBlank()) return ""
        val doc = Jsoup.parse(html)
        val selectors = listOf("pre.alert-warning", "div.alert", "p.error_title", "h1", "h2", "h3", "h4")
        for (selector in selectors) {
            val text = doc.selectFirst(selector)?.text()?.trim()?.take(60).orEmpty()
            if (text.isNotBlank() && text != "教学管理信息服务平台") {
                return text
            }
        }
        val title = doc.title().trim().take(60)
        return if (title.isNotBlank() && title != "教学管理信息服务平台") title else ""
    }

    fun parseChangePasswordResponse(body: String): Pair<Boolean, String> {
        val raw = body.trim()
        if (raw.isEmpty()) return false to "教务系统未返回修改结果，请稍后再试"
        if (isLoginPage(raw)) {
            throw JwglException("教务登录会话已失效，请重新提交", JwglErrorCode.SESSION_EXPIRED)
        }
        val text = try {
            when (val parsed = JSONTokener(raw).nextValue()) {
                is String -> parsed.trim()
                is Boolean -> if (parsed) "修改密码成功" else ""
                is JSONObject -> listOf("message", "msg", "info", "data")
                    .firstNotNullOfOrNull { key -> parsed.optString(key).trim().takeIf { it.isNotEmpty() } }
                    .orEmpty()
                else -> Jsoup.parse(raw).text().trim()
            }
        } catch (_: Exception) {
            Jsoup.parse(raw).text().trim()
        }
        return if (text.contains("成功")) {
            true to text
        } else {
            false to text.ifBlank { "密码修改未通过，请核对原密码和新密码后重试" }
        }
    }
}
