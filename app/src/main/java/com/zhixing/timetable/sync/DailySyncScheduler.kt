package com.zhixing.timetable.sync

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import com.zhixing.timetable.ZhiXingApp

/** 一个持久化任务，不依赖上课提醒开关，也不在后台强行拉起Activity。 */
internal object DailySyncScheduler {
    const val JOB_ID = 73007
    private const val TARGET = "target_at"

    fun schedule(context: Context, force: Boolean = false) {
        val app = context.applicationContext as ZhiXingApp
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        val owner = app.prefs.username.trim()
        if (!app.prefs.hasCredentials()) { scheduler.cancel(JOB_ID); return }
        val now = System.currentTimeMillis()
        val gradeAttempt = app.getSharedPreferences("grade_sync", Context.MODE_PRIVATE).getString(owner, "").orEmpty()
        val target = minOf(
            DailySyncPolicy.nextRun(now, app.prefs.dailySyncAttempt(owner), app.prefs.lastSyncFor(owner)),
            DailySyncPolicy.nextRun(now, gradeAttempt, 0L))
        // 进程被任务唤起时，不替换正在分发的同一个任务。
        if (!force && scheduler.getPendingJob(JOB_ID)?.extras?.getLong(TARGET) == target) return
        scheduler.schedule(JobInfo.Builder(JOB_ID, ComponentName(context, DailySyncJobService::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency((target - now).coerceAtLeast(0L))
            .setBackoffCriteria(30 * 60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .setPersisted(true)
            .setExtras(PersistableBundle().apply { putLong(TARGET, target) })
            .build())
    }
}

class DailySyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> DailySyncScheduler.schedule(context, force = true)
        }
    }
}
