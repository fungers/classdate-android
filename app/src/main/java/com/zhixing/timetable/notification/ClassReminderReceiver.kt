package com.zhixing.timetable.notification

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
                    startLabel = intent.getStringExtra(ClassReminderScheduler.EXTRA_START_LABEL).orEmpty(),
                    endLabel = intent.getStringExtra(ClassReminderScheduler.EXTRA_END_LABEL).orEmpty(),
                    startMillis = startMillis,
                    endMillis = intent.getLongExtra(
                        ClassReminderScheduler.EXTRA_END_MILLIS,
                        startMillis + 45 * 60_000L
                    ),
                    minutesLeft = intent.getIntExtra(
                        ClassReminderScheduler.EXTRA_MINUTES_LEFT,
                        ClassReminder.LEAD_MINUTES
                    )
                )
            }

            ClassReminderScheduler.ACTION_DAILY_REFRESH,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> refreshAlarms(context, app)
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
