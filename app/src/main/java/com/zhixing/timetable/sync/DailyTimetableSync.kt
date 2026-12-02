package com.zhixing.timetable.sync

import android.app.job.JobParameters
import android.app.job.JobService
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.zhixing.timetable.ZhiXingApp
import com.zhixing.timetable.notification.ClassReminderScheduler
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.zhixing.timetable.notification.DailySyncNotifier

internal class DailyTimetableSync(private val app: ZhiXingApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun onOpen() {
        DailySyncScheduler.schedule(app)
        scope.launch {
            try { updateIfDue(allowStale = true) } finally { DailySyncScheduler.schedule(app) }
        }
    }

    private val mutex = Mutex()
    suspend fun updateIfDue(allowStale: Boolean = false) = mutex.withLock { updateLocked(allowStale) }

    private suspend fun updateLocked(allowStale: Boolean) {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return
        // 断网不消耗当天次数，等待网络恢复或下次打开。
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
            !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return
        val ownerAtStart = app.prefs.username.trim()
        val now = System.currentTimeMillis()
        val dailyDue = DailySyncPolicy.isDue(now, app.prefs.dailySyncAttempt(ownerAtStart), app.prefs.lastSyncFor(ownerAtStart)) || app.dailyGradeSync.isDue()
        var timetable: SyncOutcome? = null
        var grades: SyncOutcome? = null
        var gradesAttempted = false
        try {
            withTimeoutOrNull(120_000L) {
                timetable = SyncOutcome(failed = true)
                val owner = app.repository.syncAutomatically(
                    allowStale = allowStale,
                    onCompleted = { timetable = it },
                    afterTimetable = { loggedInClient ->
                        // 复用同一次教务登录会话拉取成绩，省去第二次 RSA 登录
                        if (app.dailyGradeSync.isDue()) {
                            gradesAttempted = true
                            grades = SyncOutcome(failed = true)
                            grades = try {
                                app.dailyGradeSync.updateIfDue(existingClient = loggedInClient)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                SyncOutcome(failed = true)
                            }
                        }
                    }
                ) ?: run { timetable = null; return@withTimeoutOrNull }
                val courses = app.database.courseDao().getByOwner(owner)
                if (app.prefs.username.trim() == owner) {
                    ClassReminderScheduler.reschedule(app, app.prefs, courses)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            timetable = SyncOutcome(failed = true)
        }
        try {
            if (!gradesAttempted && app.dailyGradeSync.isDue()) {
                grades = SyncOutcome(failed = true)
                withTimeoutOrNull(120_000L) { grades = app.dailyGradeSync.updateIfDue() }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { grades = SyncOutcome(failed = true) }
        if (dailyDue && app.prefs.username.trim() == ownerAtStart && ownerAtStart.isNotBlank()) {
            val summaries = app.getSharedPreferences("daily_sync_summary", android.content.Context.MODE_PRIVATE)
            val date = DailySyncPolicy.dateKey(now)
            if (summaries.getString(ownerAtStart, "") != date) {
                runCatching { DailySyncNotifier.show(app, ownerAtStart, timetable, grades) }
                summaries.edit().putString(ownerAtStart, date).apply()
            }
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
                    val waitingForNetwork = app.prefs.hasCredentials() && (DailySyncPolicy.isDue(
                        System.currentTimeMillis(), app.prefs.dailySyncAttempt(owner), app.prefs.lastSyncFor(owner)) ||
                        app.dailyGradeSync.isDue())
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
