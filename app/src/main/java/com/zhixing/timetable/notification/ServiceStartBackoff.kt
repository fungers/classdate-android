package com.zhixing.timetable.notification

/**
 * 服务启动失败的退避阶梯。
 *
 * 后台拉起前台服务被系统拦下时，如果每分钟都重试一遍，整节课窗口都会在空转唤醒。
 * 这里按连续失败次数拉长间隔：1 分钟、2 分钟、5 分钟，之后封顶 15 分钟。
 * 成功一次就清零。
 */
internal object ServiceStartBackoff {

    /** 退避阶梯（毫秒），超出长度后一直用最后一档 */
    private val STEPS = longArrayOf(60_000L, 120_000L, 300_000L, 900_000L)

    /** 连续失败 [failures] 次后，下次尝试要等多久；未失败过不等待 */
    fun delayFor(failures: Int): Long {
        if (failures <= 0) return 0L
        return STEPS[minOf(failures, STEPS.size) - 1]
    }

    /** 下次允许尝试的时刻 */
    fun nextAttemptAt(now: Long, failures: Int): Long = now + delayFor(failures)
}
