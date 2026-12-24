package com.zhixing.timetable.network

/** 单条密码复杂度规则的校验状态 */
data class PasswordRuleCheck(
    val key: String,
    val text: String,
    val pass: Boolean
)

/** 密码校验与强度评分结果 */
data class PasswordValidationResult(
    val ok: Boolean,
    val score: Int,
    val label: String,
    val message: String,
    val rules: List<PasswordRuleCheck>
)

/**
 * 教务账号密码归一化与复杂度校验（纯 Kotlin，无 Android 依赖）。
 * 规则 1:1 对齐学校正方教务 jquery.utils.strength.min.js。
 */
object PasswordPolicy {

    private val KEYBOARD_SHIFT_ROWS = listOf(
        listOf('!', '@', '#', '$', '%', '^', '&', '*', '(', ')', '_', '+'),
        listOf('q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p', '{', '}', '|'),
        listOf('a', 's', 'd', 'f', 'g', 'h', 'j', 'k', 'l', ':', '"'),
        listOf('z', 'x', 'c', 'v', 'b', 'n', 'm', '<', '>', '?')
    )

    private val KEYBOARD_BASE_ROWS = listOf(
        listOf('1', '2', '3', '4', '5', '6', '7', '8', '9', '0', '-', '='),
        listOf('q', 'w', 'e', 'r', 't', 'y', 'u', 'i', 'o', 'p', '[', ']', '\\'),
        listOf('a', 's', 'd', 'f', 'g', 'h', 'j', 'k', 'l', ';', '\''),
        listOf('z', 'x', 'c', 'v', 'b', 'n', 'm', ',', '.', '/')
    )

    private val ZERO_WIDTH_REGEX = Regex("[\\u200b-\\u200d\\ufeff]")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val WEAK_DIGITS_X_REGEX = Regex("^(\\d{5})([xX])$")

    /** 去掉零宽字符与空白，并把全角数字转为半角。 */
    fun normalizeStudentId(text: String): String {
        val cleaned = text.replace(ZERO_WIDTH_REGEX, "")
        val sb = StringBuilder(cleaned.length)
        for (ch in cleaned) {
            if (ch in '\uff10'..'\uff19') {
                sb.append((ch.code - 0xfee0).toChar())
            } else {
                sb.append(ch)
            }
        }
        return sb.toString().replace(WHITESPACE_REGEX, "")
    }

    /** 去掉零宽字符、全角转半角并 trim 首尾空白。 */
    fun normalizePassword(text: String): String {
        val cleaned = text.replace(ZERO_WIDTH_REGEX, "")
        val sb = StringBuilder(cleaned.length)
        for (ch in cleaned) {
            when {
                ch in '\uff01'..'\uff5e' -> sb.append((ch.code - 0xfee0).toChar())
                ch == '\u3000' -> sb.append(' ')
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim()
    }

    /** 检测是否包含键盘横排或竖排连续 3 位字符（正反序均判定为命中）。 */
    fun hasKeyboardSequence(text: String): Boolean {
        val lower = text.lowercase()
        if (lower.length < 3) return false
        val ys = IntArray(lower.length)
        val xs = IntArray(lower.length) { -1 }

        for (c in lower.indices) {
            val ch = lower[c]
            ys[c] = 0
            xs[c] = -1
            for (i in KEYBOARD_SHIFT_ROWS.indices) {
                val row = KEYBOARD_SHIFT_ROWS[i]
                for (j in row.indices) {
                    if (ch == row[j]) {
                        ys[c] = i
                        xs[c] = j
                    }
                }
            }
            if (xs[c] != -1) continue
            for (i in KEYBOARD_BASE_ROWS.indices) {
                val row = KEYBOARD_BASE_ROWS[i]
                for (j in row.indices) {
                    if (ch == row[j]) {
                        ys[c] = i
                        xs[c] = j
                    }
                }
            }
        }

        for (c in 1 until lower.length - 1) {
            if (xs[c - 1] < 0 || xs[c] < 0 || xs[c + 1] < 0) continue
            if (ys[c - 1] == ys[c] && ys[c] == ys[c + 1]) {
                if ((xs[c - 1] + 1 == xs[c] && xs[c] + 1 == xs[c + 1]) ||
                    (xs[c + 1] + 1 == xs[c] && xs[c] + 1 == xs[c - 1])
                ) {
                    return true
                }
            } else if (xs[c - 1] == xs[c] && xs[c] == xs[c + 1]) {
                if ((ys[c - 1] + 1 == ys[c] && ys[c] + 1 == ys[c + 1]) ||
                    (ys[c + 1] + 1 == ys[c] && ys[c] + 1 == ys[c - 1])
                ) {
                    return true
                }
            }
        }
        return false
    }

    private fun charKindsMask(text: String): Int {
        var mask = 0
        for (ch in text) {
            val code = ch.code
            mask = mask or when {
                code in 48..57 -> 1
                code in 65..90 -> 2
                code in 97..122 -> 4
                else -> 8
            }
        }
        return mask
    }

    fun validate(
        password: String,
        sfcyxmmkl: String = "1",
        minLength: Int = 8,
        maxLength: Int = 16,
        username: String = ""
    ): PasswordValidationResult {
        val flag = sfcyxmmkl.ifBlank { "1" }
        val min = if (minLength > 0) minLength else 8
        val max = if (maxLength > 0) maxLength else if (flag == "2") 15 else 16
        val account = normalizeStudentId(username).lowercase()
        val mask = charKindsMask(password)

        if (flag == "1") {
            val lenOk = password.length in min..max
            val typesOk = mask == 15
            val noAccountOk = account.isEmpty() || !password.lowercase().contains(account)
            val noKeyboardOk = password.isNotEmpty() && !hasKeyboardSequence(password)
            val rules = listOf(
                PasswordRuleCheck("length", "长度在 $min-$max 位之间", lenOk),
                PasswordRuleCheck("types", "同时包含数字、大写字母、小写字母和符号", typesOk),
                PasswordRuleCheck("noAccount", "不能包含学号", password.isNotEmpty() && noAccountOk),
                PasswordRuleCheck("noKeyboard", "不能包含键盘连续 3 位字符（如 123、qwe）", noKeyboardOk)
            )
            val passed = rules.count { it.pass }
            val ok = lenOk && typesOk && noAccountOk && noKeyboardOk
            val message = when {
                password.isEmpty() -> "请输入新密码"
                !lenOk -> "新密码长度需在 $min-$max 位之间"
                !noAccountOk -> "新密码不能包含学号"
                !noKeyboardOk -> "新密码不能包含键盘连续 3 位字符（如 123、qwe、asd）"
                !typesOk -> "新密码需同时包含数字、大写字母、小写字母和特殊符号"
                else -> ""
            }
            val score = when {
                password.isEmpty() -> 0
                ok -> 4
                else -> passed.coerceIn(1, 3)
            }
            val label = when {
                password.isEmpty() -> ""
                ok -> "强"
                passed >= 3 -> "中"
                else -> "弱"
            }
            return PasswordValidationResult(ok, score, label, message, rules)
        }

        if (flag == "2") {
            val lenOk = password.length in 8..15
            val typesOk = (mask and 7) == 7
            val rules = listOf(
                PasswordRuleCheck("length", "长度在 8-15 位之间", lenOk),
                PasswordRuleCheck("types", "同时包含数字、大写字母和小写字母", typesOk)
            )
            val ok = lenOk && typesOk
            val message = when {
                password.isEmpty() -> "请输入新密码"
                !lenOk -> "新密码长度需在 8-15 位之间"
                !typesOk -> "新密码需同时包含数字、大写字母和小写字母"
                else -> ""
            }
            val score = if (password.isEmpty()) 0 else if (ok) 4 else 1
            val label = if (password.isEmpty()) "" else if (ok) "强" else "弱"
            return PasswordValidationResult(ok, score, label, message, rules)
        }

        val lenOk = password.length >= 6
        val weakOk = !WEAK_DIGITS_X_REGEX.matches(password) && password != "zfsoft123"
        var kinds = 0
        var m = mask
        repeat(4) {
            if ((m and 1) != 0) kinds++
            m = m ushr 1
        }
        val ok = lenOk && weakOk && kinds >= 2
        val rules = listOf(
            PasswordRuleCheck("length", "长度至少 6 位", lenOk),
            PasswordRuleCheck("types", "包含至少 2 种字符类型", kinds >= 2 && weakOk)
        )
        val message = when {
            password.isEmpty() -> "请输入新密码"
            !lenOk -> "新密码长度至少 6 位"
            !weakOk || kinds < 2 -> "新密码过于简单，请混合使用字母和数字"
            else -> ""
        }
        val score = if (password.isEmpty()) 0 else kinds.coerceIn(1, 4)
        val label = when {
            password.isEmpty() -> ""
            kinds >= 3 -> "强"
            kinds >= 2 -> "中"
            else -> "弱"
        }
        return PasswordValidationResult(ok, score, label, message, rules)
    }
}
