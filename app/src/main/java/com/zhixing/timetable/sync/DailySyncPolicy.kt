package com.zhixing.timetable.sync

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** 每个账号按本地日期去重；只有当天7点以后的成功同步才抵扣自动更新。 */
internal object DailySyncPolicy {
    fun dateKey(now: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()

    fun todayAtSeven(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atTime(LocalTime.of(7, 0))
            .atZone(zone).toInstant().toEpochMilli()

    fun isDue(now: Long, lastAttempt: String, lastSuccess: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val start = todayAtSeven(now, zone)
        return now >= start && lastAttempt != dateKey(now, zone) && !(lastSuccess in start..now)
    }

    /** 打开应用保留6小时刷新；失败后也间隔6小时，避免反复返回前台重复登录。 */
    fun isDueOnOpen(now: Long, lastAttempt: String, lastSuccess: Long, lastAutoAttempt: Long,
        zone: ZoneId = ZoneId.systemDefault()): Boolean {
        if (isDue(now, lastAttempt, lastSuccess, zone)) return true
        if (Instant.ofEpochMilli(now).atZone(zone).hour < 6) return false
        val sixHours = 6 * 60 * 60_000L
        return (lastSuccess == 0L || now - lastSuccess >= sixHours) &&
            (lastAutoAttempt == 0L || now - lastAutoAttempt >= sixHours)
    }

    fun nextRun(now: Long, lastAttempt: String, lastSuccess: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val start = todayAtSeven(now, zone)
        if (now < start || isDue(now, lastAttempt, lastSuccess, zone)) return start
        return Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1)
            .atTime(7, 0).atZone(zone).toInstant().toEpochMilli()
    }
}
