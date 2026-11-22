package com.zhixing.timetable.sync

import android.app.job.JobParameters
import android.app.job.JobService
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.zhixing.timetable.ZhiXingApp
import com.zhixing.timetable.notification.ClassReminderScheduler
import com.zhixing.timetable.widget.TimetableWidgetProvider
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

internal class DailyTimetableSync(private val app: ZhiXingApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun onOpen() {
        DailySyncScheduler.schedule(app)
        scope.launch {
            try { updateIfDue(allowStale = true) } finally { DailySyncScheduler.schedule(app) }
        }
    }

    suspend fun updateIfDue(allowStale: Boolean = false) {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return
        // 断网不消耗当天次数，等待网络恢复或下次打开。
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return
        try {
            withTimeout(120_000L) {
                val owner = app.repository.syncAutomatically(allowStale) ?: return@withTimeout
                val courses = app.database.courseDao().getByOwner(owner)
                if (app.prefs.username.trim() == owner) {
                    TimetableWidgetProvider.refresh(app)
                    ClassReminderScheduler.reschedule(app, app.prefs, courses)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 静默失败保留缓存，次日再自动尝试；用户仍可随时手动刷新。
        }
    }
}

class DailySyncJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as ZhiXingApp
        work = scope.launch {
            try { app.dailySync.updateIfDue() }
            finally {
                if (kotlinx.coroutines.currentCoroutineContext()[Job]?.isActive == true) {
                    val owner = app.prefs.username.trim()
                    val waitingForNetwork = app.prefs.hasCredentials() && DailySyncPolicy.isDue(
                        System.currentTimeMillis(), app.prefs.dailySyncAttempt(owner), app.prefs.lastSyncFor(owner))
                    jobFinished(params, waitingForNetwork)
                    if (!waitingForNetwork) DailySyncScheduler.schedule(app)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
