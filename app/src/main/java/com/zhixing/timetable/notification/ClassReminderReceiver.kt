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
                    breakStartMillis = intent.getLongExtra(ClassReminderScheduler.EXTRA_BREAK_START, 0L),
                    leadMinutes = intent.getIntExtra(
                        ClassReminderScheduler.EXTRA_LEAD_MINUTES,
                        app.prefs.reminderLeadMinutes
                    )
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
                ClassReminderScheduler.continueSession(context, session, now)
                // 服务健康、通知也在：分钟检查由服务负责，闹钟只作备援。
                if (ClassLiveService.isHealthy() && notificationExists(context, ClassReminder.LIVE_NOTIFICATION_ID)) return
                // 服务被冻结或通知被清掉：服务还活着就补一条，没活着就让它重新发布。
                // 退避期内不再重试拉起服务（后台启动前台服务常被系统拦下，每分钟试一次纯属空转唤醒），
                // 通知照常补发，提醒不会丢。
                if (ClassLiveService.isRunning()) {
                    repostCapsule(context, session, now)
                } else if (!ClassLiveService.canAttemptStart(now)) {
                    repostCapsule(context, session, now)
                } else if (!ClassLiveService.start(context)) {
                    repostCapsule(context, session, now)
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
        ClassReminder.postSession(context, session, now, silent = true)
    }

    private fun notificationExists(context: Context, id: Int): Boolean = runCatching {
        context.getSystemService(NotificationManager::class.java)?.activeNotifications?.any { it.id == id } == true
    }.getOrDefault(false)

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
