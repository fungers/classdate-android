package com.zhixing.timetable.notification

/** 看门狗只判断服务进程是否仍存活，不再依赖通知刷新时间。 */
object LiveRefreshPolicy {
    fun healthy(lastHeartbeat: Long?, now: Long): Boolean =
        lastHeartbeat != null && now >= lastHeartbeat
}
