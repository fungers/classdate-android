package com.zhixing.timetable.notification

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * 课程和日程的常驻前台服务：按分钟检查一次状态，只有状态真的变了才更新通知。
 *
 * 文案是绝对时间（几点上课、几点下课），同一状态里内容不变，
 * [ClassReminder.postSession] 会跳过重复发布，不让流体云被每分钟的重发带着展开。
 * 服务健康时由此处更新；被冻结或回收后由精确闹钟和看门狗补救。
 */
class ClassLiveService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var foregroundId: Int? = null

    private val tick = object : Runnable {
        override fun run() {
            // 按分钟检查状态；内容没变时不会重发通知。
            val delay = refresh()
            if (delay <= 0L) return
            handler.postDelayed(this, delay)
        }
    }

    override fun onCreate() {
        super.onCreate()
        running = true
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ClassReminder.ensureChannel(this)
        val session = LiveSessionStore(this).load()
        if (session == null || !session.activeAt(System.currentTimeMillis())) {
            shutdown(cancelNotification = true)
            return START_NOT_STICKY
        }

        val silent = intent?.getBooleanExtra(EXTRA_SILENT, true) ?: true
        val now = System.currentTimeMillis()
        val store = LiveSessionStore(this)
        val notifyId = ClassReminder.LIVE_NOTIFICATION_ID
        val exists = notificationExists(notifyId)
        val signature = ClassReminder.signatureOf(this, session, now)
        // 已经在前台、通知也还在、内容没变：只清残留并续看门狗，不再重发
        if (foregroundId == notifyId && exists &&
            store.loadSignature() == signature
        ) {
            ClassReminder.cancelStaleLiveNotifications(this, keepId = notifyId)
            ClassReminderScheduler.armWatchdog(this)
            return START_STICKY
        }

        if (!startForegroundSafely(session, silent, now)) {
            // 保留会话和独立闹钟；结束这个未能晋升前台的服务，避免系统超时杀进程。
            noteStartResult(false)
            handler.removeCallbacks(tick)
            stopSelf()
            return START_NOT_STICKY
        }
        noteStartResult(true)
        foregroundId = notifyId
        store.saveSignature(signature)
        ClassReminder.cancelStaleLiveNotifications(this, keepId = notifyId)
        lastRefreshElapsed = android.os.SystemClock.elapsedRealtime()
        ReminderDiagnostics.record("foreground_started")
        handler.removeCallbacks(tick)
        // startForeground 已发布本次通知，不再立即重复 notify。
        val nextAt = ReminderTiming.nextRefreshAt(session.startMillis, session.endSafe, now)
        handler.postDelayed(tick, (nextAt - now).coerceAtLeast(1L))
        ClassReminderScheduler.armLiveTick(this, nextAt)
        ClassReminderScheduler.armWatchdog(this)
        return START_STICKY
    }

    /** 被划掉时留一个 5 分钟后的看门狗，尽量把自己拉回来 */
    override fun onTaskRemoved(rootIntent: Intent?) {
        LiveSessionStore(this).load()?.takeIf { it.activeAt(System.currentTimeMillis()) }?.let {
            ClassReminderScheduler.continueSession(this, it, System.currentTimeMillis())
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        lastRefreshElapsed = null
        running = false
        super.onDestroy()
    }

    /** 每个分钟边界检查一次状态；文案没变就不重发，会话结束后收尾。 */
    private fun refresh(): Long {
        val session = LiveSessionStore(this).load()
        val now = System.currentTimeMillis()
        if (session == null || !session.activeAt(now)) {
            shutdown(cancelNotification = true)
            return 0L
        }

        ClassReminder.postSession(this, session, now, silent = true)
        lastRefreshElapsed = android.os.SystemClock.elapsedRealtime()
        ClassReminderScheduler.armWatchdog(this)

        val nextAt = ReminderTiming.nextRefreshAt(session.startMillis, session.endSafe, now)
        ClassReminderScheduler.armLiveTick(this, nextAt)
        return (nextAt - now).coerceAtLeast(1L)
    }

    private fun notificationExists(id: Int): Boolean = runCatching {
        getSystemService(NotificationManager::class.java)?.activeNotifications?.any { it.id == id } == true
    }.getOrDefault(false)

    private fun startForegroundSafely(session: ReminderSession, silent: Boolean, now: Long): Boolean {
        val notification = ClassReminder.buildNotification(this, session, now, silent = silent)
        return runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                // Android 14 起必须显式给 type，清单里也声明了 specialUse
                startForeground(
                    ClassReminder.LIVE_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(ClassReminder.LIVE_NOTIFICATION_ID, notification)
            }
        }.onFailure { ReminderDiagnostics.record("foreground_failed", it) }.isSuccess
    }

    private fun shutdown(cancelNotification: Boolean) {
        handler.removeCallbacks(tick)
        ClassReminderScheduler.cancelLiveTick(this)
        ClassReminderScheduler.cancelWatchdog(this)
        LiveSessionStore(this).clear()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        foregroundId = null
        if (cancelNotification) {
            getSystemService(NotificationManager::class.java)?.cancel(ClassReminder.LIVE_NOTIFICATION_ID)
            ClassReminder.cancelStaleLiveNotifications(this, keepId = null)
        }
        stopSelf()
    }

    companion object {
        @Volatile private var lastRefreshElapsed: Long? = null

        @Volatile private var running: Boolean = false

        /** 连续启动失败次数；成功一次清零 */
        @Volatile private var startFailures: Int = 0

        /** 退避期内不再尝试拉起服务，只靠闹钟补发通知 */
        @Volatile private var nextStartAttemptAt: Long = 0L

        private const val EXTRA_SILENT = "extra_service_silent"

        /** 现在是否允许再尝试拉起服务 */
        fun canAttemptStart(now: Long = System.currentTimeMillis()): Boolean =
            now >= nextStartAttemptAt

        /** 记录一次启动结果：失败拉长下次尝试间隔，成功清零 */
        fun noteStartResult(success: Boolean, now: Long = System.currentTimeMillis()) {
            if (success) {
                startFailures = 0
                nextStartAttemptAt = 0L
                return
            }
            startFailures += 1
            nextStartAttemptAt = ServiceStartBackoff.nextAttemptAt(now, startFailures)
        }

        /** 服务实例是否还活着；进程被杀后会自然回到 false */
        fun isRunning(): Boolean = running

        /** 心跳使用单调时钟，改系统时间不会误判服务健康。 */
        fun isHealthy(): Boolean = LiveRefreshPolicy.healthy(
            lastRefreshElapsed, android.os.SystemClock.elapsedRealtime()
        )

        /**
         * 拉起服务。Android 12+ 后台启动前台服务有限制，这里用 runCatching 兜住：
         * 万一把服务拦了，调用方还会退回去直接发一条普通通知，不至于没提醒。
         *
         * @param silent 首次发布时要不要静音；只在建立会话的那条提醒里传 false
         */
        fun start(context: Context, silent: Boolean = true): Boolean {
            val ctx = context.applicationContext
            val intent = Intent(ctx, ClassLiveService::class.java)
                .putExtra(EXTRA_SILENT, silent)
            val started = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ctx.startForegroundService(intent)
                } else {
                    ctx.startService(intent)
                }
            }.onFailure { ReminderDiagnostics.record("service_start_failed", it) }.isSuccess
            noteStartResult(started)
            return started
        }
    }
}
