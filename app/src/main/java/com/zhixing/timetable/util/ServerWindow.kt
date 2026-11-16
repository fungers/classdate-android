package com.zhixing.timetable.util

import java.time.LocalDateTime

/**
 * 教务系统的开放时间。
 *
 * 学校那边每天凌晨 0:00 到 6:00 关服务器维护，这段时间登录、同步课表都会失败，
 * 与其让用户在那儿转圈等超时，不如直接告诉他「现在查不了」，本机缓存照常显示。
 */
object ServerWindow {

    /** 关闭开始（含） */
    const val CLOSED_FROM_HOUR = 0

    /** 关闭结束（不含） */
    const val CLOSED_TO_HOUR = 6

    /** 提示文案，刷新拦截和顶部横条共用一份 */
    const val CLOSED_MESSAGE =
        "教务系统每天 0:00-6:00 关闭维护，这个点查不了课表，白天再试（缓存照常看）"

    /** 顶部横条用的短文案 */
    const val CLOSED_BANNER =
        "教务系统 0:00-6:00 关闭维护，暂时查不了课表，缓存照常看"

    fun isClosed(now: LocalDateTime = LocalDateTime.now()): Boolean =
        now.hour in CLOSED_FROM_HOUR until CLOSED_TO_HOUR
}
