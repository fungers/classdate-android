package com.zhixing.timetable.notification

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import com.zhixing.timetable.ZhiXingApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 系统持久任务补救首次闹钟，独立于流体云服务，不要求联网。系统省电仍可能延迟。 */
internal object ReminderRecovery {
    const val JOB_ID = 74008

    fun cancel(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
    }

    fun schedule(context: Context, target: Long?) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        if (target == null) { cancel(context); return }
        if (scheduler.getPendingJob(JOB_ID)?.extras?.getLong("target") == target) return
        val delay = (target - System.currentTimeMillis()).coerceAtLeast(0L)
        runCatching {
            scheduler.schedule(JobInfo.Builder(JOB_ID, ComponentName(context, ReminderRecoveryJobService::class.java))
                .setMinimumLatency(delay)
                .setOverrideDeadline(delay + 60_000L)
                .setPersisted(true)
                .setExtras(PersistableBundle().apply { putLong("target", target) })
                .build())
        }.onSuccess {
            if (it != JobScheduler.RESULT_SUCCESS) ReminderDiagnostics.record("recovery_schedule_rejected")
        }.onFailure { ReminderDiagnostics.record("recovery_schedule_failed", it) }
    }

    suspend fun reload(context: Context, alertId: Int? = null) {
        val app = context.applicationContext as ZhiXingApp
        val owner = app.prefs.username.trim()
        val courses = if (owner.isEmpty()) emptyList() else app.database.courseDao().getByOwner(owner)
        // 数据库读取后再次核对账号，排程在后台串行执行。
        withContext(Dispatchers.IO) {
            synchronized(ClassReminderScheduler) {
                if (app.prefs.username.trim() == owner) {
                    ClassReminderScheduler.reschedule(app, app.prefs, courses, alertId)
                }
            }
        }
    }
}

class ReminderRecoveryJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = scope.launch {
            var retry = false
            try {
                ReminderDiagnostics.record("recovery_job_received")
                withContext(Dispatchers.IO) { ReminderRecovery.reload(applicationContext) }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ReminderDiagnostics.record("recovery_failed", error)
                retry = (application as ZhiXingApp).prefs.reminderEnabled
            } finally {
                if (kotlinx.coroutines.currentCoroutineContext().isActive) jobFinished(params, retry)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return (application as ZhiXingApp).prefs.reminderEnabled
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
