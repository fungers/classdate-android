package com.zhixing.timetable.sync

import android.app.job.JobScheduler
import android.content.Context

/** 每日同步改为打开应用时触发，仅保留取消方法清理旧版本遗留的持久化后台任务。 */
internal object DailySyncScheduler {
    const val JOB_ID = 73007

    fun cancel(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
    }
}
