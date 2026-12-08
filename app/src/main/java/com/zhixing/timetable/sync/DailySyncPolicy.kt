package com.zhixing.timetable.sync

import com.zhixing.timetable.util.ServerWindow
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * 打开应用时的分时段自动刷新策略：
 * 每天分 3 个时段（早上 06:00、中午 12:00、下午 18:00），
 * 每个时段首次打开应用自动刷新一次课表与成绩，同一时段内不重复登录；
 * 00:00-05:59 教务维护期不触发，也不消耗任何时段。
 */
internal object DailySyncPolicy {
    /** 三个自动刷新时段的起始小时（24 小时制）：早上(6点起)、中午12点、下午18点 */
    val SLOT_HOURS = intArrayOf(ServerWindow.CLOSED_TO_HOUR, 12, 18)

    fun dateKey(now: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()

    /** 返回当前时刻所属的时段起始小时（6 / 12 / 18），凌晨维护期返回 null。 */
    fun slotHour(now: Long, zone: ZoneId = ZoneId.systemDefault()): Int? {
        val hour = Instant.ofEpochMilli(now).atZone(zone).hour
        return SLOT_HOURS.lastOrNull { hour >= it }
    }

    /** 返回当前时段的起始毫秒时间戳，凌晨维护期返回 null。 */
    fun slotStart(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val startHour = slotHour(now, zone) ?: return null
        return Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            .atTime(LocalTime.of(startHour, 0))
            .atZone(zone).toInstant().toEpochMilli()
    }

    /** 返回当前时段的唯一标识（如 2026-12-05#06 / #12 / #18），凌晨维护期返回 null。 */
    fun slotKey(now: Long, zone: ZoneId = ZoneId.systemDefault()): String? {
        val startHour = slotHour(now, zone) ?: return null
        val date = dateKey(now, zone)
        return "%s#%02d".format(date, startHour)
    }

    fun isDue(now: Long, lastAttempt: String, lastSuccess: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val start = slotStart(now, zone) ?: return false
        val key = slotKey(now, zone) ?: return false
        return lastAttempt != key && !(lastSuccess in start..now)
    }

    /** 每个时段（早/12点/18点）首次打开应用自动刷新一次，同一时段内不再重复登录。 */
    fun isDueOnOpen(
        now: Long,
        lastAttempt: String,
        lastSuccess: Long,
        @Suppress("UNUSED_PARAMETER") lastAutoAttempt: Long = 0L,
        zone: ZoneId = ZoneId.systemDefault()
    ): Boolean = isDue(now, lastAttempt, lastSuccess, zone)
}
