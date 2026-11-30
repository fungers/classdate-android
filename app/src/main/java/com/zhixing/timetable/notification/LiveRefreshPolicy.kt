package com.zhixing.timetable.notification

/** 分钟刷新允许少量调度延迟；超时则由闹钟恢复，不依赖进程存活标志。 */
object LiveRefreshPolicy {
    fun healthy(lastRefresh: Long?, now: Long): Boolean =
        lastRefresh != null && now - lastRefresh in 0L..90_000L
}
