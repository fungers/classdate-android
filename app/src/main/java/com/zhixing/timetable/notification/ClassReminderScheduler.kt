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
    const val EXTRA_END_LABEL = "extra_end_label"
    const val EXTRA_START_MILLIS = "extra_start_millis"
    const val EXTRA_END_MILLIS = "extra_end_millis"
    const val EXTRA_MINUTES_LEFT = "extra_minutes_left"

    /**
     * 每节课要排的几个时刻（分钟，相对上课时间）：
     * 20 分钟弹胶囊，5 分钟和 1 分钟各刷新一次胶囊上的短文案，0 是正式上课。
     * 四个时刻用同一个通知 id，相当于同一条通知被就地更新，不会堆成四条。
     */
    private val OFFSET_MINUTES = intArrayOf(ClassReminder.LEAD_MINUTES, 5, 1, 0)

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
                val startMillis = date.atTime(startTime)
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                val endMillis = endMillisOf(date, startTime, sectionTime.end, startMillis)

                // 每节课排四个时刻：20 分钟弹胶囊，5 / 1 分钟刷新胶囊上的教室和进度，0 切成「正在上课」。
                // 万一前面那次被系统延后错过了，后面几次照样能把通知补上。
                OFFSET_MINUTES.forEachIndexed { slot, offsetMinutes ->
                    val triggerAt = startMillis - offsetMinutes * 60_000L
                    if (triggerAt <= now) return@forEachIndexed

                    val requestCode = requestCode(date, course.startSection, slot)
                    if (!codes.add(requestCode)) return@forEachIndexed

                    val intent = Intent(context, ClassReminderReceiver::class.java).apply {
                        action = ACTION_CLASS_REMINDER
                        putExtra(EXTRA_ID, notifyId(date, course.startSection))
                        putExtra(EXTRA_COURSE, course.name)
                        putExtra(EXTRA_ROOM, course.room)
                        putExtra(EXTRA_START_LABEL, sectionTime.start)
                        putExtra(EXTRA_END_LABEL, sectionTime.end)
                        putExtra(EXTRA_START_MILLIS, startMillis)
                        putExtra(EXTRA_END_MILLIS, endMillis)
                        putExtra(EXTRA_MINUTES_LEFT, offsetMinutes)
                    }
                    val pending = PendingIntent.getBroadcast(
                        context,
                        requestCode,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    setAlarm(am, triggerAt, pending)
                }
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
     * 通知 id：日期（epochDay）×100 + 节次。
     * 同一节课的四个闹钟都往这一个 id 上更新，用户只会看到一条通知。
     */
    private fun notifyId(date: LocalDate, section: Int): Int =
        date.toEpochDay().toInt() * 100 + section

    /**
     * 闹钟的 requestCode：日期（epochDay）×10000 + 节次×10 + 时刻序号。
     * 四个时刻各自独立，互不覆盖；int 上限远远够用，也不会和每日刷新撞号。
     */
    private fun requestCode(date: LocalDate, section: Int, slot: Int): Int =
        date.toEpochDay().toInt() * 10_000 + section * 10 + slot

    /** 下课时间点；跨零点的话顺延一天，取不到就按 45 分钟一节估 */
    private fun endMillisOf(
        date: LocalDate,
        startTime: LocalTime,
        endLabel: String,
        startMillis: Long
    ): Long {
        val endTime = parseTime(endLabel) ?: return startMillis + 45 * 60_000L
        val endDate = if (endTime.isBefore(startTime)) date.plusDays(1) else date
        return endDate.atTime(endTime)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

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
