package com.zhixing.timetable.notification

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 流体云展示与保活调度分离：课程与日程各自独立语义，支持「倒计时」与「上下课时间」两套文案。 */
internal object ReminderPresentation {
    const val STYLE_COUNTDOWN = 0
    const val STYLE_ABSOLUTE = 1

    private val timeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    data class Display(val title: String, val text: String, val subLine: String, val shortText: String)

    fun describe(
        session: ReminderSession,
        now: Long,
        style: Int = STYLE_COUNTDOWN,
        zone: ZoneId = ZoneId.systemDefault()
    ): Display {
        val started = now >= session.startMillis
        val ended = now >= session.endSafe
        val left = ((session.startMillis - now + 59_999L) / 60_000L).toInt().coerceAtLeast(0)
        val toEnd = ((session.endSafe - now + 59_999L) / 60_000L).toInt().coerceAtLeast(0)
        val startText = timeFormat.format(Instant.ofEpochMilli(session.startMillis).atZone(zone))
        val endText = timeFormat.format(Instant.ofEpochMilli(session.endSafe).atZone(zone))

        if (session.isEvent) {
            val state = if (style == STYLE_ABSOLUTE) {
                when {
                    ended -> "已结束"
                    started -> "进行中 · $endText 结束"
                    else -> "$startText 开始"
                }
            } else {
                when {
                    ended -> "已结束"
                    started -> "进行中 · ${toEnd}分后结束"
                    left <= 1 -> "即将开始"
                    else -> "${left}分后开始"
                }
            }
            val short = if (style == STYLE_ABSOLUTE) {
                when {
                    ended -> "已结束"
                    started -> "${endText}结束"
                    else -> "${startText}开始"
                }.take(7)
            } else {
                when {
                    ended -> "已结束"
                    started -> "${toEnd}分后结束"
                    left <= 1 -> "即将开始"
                    else -> "${left}分后开始"
                }.take(7)
            }
            return Display(
                title = session.courseName.ifBlank { "日程待办" },
                text = session.room.trim().ifBlank { "日程提醒" },
                subLine = state,
                shortText = short
            )
        }

        val onBreak = session.onBreakAt(now)
        val room = session.room.replace(Regex("^(（[^）]*）|\\([^)]*\\))"), "")
            .trim().ifBlank { session.room.trim() }
        val state = if (style == STYLE_ABSOLUTE) {
            when {
                ended -> "已下课"
                onBreak -> "课间休息 · $startText 上课"
                started -> "$endText 下课"
                else -> "$startText 上课"
            }
        } else {
            when {
                ended -> "已下课"
                onBreak -> "课间休息 · ${left}分后上课"
                started -> "${toEnd}分下课"
                left <= 1 -> "马上上课"
                else -> "${left}分上课"
            }
        }
        val short = when {
            onBreak -> "课间休息"
            ended -> "已下课"
            started -> if (style == STYLE_ABSOLUTE) "${endText}下课".take(7) else "${toEnd}分下课".take(7)
            else -> room.ifBlank { "上课提醒" }.take(7)
        }
        return Display(
            title = session.courseName.ifBlank {
                if (started) "正在上课" else if (style == STYLE_ABSOLUTE) "$startText 上课" else "还有 $left 分钟上课"
            },
            text = room.ifBlank { "上课提醒" },
            subLine = state,
            shortText = short
        )
    }
}
