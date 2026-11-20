package com.zhixing.timetable.notification

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.zhixing.timetable.ZhiXingApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 提醒闹钟的统一入口：
 * - 上课提醒：直接用 intent 里带过来的课程信息弹通知，不查库，快且不怕进程被回收
 * - 每日刷新 / 开机 / 应用更新后：从数据库读回课表，重排后面几天的闹钟
 */
class ClassReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ZhiXingApp ?: return

        when (intent.action) {
            ClassReminderScheduler.ACTION_CLASS_REMINDER -> {
                if (!app.prefs.reminderEnabled) return
                val id = intent.getIntExtra(ClassReminderScheduler.EXTRA_ID, 0)
                if (id == 0) return
                val startMillis = intent.getLongExtra(
                    ClassReminderScheduler.EXTRA_START_MILLIS,
                    System.currentTimeMillis()
                )
                ClassReminder.showClassReminder(
                    context = context,
                    id = id,
                    courseName = intent.getStringExtra(ClassReminderScheduler.EXTRA_COURSE).orEmpty(),
                    room = intent.getStringExtra(ClassReminderScheduler.EXTRA_ROOM).orEmpty(),
                    startMillis = startMillis,
                    endMillis = intent.getLongExtra(
                        ClassReminderScheduler.EXTRA_END_MILLIS,
                        startMillis + 45 * 60_000L
                    ),
                    silent = intent.getBooleanExtra(ClassReminderScheduler.EXTRA_SILENT, false),
                    breakStartMillis = intent.getLongExtra(ClassReminderScheduler.EXTRA_BREAK_START, 0L)
                )
            }

            ClassReminderScheduler.ACTION_LIVE_TICK -> {
                if (!app.prefs.reminderEnabled) return
                val session = LiveSessionStore(context).load() ?: return
                val now = System.currentTimeMillis()
                if (!session.activeAt(now)) {
                    LiveSessionStore(context).clear()
                    ClassReminderScheduler.cancelLiveTick(context)
                    ClassReminderScheduler.cancelWatchdog(context)
                    context.getSystemService(NotificationManager::class.java)?.cancel(session.id)
                    return
                }
                // 先自己把胶囊补上：前台服务可能被系统拦着起不来，
                // 但广播这一下是实打实到了，直接发通知最快最稳
                repostCapsule(context, session, now)
                ClassLiveService.start(context)
                // 闹钟自己续下一刻：服务要是没活过来，这条链子也不能断
                ClassReminderScheduler.armLiveTick(context,
                    ReminderTiming.nextRefreshAt(session.startMillis, session.endSafe, now))
            }

            ClassReminderScheduler.ACTION_LIVE_WATCHDOG -> {
                if (!app.prefs.reminderEnabled) return
                val session = LiveSessionStore(context).load() ?: return
                val now = System.currentTimeMillis()
                if (!session.activeAt(now)) {
                    LiveSessionStore(context).clear()
                    ClassReminderScheduler.cancelLiveTick(context)
                    ClassReminderScheduler.cancelWatchdog(context)
                    context.getSystemService(NotificationManager::class.java)?.cancel(session.id)
                    return
                }
                repostCapsule(context, session, now)
                ClassLiveService.start(context)
                ClassReminderScheduler.armLiveTick(context,
                    ReminderTiming.nextRefreshAt(session.startMillis, session.endSafe, now))
                ClassReminderScheduler.armWatchdog(context)
            }

            ClassReminderScheduler.ACTION_DAILY_REFRESH,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> refreshAlarms(context, app)
        }
    }

    /** 直接重发胶囊；服务起不来时靠它把流体云补回来，静默不打扰 */
    private fun repostCapsule(context: Context, session: ReminderSession, now: Long) {
        if (!ClassReminder.canPostNotifications(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            nm.notify(session.id, ClassReminder.buildNotification(context, session, now, silent = true))
        }
    }

    private fun refreshAlarms(context: Context, app: ZhiXingApp) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val ownerId = app.prefs.username.trim()
                val courses = if (ownerId.isEmpty()) {
                    emptyList()
                } else {
                    app.database.courseDao().getByOwner(ownerId)
                }
                ClassReminderScheduler.reschedule(context.applicationContext, app.prefs, courses)
            } catch (_: Exception) {
                // 开机/每日刷新失败就先算了，下次打开 App 会自动补排
            } finally {
                pendingResult.finish()
            }
        }
    }
}
