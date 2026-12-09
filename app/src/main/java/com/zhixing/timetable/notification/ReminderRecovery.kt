package com.zhixing.timetable.notification

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import com.zhixing.timetable.ZhiXingApp
import java.util.concurrent.TimeUnit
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

    /** 连续失败多少次后就不再自动重试，等下次打开应用时由 MainActivity 重新排程 */
    private const val MAX_RETRIES = 3

    private const val RETRY_PREFS = "reminder_recovery"
    private const val KEY_FAILURES = "failures"

    private fun failures(context: Context): Int =
        context.getSharedPreferences(RETRY_PREFS, Context.MODE_PRIVATE).getInt(KEY_FAILURES, 0)

    /** 记录一次补救任务的结果：成功清零失败计数，失败累加 */
    fun recordResult(context: Context, success: Boolean) {
        val sp = context.getSharedPreferences(RETRY_PREFS, Context.MODE_PRIVATE)
        val next = if (success) 0 else failures(context) + 1
        sp.edit().putInt(KEY_FAILURES, next).apply()
    }

    /** 还允许自动重试吗 */
    fun canRetry(context: Context): Boolean =
        failures(context) < MAX_RETRIES && (context.applicationContext as ZhiXingApp).prefs.reminderEnabled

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
                // 重试走指数退避，避免 reload 持续失败时反复重排这个持久任务
                .setBackoffCriteria(JobInfo.BACKOFF_POLICY_EXPONENTIAL, 30_000L, TimeUnit.MILLISECONDS)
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
                ReminderRecovery.recordResult(applicationContext, success = true)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ReminderDiagnostics.record("recovery_failed", error)
                ReminderRecovery.recordResult(applicationContext, success = false)
                // 只在还有重试额度时才让系统重排，超过上限后等下次打开应用再恢复
                retry = ReminderRecovery.canRetry(applicationContext)
            } finally {
                if (kotlinx.coroutines.currentCoroutineContext().isActive) jobFinished(params, retry)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        // 被系统中止通常意味着条件变了；reload 是幂等的，下次打开应用会重做，
        // 这里不再无条件要求重排，避免无界重试。
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
