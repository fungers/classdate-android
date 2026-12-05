package com.zhixing.timetable.sync

import com.zhixing.timetable.util.ServerWindow
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** 每个账号按本地日期去重；教务开放后（6点起）每天首次打开应用自动刷新一次。 */
internal object DailySyncPolicy {
    fun dateKey(now: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()

    fun todayStart(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            .atTime(LocalTime.of(ServerWindow.CLOSED_TO_HOUR, 0))
            .atZone(zone).toInstant().toEpochMilli()

    fun isDue(now: Long, lastAttempt: String, lastSuccess: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val start = todayStart(now, zone)
        return now >= start && lastAttempt != dateKey(now, zone) && !(lastSuccess in start..now)
    }

    /** 仅每天首次打开应用（教务开放后）自动刷新一次，同一天不再重复登录。 */
    fun isDueOnOpen(
        now: Long,
        lastAttempt: String,
        lastSuccess: Long,
        @Suppress("UNUSED_PARAMETER") lastAutoAttempt: Long = 0L,
        zone: ZoneId = ZoneId.systemDefault()
    ): Boolean = isDue(now, lastAttempt, lastSuccess, zone)
}
