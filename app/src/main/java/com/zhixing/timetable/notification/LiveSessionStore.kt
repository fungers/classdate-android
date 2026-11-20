package com.zhixing.timetable.notification

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/**
 * 一条「当前要在流体云上展示的课」。
 *
 * 为什么要落盘：App 被划掉后进程就没了，服务被拉回来时必须还知道
 * 现在该显示哪门课、几点上课、几点下课，所以会话存到 SharedPreferences 里。
 */
data class ReminderSession(
    val id: Int,
    val courseName: String,
    val room: String,
    val startMillis: Long,
    val endMillis: Long,
    val breakStartMillis: Long = 0L
) {
    fun onBreakAt(now: Long): Boolean = breakStartMillis > 0L &&
        now >= breakStartMillis && now < startMillis
    /** 下课后再多留一会儿，给「下课」一点缓冲 */
    val endSafe: Long get() = endMillis.coerceAtLeast(startMillis + 60_000L)

    /** 统一课前 20 分钟开始，下课后短暂保留「已下课」。 */
    fun activeAt(now: Long): Boolean = now >= startMillis - PRE_MS && now < endSafe + GRACE_MS

    companion object {
        const val PRE_MS = ReminderTiming.PRE_MS
        const val GRACE_MS = ReminderTiming.GRACE_MS
    }
}

/** 会话的轻量持久化 */
class LiveSessionStore(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("zhixing_live", Context.MODE_PRIVATE)

    fun save(session: ReminderSession?) {
        if (session == null) {
            clear()
            return
        }
        val json = JSONObject().apply {
            put("id", session.id)
            put("course", session.courseName)
            put("room", session.room)
            put("startMillis", session.startMillis)
            put("endMillis", session.endMillis)
            put("breakStartMillis", session.breakStartMillis)
        }
        sp.edit().putString(KEY_SESSION, json.toString()).apply()
    }

    fun load(): ReminderSession? {
        val raw = sp.getString(KEY_SESSION, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val start = obj.optLong("startMillis", 0L)
            if (start <= 0L) return null
            ReminderSession(
                id = obj.optInt("id", 0),
                courseName = obj.optString("course"),
                room = obj.optString("room"),
                startMillis = start,
                endMillis = obj.optLong("endMillis", start + 45 * 60_000L),
                breakStartMillis = obj.optLong("breakStartMillis", 0L)
            )
        } catch (_: Exception) {
            null
        }
    }

    fun clear() {
        sp.edit().remove(KEY_SESSION).apply()
    }

    private companion object {
        const val KEY_SESSION = "session"
    }
}
