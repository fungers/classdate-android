package com.zhixing.timetable.notification

/** 流体云展示与保活调度分离：课程文案保持原样，日程使用独立语义。 */
internal object ReminderPresentation {
    data class Display(val title: String, val text: String, val subLine: String, val shortText: String)

    fun describe(session: ReminderSession, now: Long): Display {
        val started = now >= session.startMillis
        val ended = now >= session.endSafe
        val left = ((session.startMillis - now + 59_999L) / 60_000L).toInt().coerceAtLeast(0)
        val toEnd = ((session.endSafe - now + 59_999L) / 60_000L).toInt().coerceAtLeast(0)
        if (session.isEvent) {
            val state = when {
                ended -> "已结束"
                started -> "进行中 · ${toEnd}分后结束"
                left <= 1 -> "即将开始"
                else -> "${left}分后开始"
            }
            return Display(session.courseName.ifBlank { "日程待办" },
                session.room.trim().ifBlank { "日程提醒" }, state,
                when {
                    ended -> "已结束"
                    started -> "${toEnd}分后结束"
                    left <= 1 -> "即将开始"
                    else -> "${left}分后开始"
                }.take(7))
        }
        val onBreak = session.onBreakAt(now)
        val room = session.room.replace(Regex("^(（[^）]*）|\\([^)]*\\))"), "")
            .trim().ifBlank { session.room.trim() }
        val state = when {
            ended -> "已下课"
            onBreak -> "课间休息 · ${left}分后上课"
            started -> "${toEnd}分下课"
            left <= 1 -> "马上上课"
            else -> "${left}分上课"
        }
        val short = when {
            onBreak -> "课间休息"
            ended -> "已下课"
            started -> "${toEnd}分下课".take(7)
            else -> room.ifBlank { "上课提醒" }.take(7)
        }
        return Display(session.courseName.ifBlank {
            if (started) "正在上课" else "还有 $left 分钟上课"
        }, room.ifBlank { "上课提醒" }, state, short)
    }
}
