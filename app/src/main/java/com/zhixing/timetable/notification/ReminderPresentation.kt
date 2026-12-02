package com.zhixing.timetable.notification

/**
 * 流体云展示与保活调度分离：课程文案保持原样，日程使用独立语义。
 *
 * 文案只写状态（即将上课 / 上课中 / 课间休息 / 已下课），不写倒计时也不写具体时间：
 * 同一状态里文字不变，通知就在状态切换时才重发，
 * 不会被每分钟的分钟数牵着走、让流体云反复展开。
 */
internal object ReminderPresentation {
    data class Display(val title: String, val text: String, val subLine: String, val shortText: String)

    fun describe(session: ReminderSession, now: Long): Display {
        val started = now >= session.startMillis
        val ended = now >= session.endSafe

        if (session.isEvent) {
            val state = when {
                ended -> "已结束"
                started -> "进行中"
                else -> "即将开始"
            }
            return Display(
                session.courseName.ifBlank { "日程待办" },
                session.room.trim().ifBlank { "日程提醒" },
                state,
                state
            )
        }

        val onBreak = session.onBreakAt(now)
        val room = session.room.replace(Regex("^(（[^）]*）|\\([^)]*\\))"), "")
            .trim().ifBlank { session.room.trim() }
        val state = when {
            ended -> "已下课"
            onBreak -> "课间休息"
            started -> "上课中"
            else -> "即将上课"
        }
        return Display(
            session.courseName.ifBlank { if (started) "上课中" else "上课提醒" },
            room.ifBlank { "上课提醒" },
            state,
            state
        )
    }
}
