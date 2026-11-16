package com.zhixing.timetable.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.zhixing.timetable.AppPrefs
import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.util.WeekUtils
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 上课提醒的闹钟调度。
 *
 * 每次打开 App、课表刷新、改作息时间、开关提醒都会重排一遍：
 * 先取消上一批闹钟，再给未来 8 天里每一节有课的课排一个「上课前 20 分钟」的闹钟，
 * 最后补一个每天 00:10 的刷新闹钟，保证 App 几天没打开也照样提醒。
 */
object ClassReminderScheduler {

    const val ACTION_CLASS_REMINDER = "com.zhixing.timetable.action.CLASS_REMINDER"
    const val ACTION_DAILY_REFRESH = "com.zhixing.timetable.action.DAILY_REFRESH"

    const val EXTRA_ID = "extra_id"
    const val EXTRA_COURSE = "extra_course"
    const val EXTRA_ROOM = "extra_room"
    const val EXTRA_START_LABEL = "extra_start_label"
    const val EXTRA_START_MILLIS = "extra_start_millis"

    private const val DAILY_REFRESH_REQUEST = 9910

    /** 往后排几天：App 一周内至少会打开一次，配合每日刷新就够连上了 */
    private const val DAYS_AHEAD = 8

    fun reschedule(context: Context, prefs: AppPrefs, courses: List<CourseEntity>) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        cancelPending(context, am, prefs)

        if (!prefs.reminderEnabled) {
            cancelDailyRefresh(context, am)
            return
        }

        val semesterStart = prefs.semesterStart
        if (semesterStart <= 0L || courses.isEmpty()) {
            // 还没同步过课表，只留每日刷新，等课表来了自己补上
            scheduleDailyRefresh(context, am)
            return
        }

        val startDate = Instant.ofEpochMilli(semesterStart)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
        val sectionTimes = prefs.sectionTimes
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val codes = mutableSetOf<Int>()

        for (offset in 0 until DAYS_AHEAD) {
            val date = today.plusDays(offset.toLong())
            val week = WeekUtils.weekOf(startDate, date)
            val dayCourses = courses.filter { course ->
                course.dayOfWeek == date.dayOfWeek.value &&
                    WeekUtils.csvToWeeks(course.weeks).contains(week)
            }
            for (course in dayCourses) {
                val sectionTime = sectionTimes.getOrNull(course.startSection - 1) ?: continue
                val startTime = parseTime(sectionTime.start) ?: continue
                val startAt = date.atTime(startTime).atZone(ZoneId.systemDefault())
                val remindMillis = startAt
                    .minusMinutes(ClassReminder.LEAD_MINUTES.toLong())
                    .toInstant()
                    .toEpochMilli()
                // 提醒时间已经过了（包括课已经开始）就跳过
                if (remindMillis <= now) continue

                val requestCode = requestCode(date, course.startSection)
                if (!codes.add(requestCode)) continue

                val intent = Intent(context, ClassReminderReceiver::class.java).apply {
                    action = ACTION_CLASS_REMINDER
                    putExtra(EXTRA_ID, requestCode)
                    putExtra(EXTRA_COURSE, course.name)
                    putExtra(EXTRA_ROOM, course.room)
                    putExtra(EXTRA_START_LABEL, sectionTime.start)
                    putExtra(EXTRA_START_MILLIS, startAt.toInstant().toEpochMilli())
                }
                val pending = PendingIntent.getBroadcast(
                    context,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                setAlarm(am, remindMillis, pending)
            }
        }

        prefs.pendingAlarmCodes = codes.joinToString(",")
        scheduleDailyRefresh(context, am)
    }

    /** 当天/当周的提醒都清掉（关掉开关时也要把每日刷新停掉） */
    fun cancelAll(context: Context, prefs: AppPrefs) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        cancelPending(context, am, prefs)
        cancelDailyRefresh(context, am)
    }

    /**
     * 每一节用一个稳定的 requestCode：日期（epochDay）×100 + 节次。
     * 未来 8 天最多排几十个，int 完全放得下，也不会和每日刷新撞号。
     */
    private fun requestCode(date: LocalDate, section: Int): Int =
        date.toEpochDay().toInt() * 100 + section

    private fun setAlarm(am: AlarmManager, triggerAtMillis: Long, pending: PendingIntent) {
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        } else {
            // 用户没给「闹钟和提醒」权限时退一步：系统会在省电窗口里补发，可能晚几分钟
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        }
    }

    private fun scheduleDailyRefresh(context: Context, am: AlarmManager) {
        val nextRefresh = LocalDate.now()
            .plusDays(1)
            .atTime(0, 10)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        val intent = Intent(context, ClassReminderReceiver::class.java)
            .setAction(ACTION_DAILY_REFRESH)
        val pending = PendingIntent.getBroadcast(
            context,
            DAILY_REFRESH_REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextRefresh, pending)
    }

    private fun cancelDailyRefresh(context: Context, am: AlarmManager) {
        val intent = Intent(context, ClassReminderReceiver::class.java)
            .setAction(ACTION_DAILY_REFRESH)
        val pending = PendingIntent.getBroadcast(
            context,
            DAILY_REFRESH_REQUEST,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        am.cancel(pending)
        pending.cancel()
    }

    private fun cancelPending(context: Context, am: AlarmManager, prefs: AppPrefs) {
        val codes = prefs.pendingAlarmCodes
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() }
        for (code in codes) {
            val intent = Intent(context, ClassReminderReceiver::class.java)
                .setAction(ACTION_CLASS_REMINDER)
            val pending = PendingIntent.getBroadcast(
                context,
                code,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            ) ?: continue
            am.cancel(pending)
            pending.cancel()
        }
        prefs.pendingAlarmCodes = ""
    }

    private fun parseTime(text: String): LocalTime? {
        val parts = text.split(":")
        if (parts.size != 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return LocalTime.of(hour, minute)
    }
}
