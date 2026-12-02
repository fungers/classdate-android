package com.zhixing.timetable.notification

/**
 * 流体云展示文案。
 *
 * 剩余时间交给系统 chronometer 自动更新，这里的短文案必须保持稳定，
 * 否则每次发布新数字都会让 ColorOS 重新展开卡片。
 */
internal object ReminderPresentation {
    data class Display(
        val title: String,
        val text: String,
        val subLine: String,
        val shortText: String
    )

    fun describe(session: ReminderSession, now: Long): Display {
        val started = now >= session.startMillis
        val ended = now >= session.endSafe

        if (session.isEvent) {
            return Display(
                title = session.courseName.ifBlank { "日程提醒" },
                text = session.room.trim().ifBlank { "日程地点" },
                subLine = when {
                    ended -> "日程已结束"
                    started -> "日程进行中"
                    else -> "日程即将开始"
                },
                shortText = when {
                    ended -> "已结束"
                    started -> "进行中"
                    else -> "待开始"
                }
            )
        }

        val onBreak = session.onBreakAt(now)
        val room = session.room.replace(Regex("^(（[^）]*）|\\([^)]*\\))"), "")
            .trim()
            .ifBlank { session.room.trim() }
        return Display(
            title = session.courseName.ifBlank {
                if (started) "正在上课" else "即将上课"
            },
            text = room.ifBlank { "上课地点" },
            subLine = when {
                ended -> "已下课"
                onBreak -> "课间休息"
                started -> "正在上课"
                else -> "即将上课"
            },
            shortText = when {
                ended -> "已下课"
                onBreak -> "课间休息"
                started -> "上课中"
                else -> room.ifBlank { "待上课" }.take(7)
            }
        )
    }
}
