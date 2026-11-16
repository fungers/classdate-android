package com.zhixing.timetable

import android.content.Context
import android.content.SharedPreferences

/**
 * 轻量本地配置：账号、学期信息、主题、开学日期等。
 */
class AppPrefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("zhixing_prefs", Context.MODE_PRIVATE)

    var username: String
        get() = sp.getString(KEY_USERNAME, "") ?: ""
        set(value) = sp.edit().putString(KEY_USERNAME, value).apply()

    var password: String
        get() = sp.getString(KEY_PASSWORD, "") ?: ""
        set(value) = sp.edit().putString(KEY_PASSWORD, value).apply()

    var studentName: String
        get() = sp.getString(KEY_STUDENT_NAME, "") ?: ""
        set(value) = sp.edit().putString(KEY_STUDENT_NAME, value).apply()

    var className: String
        get() = sp.getString(KEY_CLASS_NAME, "") ?: ""
        set(value) = sp.edit().putString(KEY_CLASS_NAME, value).apply()

    var semesterName: String
        get() = sp.getString(KEY_SEMESTER_NAME, "") ?: ""
        set(value) = sp.edit().putString(KEY_SEMESTER_NAME, value).apply()

    /** 开学第一周周一 0 点的时间戳（毫秒），0 表示未设置 */
    var semesterStart: Long
        get() = sp.getLong(KEY_SEMESTER_START, 0L)
        set(value) = sp.edit().putLong(KEY_SEMESTER_START, value).apply()

    /** 主题：0 跟随系统，1 浅色，2 深色 */
    var themeMode: Int
        get() = sp.getInt(KEY_THEME_MODE, 0)
        set(value) = sp.edit().putInt(KEY_THEME_MODE, value).apply()

    /** 上次同步成功时间 */
    var lastSync: Long
        get() = sp.getLong(KEY_LAST_SYNC, 0L)
        set(value) = sp.edit().putLong(KEY_LAST_SYNC, value).apply()

    /** 是否已保存账号 */
    fun hasCredentials(): Boolean = username.isNotBlank() && password.isNotBlank()

    /** 清除登录态（保留课表缓存与设置） */
    fun clearCredentials() {
        sp.edit().remove(KEY_USERNAME).remove(KEY_PASSWORD).apply()
    }

    private companion object {
        const val KEY_USERNAME = "username"
        const val KEY_PASSWORD = "password"
        const val KEY_STUDENT_NAME = "student_name"
        const val KEY_CLASS_NAME = "class_name"
        const val KEY_SEMESTER_NAME = "semester_name"
        const val KEY_SEMESTER_START = "semester_start"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_LAST_SYNC = "last_sync"
    }
}
