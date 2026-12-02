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
                // 切换账号前已投递的旧广播也不能恢复旧账号课程。
                val owner = intent.getStringExtra(ClassReminderScheduler.EXTRA_OWNER)
                if (owner != null && owner != app.prefs.username.trim()) return
                if (intent.getBooleanExtra(ClassReminderScheduler.EXTRA_IS_EVENT, false)) {
                    val alertId = if (intent.getBooleanExtra(ClassReminderScheduler.EXTRA_SILENT, false)) null
                        else intent.getIntExtra(ClassReminderScheduler.EXTRA_ID, 0).takeIf { it != 0 }
                    refreshAlarms(context, app, alertId)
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

            ClassReminderScheduler.ACTION_LIVE_TICK,
            ClassReminderScheduler.ACTION_LIVE_WATCHDOG -> {
                if (!app.prefs.reminderEnabled) return
                val session = LiveSessionStore(context).load()
                val now = System.currentTimeMillis()
                if (session == null || !session.activeAt(now)) {
                    // 会话丢失或课后衔接广播延迟时，从当前账号课表恢复。
                    refreshAlarms(context, app)
                    return
                }
                // 服务健康时，分钟更新由服务负责；闹钟只作为冻结/回收后的备援。
                if (ClassLiveService.isHealthy() &&
                    context.getSystemService(NotificationManager::class.java)?.activeNotifications?.any { it.id == session.id } == true) {
                    ClassReminderScheduler.continueSession(context, session, now)
                } else {
                    ClassReminderScheduler.continueSession(context, session, now)
                    repostCapsule(context, session, now)
                    ClassLiveService.start(context)
                }
            }

            ClassReminderScheduler.ACTION_DAILY_REFRESH,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            android.app.AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> refreshAlarms(context, app)
        }
    }

    /** 直接重发胶囊；服务起不来时靠它把流体云补回来，静默不打扰 */
    private fun repostCapsule(context: Context, session: ReminderSession, now: Long) {
        if (!ClassReminder.canPostNotifications(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            nm.notify(session.id, ClassReminder.buildNotification(context, session, now, silent = true))
        }.onFailure { ReminderDiagnostics.record("notify_failed", it) }
    }

    private fun refreshAlarms(context: Context, app: ZhiXingApp, alertId: Int? = null) {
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
