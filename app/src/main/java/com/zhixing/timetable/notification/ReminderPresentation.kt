package com.zhixing.timetable.notification

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 流体云展示与保活调度分离：课程文案保持原样，日程使用独立语义。
 *
 * 文案只写绝对时间（几点上课、几点下课），不写「还有 N 分钟」：
 * 同一状态里文字不随分钟变化，通知就在状态切换时才重发，
 * 不会被每分钟的倒计时数字牵着走、让流体云反复展开。
 */
internal object ReminderPresentation {
    data class Display(val title: String, val text: String, val subLine: String, val shortText: String)

    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    private fun timeOf(millis: Long, zone: ZoneId): String =
        TIME.format(Instant.ofEpochMilli(millis).atZone(zone))

    fun describe(
        session: ReminderSession,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): Display {
        val started = now >= session.startMillis
        val ended = now >= session.endSafe
        val startAt = timeOf(session.startMillis, zone)
        val endAt = timeOf(session.endMillis, zone)

        if (session.isEvent) {
            val state = when {
                ended -> "已结束"
                started -> "进行中 · $endAt 结束"
                else -> "$startAt 开始"
            }
            val short = when {
                ended -> "已结束"
                started -> "进行中"
                else -> "${startAt}开始"
            }
            return Display(
                session.courseName.ifBlank { "日程待办" },
                session.room.trim().ifBlank { "日程提醒" },
                state,
                short.take(7)
            )
        }

        val onBreak = session.onBreakAt(now)
        val room = session.room.replace(Regex("^(（[^）]*）|\\([^)]*\\))"), "")
            .trim().ifBlank { session.room.trim() }
        val state = when {
            ended -> "已下课"
            onBreak -> "课间休息 · $startAt 上课"
            started -> "$endAt 下课"
            else -> "$startAt 上课"
        }
        val short = when {
            onBreak -> "课间休息"
            ended -> "已下课"
            started -> "${endAt}下课"
            else -> room.ifBlank { "上课提醒" }
        }
        return Display(
            session.courseName.ifBlank { if (started) "正在上课" else "上课提醒" },
            room.ifBlank { "上课提醒" },
            state,
            short.take(7)
        )
    }
}
