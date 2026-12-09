package com.zhixing.timetable.notification

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.zhixing.timetable.AppPrefs
import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.util.SectionTime
import com.zhixing.timetable.util.WeekUtils
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 上课提醒的闹钟调度。
 *
 * 每次打开 App、课表刷新、改作息时间、开关提醒都会重排一遍：
 * 先取消上一批闹钟，再给未来 8 天里每一节有课的课排提醒闹钟；
 * 若 8 天之后还有课，只在下一节真正有课的课前窗口补一个续排闹钟，
 * 不在凌晨或无课时段唤醒手机。
 */
object ClassReminderScheduler {

    const val ACTION_CLASS_REMINDER = "com.zhixing.timetable.action.CLASS_REMINDER"
    const val ACTION_DAILY_REFRESH = "com.zhixing.timetable.action.DAILY_REFRESH"

    /** 5 分钟一次的看门狗：把被划掉/被杀掉的常驻服务拉回来 */
    const val ACTION_LIVE_WATCHDOG = "com.zhixing.timetable.action.LIVE_WATCHDOG"

    /** 每分钟把胶囊数字推到下一分钟，服务被杀也能靠它醒一次 */
    const val ACTION_LIVE_TICK = "com.zhixing.timetable.action.LIVE_TICK"

    const val EXTRA_ID = "extra_id"
    const val EXTRA_OWNER = "extra_owner"
    const val EXTRA_COURSE = "extra_course"
    const val EXTRA_ROOM = "extra_room"
    const val EXTRA_START_MILLIS = "extra_start_millis"
    const val EXTRA_END_MILLIS = "extra_end_millis"
    const val EXTRA_BREAK_START = "extra_break_start"
    const val EXTRA_IS_EVENT = "extra_is_event"
    const val EXTRA_LEAD_MINUTES = "extra_lead_minutes"

    /** 课后自动切下一节时用的静默标记：不打铃、不弹横幅，只是把内容换掉 */
    const val EXTRA_SILENT = "extra_silent"

    private const val DAILY_REFRESH_REQUEST = 9910

    /** 看门狗闹钟的 requestCode，跟每日刷新错开 */
    private const val WATCHDOG_REQUEST = 9921
    private const val LIVE_TICK_REQUEST = 9922

    /** 看门狗间隔：5 分钟 */
    const val WATCHDOG_INTERVAL_MS = 5 * 60_000L

    /** 往后排几天：App 一周内至少会打开一次，配合每日刷新就够连上了 */
    private const val DAYS_AHEAD = 8

    /** 课后切换用的 requestCode 槽位，跟课前四个时刻错开 */
    private const val HANDOVER_SLOT = 5

    /** 一条待注册的闹钟：只算不注册，方便先落盘再注册 */
    private data class PlannedAlarm(val requestCode: Int, val intent: Intent, val triggerAt: Long)

    /** 一次重排算出来的全部闹钟与补救时刻 */
    private class Plan(
        val alarms: List<PlannedAlarm> = emptyList(),
        val recoveryTimes: List<Long> = emptyList()
    )

    /** 算出未来 [DAYS_AHEAD] 天要注册的全部闹钟，不碰 AlarmManager */
    private fun buildPlan(
        context: Context,
        prefs: AppPrefs,
        courses: List<CourseEntity>,
        semesterStart: Long
    ): Plan {
        val startDate = Instant.ofEpochMilli(semesterStart)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
        val sectionTimes = prefs.sectionTimes
        val leadMinutes = prefs.reminderLeadMinutes
        val offsetMinutes = ReminderTiming.offsetMinutes(leadMinutes)
        val preMs = ReminderTiming.preMs(leadMinutes)
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val codes = mutableSetOf<Int>()
        val alarms = mutableListOf<PlannedAlarm>()
        val recoveryTimes = mutableListOf<Long>()

        for (offset in 0 until DAYS_AHEAD) {
            val date = today.plusDays(offset.toLong())
            val week = WeekUtils.weekOf(startDate, date)
            val dayCourses = courses.filter { course ->
                course.dayOfWeek == date.dayOfWeek.value &&
                    WeekUtils.csvToWeeks(course.weeks).contains(week)
            }
            // 按节次排一下，方便找到「这一节的下一节」
            val sortedCourses = ReminderTiming.sectionCourses(dayCourses, sectionTimes.size)
                .sortedBy { ReminderTiming.courseWindow(date, it, sectionTimes)?.first ?: Long.MAX_VALUE }
            for ((courseIndex, course) in sortedCourses.withIndex()) {
                val (startMillis, endMillis) = ReminderTiming.courseWindow(
                    date, course, sectionTimes
                ) ?: continue
                val previous = sortedCourses.take(courseIndex).lastOrNull { !it.isEvent }
                val previousEnd = previous?.let {
                    ReminderTiming.courseWindow(date, it, sectionTimes)?.second
                }
                val breakStart = if (course.isEvent) 0L else ReminderTiming.breakStart(previousEnd, startMillis, leadMinutes)

                // 每节课排课前提醒、5/1 分钟与正式上课时刻，同一通知 id 就地更新。
                offsetMinutes.forEachIndexed { slot, offsetMinute ->
                    val triggerAt = startMillis - offsetMinute * 60_000L
                    if (triggerAt <= now) return@forEachIndexed

                    val requestCode = courseRequestCode(date, course, slot)
                    if (!codes.add(requestCode)) return@forEachIndexed

                    val intent = Intent(context, ClassReminderReceiver::class.java).apply {
                        action = ACTION_CLASS_REMINDER
                        putExtra(EXTRA_OWNER, prefs.username.trim())
                        putExtra(EXTRA_ID, courseNotifyId(date, course))
                        putExtra(EXTRA_COURSE, course.name)
                        putExtra(EXTRA_IS_EVENT, course.isEvent)
                        putExtra(EXTRA_ROOM, course.room)
                        putExtra(EXTRA_START_MILLIS, startMillis)
                        putExtra(EXTRA_END_MILLIS, endMillis)
                        putExtra(EXTRA_BREAK_START, breakStart)
                        putExtra(EXTRA_LEAD_MINUTES, leadMinutes)
                        putExtra(EXTRA_SILENT, breakStart > 0L)
                    }
                    recoveryTimes += triggerAt
                    alarms += PlannedAlarm(requestCode, intent, triggerAt)
                }

                // 课后衔接：下课那一刻把胶囊内容换成下一节；下一门已进入提前窗口才衔接。
                val next = if (course.isEvent) null else sortedCourses.drop(courseIndex + 1).firstOrNull { !it.isEvent }
                if (next != null) {
                    val nextWindow = ReminderTiming.courseWindow(
                        date, next, sectionTimes
                    )
                    if (nextWindow != null) {
                        val (nextStartMillis, nextEndMillis) = nextWindow
                        val gap = nextStartMillis - endMillis
                        if (gap in 0..preMs) {
                            val triggerAt = endMillis + 100L
                            val requestCode = courseRequestCode(date, next, HANDOVER_SLOT)
                            if (triggerAt > now && codes.add(requestCode)) {
                                val intent =
                                    Intent(context, ClassReminderReceiver::class.java).apply {
                                        action = ACTION_CLASS_REMINDER
                                        putExtra(EXTRA_OWNER, prefs.username.trim())
                                        putExtra(EXTRA_ID, courseNotifyId(date, next))
                                        putExtra(EXTRA_COURSE, next.name)
                                        putExtra(EXTRA_IS_EVENT, next.isEvent)
                                        putExtra(EXTRA_ROOM, next.room)
                                        putExtra(EXTRA_START_MILLIS, nextStartMillis)
                                        putExtra(EXTRA_END_MILLIS, nextEndMillis)
                                        putExtra(EXTRA_BREAK_START, endMillis)
                                        putExtra(EXTRA_LEAD_MINUTES, leadMinutes)
                                        putExtra(EXTRA_SILENT, true)
                                    }
                                recoveryTimes += triggerAt
                                alarms += PlannedAlarm(requestCode, intent, triggerAt)
                            }
                        }
                    }
                }
            }
        }

        return Plan(alarms, recoveryTimes)
    }

    @Synchronized
    fun reschedule(context: Context, prefs: AppPrefs, courses: List<CourseEntity>, alertId: Int? = null) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val semesterStart = prefs.semesterStart
        val enabled = prefs.reminderEnabled && semesterStart > 0L && courses.isNotEmpty()
        val plan = if (enabled) buildPlan(context, prefs, courses, semesterStart) else Plan()

        // 先取消上一批，再把这次要用的 code 一起清一遍：即使 pendingAlarmCodes 丢失、
        // 或上次写回之前进程被杀，也不会留下再也取消不掉的旧闹钟。
        cancelPending(context, am, prefs, plan.alarms.map { it.requestCode })
        // 注册之前先落盘：注册中途被杀，下次重排依然能把这批闹钟取消掉。
        prefs.pendingAlarmCodes = plan.alarms.joinToString(",") { it.requestCode.toString() }

        if (!enabled) {
            cancelDailyRefresh(context, am)
            stopLiveSession(context)
            ReminderRecovery.cancel(context)
            return
        }

        plan.alarms.forEach { alarm ->
            val pending = PendingIntent.getBroadcast(
                context,
                alarm.requestCode,
                alarm.intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setAlarm(am, alarm.triggerAt, pending)
        }

        val startDate = Instant.ofEpochMilli(semesterStart)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
        val sectionTimes = prefs.sectionTimes
        val leadMinutes = prefs.reminderLeadMinutes
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val recoveryTimes = plan.recoveryTimes.toMutableList()

        val nextRefreshAt = nextClassRefreshAt(
            now = now,
            today = today,
            startDate = startDate,
            courses = courses,
            sectionTimes = sectionTimes,
            leadMinutes = leadMinutes
        )
        scheduleNextRefresh(context, am, nextRefreshAt)
        // 顺便看一下「现在」是不是正在某节课的窗口里：是的话把常驻服务拉起来
        syncLiveSession(context, prefs, courses, alertId)
        LiveSessionStore(context).load()?.let { recoveryTimes += it.endSafe + ReminderTiming.GRACE_MS }
        ReminderRecovery.schedule(context, ReminderRecoveryPolicy.nextAttempt(now, recoveryTimes))
    }

    /**
     * 找出 8 天排程窗口之后的下一节真实课程，只在它课前窗口唤醒续排，
     * 避免每天凌晨或无课日期空转叫醒手机。
     */
    internal fun nextClassRefreshAt(
        now: Long,
        today: LocalDate,
        startDate: LocalDate,
        courses: List<CourseEntity>,
        sectionTimes: List<SectionTime>,
        leadMinutes: Int = ReminderTiming.LEAD_MINUTES,
        daysAhead: Int = DAYS_AHEAD,
        searchDays: Int = 180,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        val preBufferMs = (leadMinutes.coerceIn(5, 60) + 2) * 60_000L
        for (offset in daysAhead until daysAhead + searchDays) {
            val date = today.plusDays(offset.toLong())
            val week = WeekUtils.weekOf(startDate, date)
            val dayCourses = courses.filter { course ->
                course.dayOfWeek == date.dayOfWeek.value &&
                    WeekUtils.csvToWeeks(course.weeks).contains(week)
            }
            if (dayCourses.isEmpty()) continue
            val earliestStart = ReminderTiming.sectionCourses(dayCourses, sectionTimes.size)
                .mapNotNull { ReminderTiming.courseWindow(date, it, sectionTimes, zone)?.first }
                .minOrNull() ?: continue
            val triggerAt = earliestStart - preBufferMs
            if (triggerAt > now) return triggerAt
        }
        return null
    }

    /**
     * 5 分钟一次的看门狗。
     *
     * 常驻服务被系统杀掉、或者 App 被划掉之后，靠这个闹钟每 5 分钟尝试把服务拉回来，
     * 服务一回来流体云就重新出现。服务和看门狗都会互相续命，所以不至于断掉。
     */
    fun armWatchdog(context: Context, delayMs: Long = WATCHDOG_INTERVAL_MS) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ClassReminderReceiver::class.java)
            .setAction(ACTION_LIVE_WATCHDOG)
        val pending = PendingIntent.getBroadcast(
            context,
            WATCHDOG_REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = System.currentTimeMillis() + delayMs
        setAlarm(am, triggerAt, pending)
    }

    /**
     * 每分钟的胶囊刷新闹钟。
     *
     * 胶囊上的「X分上课 / X分下课」是静态文字，系统不会替它数秒，只能到点重发通知。
     * 用精确闹钟唤醒，服务被划掉、被冻结也能在下一分钟把数字推上去，不依赖进程常驻。
     */
    fun armLiveTick(context: Context, atMillis: Long) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ClassReminderReceiver::class.java)
            .setAction(ACTION_LIVE_TICK)
        val pending = PendingIntent.getBroadcast(
            context,
            LIVE_TICK_REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        setAlarm(am, atMillis, pending)
    }

    fun cancelLiveTick(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ClassReminderReceiver::class.java)
            .setAction(ACTION_LIVE_TICK)
        val pending = PendingIntent.getBroadcast(
            context,
            LIVE_TICK_REQUEST,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        am.cancel(pending)
        pending.cancel()
    }

    fun cancelWatchdog(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, ClassReminderReceiver::class.java)
            .setAction(ACTION_LIVE_WATCHDOG)
        val pending = PendingIntent.getBroadcast(
            context,
            WATCHDOG_REQUEST,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        am.cancel(pending)
        pending.cancel()
    }

    /**
     * 找出现在该展示的那节课，存成会话并拉起常驻服务。
     * 正在上的优先；没有正在上的，就看 20 分钟内会不会上课。
     */
    fun syncLiveSession(context: Context, prefs: AppPrefs, courses: List<CourseEntity>, alertId: Int? = null) {
        if (!prefs.reminderEnabled) return
        val now = System.currentTimeMillis()
        val session = liveSessionAt(now, prefs, courses)
        if (session == null) {
            stopLiveSession(context)
            return
        }
        // 重排以最新课表与提醒配置为准，参数变化时重置旧会话。
        LiveSessionStore(context).load()?.takeIf {
            it.id != session.id || it.startMillis != session.startMillis ||
                it.isEvent != session.isEvent || it.leadMinutes != session.leadMinutes
        }?.let {
            stopLiveSession(context)
        }
        ClassReminder.showClassReminder(
            context, session.id, session.courseName, session.room,
            session.startMillis, session.endMillis,
            silent = session.id != alertId,
            breakStartMillis = session.breakStartMillis,
            isEvent = session.isEvent,
            leadMinutes = session.leadMinutes
        )
    }

    /** 不依赖前台服务启动成功，先把下一次刷新和补救续上。 */
    fun continueSession(context: Context, session: ReminderSession, now: Long) {
        armLiveTick(context, ReminderTiming.nextRefreshAt(session.startMillis, session.endSafe, now))
        armWatchdog(context)
    }

    fun stopLiveSession(context: Context) {
        cancelLiveTick(context)
        cancelWatchdog(context)
        val store = LiveSessionStore(context)
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        store.load()?.let { nm?.cancel(it.id) }
        nm?.cancel(ClassReminder.LIVE_NOTIFICATION_ID)
        store.clear()
        context.stopService(Intent(context, ClassLiveService::class.java))
        ClassReminder.cancelStaleLiveNotifications(context, keepId = null)
    }

    private fun liveSessionAt(
        now: Long,
        prefs: AppPrefs,
        courses: List<CourseEntity>
    ): ReminderSession? {
        val semesterStart = prefs.semesterStart
        if (semesterStart <= 0L || courses.isEmpty()) return null
        val startDate = Instant.ofEpochMilli(semesterStart)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
        val sectionTimes = prefs.sectionTimes
        val leadMinutes = prefs.reminderLeadMinutes
        val candidates = mutableListOf<ReminderSession>()

        // 昨天也看一眼，防止跨零点的课
        for (dayOffset in intArrayOf(-1, 0, 1)) {
            val date = LocalDate.now().plusDays(dayOffset.toLong())
            val week = WeekUtils.weekOf(startDate, date)
            val dayCourses = ReminderTiming.sectionCourses(courses.filter {
                it.dayOfWeek == date.dayOfWeek.value && WeekUtils.csvToWeeks(it.weeks).contains(week)
            }, sectionTimes.size).sortedBy { ReminderTiming.courseWindow(date, it, sectionTimes)?.first ?: Long.MAX_VALUE }
            for ((index, course) in dayCourses.withIndex()) {
                val (startMillis, endMillis) = ReminderTiming.courseWindow(
                    date, course, sectionTimes
                ) ?: continue
                val previousEnd = dayCourses.take(index).lastOrNull { !it.isEvent }?.let {
                    ReminderTiming.courseWindow(date, it, sectionTimes)?.second
                }
                candidates += ReminderSession(
                    id = courseNotifyId(date, course),
                    courseName = course.name,
                    room = course.room,
                    startMillis = startMillis,
                    endMillis = endMillis,
                    breakStartMillis = if (course.isEvent) 0L else ReminderTiming.breakStart(previousEnd, startMillis, leadMinutes),
                    isEvent = course.isEvent,
                    leadMinutes = leadMinutes
                )
            }
        }
        if (candidates.isEmpty()) return null

        return ReminderRecoveryPolicy.selectSession(candidates, now)
    }

    /**
     * 通知 id：日期（epochDay）×100 + 节次。
     * 同一节课的四个闹钟都往这一个 id 上更新，用户只会看到一条通知。
     */
    private fun courseNotifyId(date: LocalDate, course: CourseEntity): Int =
        if (!course.isEvent && course.customStartTime.isBlank()) notifyId(date, course.startSection)
        else (("$date|${course.id}").hashCode() and 0x3fffffff) or 0x40000000

    private fun courseRequestCode(date: LocalDate, course: CourseEntity, slot: Int): Int =
        if (!course.isEvent && course.customStartTime.isBlank()) requestCode(date, course.startSection, slot)
        else (("$date|${course.id}|$slot").hashCode() and 0x3fffffff) or 0x40000000

    private fun notifyId(date: LocalDate, section: Int): Int =
        date.toEpochDay().toInt() * 100 + section

    /**
     * 闹钟的 requestCode：日期（epochDay）×10000 + 节次×10 + 时刻序号。
     * 四个时刻各自独立，互不覆盖；int 上限远远够用，也不会和每日刷新撞号。
     */
    private fun requestCode(date: LocalDate, section: Int, slot: Int): Int =
        date.toEpochDay().toInt() * 10_000 + section * 10 + slot

    private fun setAlarm(am: AlarmManager, triggerAtMillis: Long, pending: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
                return
            }
        } catch (error: SecurityException) {
            // 检查后权限仍可能被撤销，退到非精确闹钟并保留补救任务。
            ReminderDiagnostics.record("exact_alarm_denied", error)
        }
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending) }
            .onFailure { ReminderDiagnostics.record("alarm_failed", it) }
    }

    private fun scheduleNextRefresh(context: Context, am: AlarmManager, triggerAtMillis: Long?) {
        if (triggerAtMillis == null) {
            cancelDailyRefresh(context, am)
            return
        }
        val intent = Intent(context, ClassReminderReceiver::class.java)
            .setAction(ACTION_DAILY_REFRESH)
        val pending = PendingIntent.getBroadcast(
            context,
            DAILY_REFRESH_REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        setAlarm(am, triggerAtMillis, pending)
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

    private fun cancelPending(
        context: Context,
        am: AlarmManager,
        prefs: AppPrefs,
        extraCodes: List<Int> = emptyList()
    ) {
        val codes = (prefs.pendingAlarmCodes
            .split(",")
            .mapNotNull { it.trim().toIntOrNull() } + extraCodes).distinct()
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

}
