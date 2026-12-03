package com.zhixing.timetable

import android.content.Context
import android.content.SharedPreferences
import com.zhixing.timetable.util.SectionTime
import com.zhixing.timetable.util.SectionTimes
import org.json.JSONArray
import org.json.JSONObject

/** 本机保存的一个教务账号 */
data class SavedAccount(
    val studentId: String,
    val password: String,
    val name: String = "",
    val className: String = "",
    val lastUsed: Long = 0L
)

/**
 * 轻量本地配置：多账号、学期信息、主题、开学日期等。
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

    fun lastSyncFor(owner: String): Long = sp.getLong("last_sync_owner_$owner", 0L)

    fun timetableBaselineSemester(owner: String): String =
        sp.getString("timetable_baseline_semester_$owner", null)
            ?: if (username.trim() == owner && lastSyncFor(owner) > 0L) semesterName else ""

    fun recordTimetableBaseline(owner: String, semester: String) {
        sp.edit().putString("timetable_baseline_semester_$owner", semester).apply()
    }

    fun recordSync(owner: String, time: Long) {
        sp.edit().putLong(KEY_LAST_SYNC, time).putLong("last_sync_owner_$owner", time).apply()
    }

    fun lastAutoSyncAttempt(owner: String): Long = sp.getLong("auto_sync_attempt_$owner", 0L)

    fun markAutoSyncAttempt(owner: String, time: Long) {
        check(sp.edit().putLong("auto_sync_attempt_$owner", time).commit())
    }

    fun dailySyncAttempt(owner: String): String = sp.getString("daily_sync_attempt_$owner", "").orEmpty()

    fun markDailySyncAttempt(owner: String, date: String) {
        // 请求前同步落盘，进程被回收后也不会同一天反复登录教务。
        check(sp.edit().putString("daily_sync_attempt_$owner", date).commit())
    }

    fun migrateSyncTimestamp() {
        val owner = username.trim()
        if (owner.isNotBlank() && !sp.contains("last_sync_owner_$owner")) {
            sp.edit().putLong("last_sync_owner_$owner", lastSync).apply()
        }
    }

    /** 上次启动时的版本号，用来判断是不是刚更新完，从而清掉残留安装包 */
    var lastVersionName: String
        get() = sp.getString(KEY_LAST_VERSION, "") ?: ""
        set(value) = sp.edit().putString(KEY_LAST_VERSION, value).apply()

    /** 记住用户最近主动选择的手动添加类型，编辑已有记录仍以记录类型为准。 */
    var lastManualEntryIsEvent: Boolean
        get() = sp.getBoolean("last_manual_entry_is_event", false)
        set(value) = sp.edit().putBoolean("last_manual_entry_is_event", value).apply()

    /* ------------------------------------------------------ 课表外观与显示 */

    /** 是否显示周六的课 */
    var showSaturday: Boolean
        get() = sp.getBoolean(KEY_SHOW_SATURDAY, true)
        set(value) = sp.edit().putBoolean(KEY_SHOW_SATURDAY, value).apply()

    /** 是否显示周日的课 */
    var showSunday: Boolean
        get() = sp.getBoolean(KEY_SHOW_SUNDAY, true)
        set(value) = sp.edit().putBoolean(KEY_SHOW_SUNDAY, value).apply()

    /** 是否把其他周的课程也用浅色卡片显示出来 */
    var showOtherWeek: Boolean
        get() = sp.getBoolean(KEY_SHOW_OTHER_WEEK, false)
        set(value) = sp.edit().putBoolean(KEY_SHOW_OTHER_WEEK, value).apply()

    /** 各节课的起止时间，默认按学校作息表（每节 40 分钟） */
    var sectionTimes: List<SectionTime>
        get() = SectionTimes.decode(sp.getString(KEY_SECTION_TIMES, null))
        set(value) = sp.edit().putString(KEY_SECTION_TIMES, SectionTimes.encode(value)).apply()

    /** 字体大小倍数：0 标准、1 大（默认）、2 特大 */
    var fontScale: Float
        get() = sp.getFloat(KEY_FONT_SCALE, FONT_SCALE_DEFAULT)
        set(value) = sp.edit().putFloat(KEY_FONT_SCALE, value).apply()

    /** 上次关掉更新弹窗的日期（yyyy-MM-dd），同一天不再自动弹 */
    var updatePromptDate: String?
        get() = sp.getString(KEY_UPDATE_PROMPT_DATE, null)
        set(value) = sp.edit().putString(KEY_UPDATE_PROMPT_DATE, value).apply()

    /** 启动时是否自动检测更新，默认关闭；关闭后不再自动弹窗，但仍可从侧边栏或设置手动检查 */
    var autoCheckUpdate: Boolean
        get() = sp.getBoolean(KEY_AUTO_CHECK_UPDATE, false)
        set(value) = sp.edit().putBoolean(KEY_AUTO_CHECK_UPDATE, value).apply()

    /** 上课前提醒开关，默认开着 */
    var reminderEnabled: Boolean
        get() = sp.getBoolean(KEY_REMINDER_ENABLED, true)
        set(value) = sp.edit().putBoolean(KEY_REMINDER_ENABLED, value).apply()

    /** 上课前提前提醒分钟数：10 / 15 / 20（默认）/ 30 */
    var reminderLeadMinutes: Int
        get() = sp.getInt(KEY_REMINDER_LEAD_MINUTES, REMINDER_LEAD_DEFAULT)
            .takeIf { it in REMINDER_LEAD_OPTIONS } ?: REMINDER_LEAD_DEFAULT
        set(value) = sp.edit().putInt(
            KEY_REMINDER_LEAD_MINUTES,
            value.takeIf { it in REMINDER_LEAD_OPTIONS } ?: REMINDER_LEAD_DEFAULT
        ).apply()

    /** 流体云文案风格：0 倒计时（默认），1 上下课时间（同一状态文案不变） */
    var reminderStyle: Int
        get() = sp.getInt(KEY_REMINDER_STYLE, REMINDER_STYLE_COUNTDOWN)
            .takeIf { it == REMINDER_STYLE_COUNTDOWN || it == REMINDER_STYLE_ABSOLUTE }
            ?: REMINDER_STYLE_COUNTDOWN
        set(value) = sp.edit().putInt(
            KEY_REMINDER_STYLE,
            if (value == REMINDER_STYLE_ABSOLUTE) REMINDER_STYLE_ABSOLUTE else REMINDER_STYLE_COUNTDOWN
        ).apply()

    /** 已经排了闹钟的 requestCode 列表（逗号分隔），重排前先按它取消 */
    var pendingAlarmCodes: String
        get() = sp.getString(KEY_PENDING_ALARM_CODES, "") ?: ""
        set(value) = sp.edit().putString(KEY_PENDING_ALARM_CODES, value).apply()

    /** 移除某个账号时清理它的同步元数据 */
    fun clearAccountMeta(studentId: String) {
        val owner = studentId.trim()
        if (owner.isEmpty()) return
        sp.edit()
            .remove("last_sync_owner_$owner")
            .remove("timetable_baseline_semester_$owner")
            .remove("auto_sync_attempt_$owner")
            .remove("daily_sync_attempt_$owner")
            .apply()
    }

    /* -------------------------------------------------------- 学工系统账号 */

    /**
     * 学工系统（xgxt）登录账号。
     *
     * 和教务账号是两套独立体系，互不通用，所以这里不预填任何默认值，
     * 首次进入学工系统时由用户在页面里自己输入，登录成功后记住。
     */
    var xgxtUsername: String
        get() = sp.getString(KEY_XGXT_USERNAME, "").orEmpty()
        set(value) = sp.edit().putString(KEY_XGXT_USERNAME, value).apply()

    /** 学工系统密码，和教务密码不是一套 */
    val xgxtPassword: String
        get() = sp.getString(KEY_XGXT_PASSWORD, "").orEmpty()

    val xgxtHasCredentials: Boolean
        get() = xgxtUsername.isNotBlank() && xgxtPassword.isNotBlank()

    fun saveXgxtCredentials(username: String, password: String) {
        sp.edit().putString(KEY_XGXT_USERNAME, username).putString(KEY_XGXT_PASSWORD, password).apply()
    }

    fun clearXgxtCredentials() {
        sp.edit().remove(KEY_XGXT_USERNAME).remove(KEY_XGXT_PASSWORD).apply()
    }

    /* ------------------------------------------------------------ 多账号 */

    /** 已保存的账号，最近登录的排在前面 */
    fun accounts(): List<SavedAccount> {
        val raw = sp.getString(KEY_ACCOUNTS, null) ?: return migrateLegacyAccount()
        val list = try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("studentId").trim()
                if (id.isEmpty()) {
                    null
                } else {
                    SavedAccount(
                        studentId = id,
                        password = obj.optString("password"),
                        name = obj.optString("name"),
                        className = obj.optString("className"),
                        lastUsed = obj.optLong("lastUsed", 0L)
                    )
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
        return list.sortedWith(
            compareByDescending<SavedAccount> { it.lastUsed }.thenByDescending { it.studentId }
        )
    }

    fun findAccount(studentId: String): SavedAccount? =
        accounts().firstOrNull { it.studentId == studentId.trim() }

    /** 新增或更新一个账号（同一学号视为同一个） */
    fun saveAccount(account: SavedAccount) {
        val list = accounts().filterNot { it.studentId == account.studentId }.toMutableList()
        list.add(account)
        persistAccounts(list)
    }

    fun removeAccount(studentId: String) {
        persistAccounts(accounts().filterNot { it.studentId == studentId })
    }

    /** 切换到指定账号：把账号写入「当前登录」字段 */
    fun switchAccount(account: SavedAccount) {
        lastSync = lastSyncFor(account.studentId)
        username = account.studentId
        password = account.password
        if (account.name.isNotBlank()) studentName = account.name
        if (account.className.isNotBlank()) className = account.className
        saveAccount(account.copy(lastUsed = System.currentTimeMillis()))
    }

    private fun persistAccounts(list: List<SavedAccount>) {
        val arr = JSONArray()
        list.forEach { account ->
            arr.put(
                JSONObject().apply {
                    put("studentId", account.studentId)
                    put("password", account.password)
                    put("name", account.name)
                    put("className", account.className)
                    put("lastUsed", account.lastUsed)
                }
            )
        }
        sp.edit().putString(KEY_ACCOUNTS, arr.toString()).apply()
    }

    /** 老版本只有单个账号，首次运行时迁移成账号列表 */
    private fun migrateLegacyAccount(): List<SavedAccount> {
        val id = username.trim()
        val pwd = password
        if (id.isEmpty() || pwd.isEmpty()) return emptyList()
        val account = SavedAccount(id, pwd, studentName, className, System.currentTimeMillis())
        persistAccounts(listOf(account))
        return listOf(account)
    }

    /** 是否已保存账号 */
    fun hasCredentials(): Boolean = username.isNotBlank() && password.isNotBlank()

    /** 清除登录态（保留账号列表、课表缓存与设置） */
    fun clearCredentials() {
        sp.edit().remove(KEY_USERNAME).remove(KEY_PASSWORD).apply()
    }

    companion object {
        /** 默认就比标准大一点，看着更舒服 */
        const val FONT_SCALE_DEFAULT = 1.1f

        /** 字体大小可选项 */
        val FONT_SCALE_OPTIONS = listOf(1.0f, 1.1f, 1.25f)

        const val KEY_USERNAME = "username"
        const val KEY_PASSWORD = "password"
        const val KEY_STUDENT_NAME = "student_name"
        const val KEY_CLASS_NAME = "class_name"
        const val KEY_SEMESTER_NAME = "semester_name"
        const val KEY_SEMESTER_START = "semester_start"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_LAST_SYNC = "last_sync"
        const val KEY_LAST_VERSION = "last_version_name"
        const val KEY_SHOW_SATURDAY = "show_saturday"
        const val KEY_SHOW_SUNDAY = "show_sunday"
        const val KEY_SHOW_OTHER_WEEK = "show_other_week"
        const val KEY_SECTION_TIMES = "section_times"
        const val KEY_FONT_SCALE = "font_scale"
        const val KEY_UPDATE_PROMPT_DATE = "update_prompt_date"
        const val KEY_AUTO_CHECK_UPDATE = "auto_check_update"
        const val KEY_REMINDER_ENABLED = "reminder_enabled"
        const val KEY_REMINDER_LEAD_MINUTES = "reminder_lead_minutes"
        const val KEY_REMINDER_STYLE = "reminder_style"
        const val KEY_PENDING_ALARM_CODES = "pending_alarm_codes"
        const val KEY_XGXT_USERNAME = "xgxt_username"
        const val KEY_XGXT_PASSWORD = "xgxt_password"
        const val KEY_ACCOUNTS = "accounts_json"

        const val REMINDER_LEAD_DEFAULT = 20
        val REMINDER_LEAD_OPTIONS = listOf(10, 15, 20, 30)

        const val REMINDER_STYLE_COUNTDOWN = 0
        const val REMINDER_STYLE_ABSOLUTE = 1
    }
}
