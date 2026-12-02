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
 * 课程提醒的统一入口。
 *
 * - 课前 20 / 5 / 1 分钟和正式上课：更新流体云；
 * - 课堂中：由系统 chronometer 自动走时，广播不再每分钟更新；
 * - 下课后：单次清理常驻会话；
 * - 每 5 分钟看门狗：仅在服务丢失时恢复。
 */
class ClassReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? ZhiXingApp ?: return

        when (intent.action) {
            ClassReminderScheduler.ACTION_CLASS_REMINDER -> {
                if (!app.prefs.reminderEnabled) return
                val owner = intent.getStringExtra(ClassReminderScheduler.EXTRA_OWNER)
                if (owner != null && owner != app.prefs.username.trim()) return
                if (intent.getBooleanExtra(ClassReminderScheduler.EXTRA_IS_EVENT, false)) {
                    val alertId = if (intent.getBooleanExtra(ClassReminderScheduler.EXTRA_SILENT, false)) {
                        null
                    } else {
                        intent.getIntExtra(ClassReminderScheduler.EXTRA_ID, 0).takeIf { it != 0 }
                    }
                    refreshAlarms(context, alertId)
                    return
                }

                ReminderDiagnostics.record("class_alarm_received")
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
                if (!app.prefs.reminderEnabled) {
                    ClassReminderScheduler.stopLiveSession(context)
                    return
                }
                val session = LiveSessionStore(context).load()
                val now = System.currentTimeMillis()
                if (session == null || !session.activeAt(now)) {
                    ClassReminderScheduler.stopLiveSession(context)
                } else {
                    // 连堂课已经交接时会加载到下一节，并续排下一节的下课清理。
                    ClassReminderScheduler.continueSession(context, session, now)
                }
            }

            ClassReminderScheduler.ACTION_LIVE_WATCHDOG -> {
                if (!app.prefs.reminderEnabled) return
                val session = LiveSessionStore(context).load()
                val now = System.currentTimeMillis()
                if (session == null || !session.activeAt(now)) {
                    refreshAlarms(context, null)
                    return
                }
                val notificationExists = context
                    .getSystemService(NotificationManager::class.java)
                    ?.activeNotifications
                    ?.any { it.id == session.id } == true
                if (ClassLiveService.isHealthy() && notificationExists) {
                    ClassReminderScheduler.continueSession(context, session, now)
                } else if (!ClassLiveService.start(context, silent = true, refresh = false)) {
                    repostCapsule(context, session, now)
                    ClassReminderScheduler.continueSession(context, session, now)
                }
            }

            ClassReminderScheduler.ACTION_DAILY_REFRESH,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED ->
                refreshAlarms(context, null)
        }
    }

    /** 只有前台服务无法启动时才直接补发，避免正常运行中出现两次通知更新。 */
    private fun repostCapsule(context: Context, session: ReminderSession, now: Long) {
        if (!ClassReminder.canPostNotifications(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            manager.notify(
                session.id,
                ClassReminder.buildNotification(context, session, now, silent = true)
            )
        }.onFailure { ReminderDiagnostics.record("notify_failed", it) }
    }

    private fun refreshAlarms(context: Context, alertId: Int?) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ReminderRecovery.reload(context.applicationContext, alertId)
            } catch (error: Exception) {
                ReminderDiagnostics.record("reload_failed", error)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
