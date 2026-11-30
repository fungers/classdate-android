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
 * 课程和日程的常驻前台服务：按分钟更新文案，系统负责秒级倒计时。
 * 服务健康时由此处单独更新；精确闹钟负责冻结或回收后的补救。
 * 下课后的收尾与下一节衔接仍沿用现有会话规则。
 */
class ClassLiveService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var foregroundId: Int? = null

    private val tick = object : Runnable {
        override fun run() {
            // 按倒计时分钟边界安排下一次刷新。
            val delay = refresh()
            if (delay <= 0L) return
            handler.postDelayed(this, delay)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ClassReminder.ensureChannel(this)
        val session = LiveSessionStore(this).load()
        if (session == null || !session.activeAt(System.currentTimeMillis())) {
            shutdown(session?.id, cancelNotification = true)
            return START_NOT_STICKY
        }

        // 已在前台的同一会话仅交给定时刷新，避免每分钟重复提升前台通知。
        if (foregroundId == session.id && isHealthy()) return START_STICKY
        if (!startForegroundSafely(session)) {
            // 保留会话和独立闹钟；结束这个未能晋升前台的服务，避免系统超时杀进程。
            handler.removeCallbacks(tick)
            stopSelf()
            return START_NOT_STICKY
        }
        foregroundId = session.id
        lastRefreshElapsed = android.os.SystemClock.elapsedRealtime()
        ReminderDiagnostics.record("foreground_started")
        handler.removeCallbacks(tick)
        // startForeground 已发布本次通知，不再立即重复 notify。
        val nextAt = ReminderTiming.nextRefreshAt(session.startMillis, session.endSafe, System.currentTimeMillis())
        handler.postDelayed(tick, (nextAt - System.currentTimeMillis()).coerceAtLeast(1L))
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
        super.onDestroy()
    }

    /** 每个分钟边界更新一次，并续接恢复闹钟；会话结束后收尾。 */
    private fun refresh(): Long {
        val session = LiveSessionStore(this).load()
        val now = System.currentTimeMillis()
        if (session == null || !session.activeAt(now)) {
            shutdown(session?.id, cancelNotification = true)
            return 0L
        }

        val nm = getSystemService(NotificationManager::class.java)
        if (nm != null && ClassReminder.canPostNotifications(this)) {
            runCatching { nm.notify(session.id, ClassReminder.buildNotification(this, session, now, silent = true)) }
                .onFailure { ReminderDiagnostics.record("notify_failed", it) }
        }
        lastRefreshElapsed = android.os.SystemClock.elapsedRealtime()
        ClassReminderScheduler.armWatchdog(this)

        val nextAt = ReminderTiming.nextRefreshAt(session.startMillis, session.endSafe, now)
        ClassReminderScheduler.armLiveTick(this, nextAt)
        return (nextAt - now).coerceAtLeast(1L)
    }

    private fun startForegroundSafely(session: ReminderSession): Boolean {
        val notification = ClassReminder.buildNotification(this, session, System.currentTimeMillis(), silent = true)
        return runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                // Android 14 起必须显式给 type，清单里也声明了 specialUse
                startForeground(session.id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(session.id, notification)
            }
        }.onFailure { ReminderDiagnostics.record("foreground_failed", it) }.isSuccess
    }

    private fun shutdown(notificationId: Int?, cancelNotification: Boolean) {
        handler.removeCallbacks(tick)
        ClassReminderScheduler.cancelLiveTick(this)
        ClassReminderScheduler.cancelWatchdog(this)
        LiveSessionStore(this).clear()
        if (cancelNotification && notificationId != null) {
            getSystemService(NotificationManager::class.java)?.cancel(notificationId)
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    companion object {
        @Volatile private var lastRefreshElapsed: Long? = null

        /** 心跳使用单调时钟，改系统时间不会误判服务健康。 */
        fun isHealthy(): Boolean = LiveRefreshPolicy.healthy(
            lastRefreshElapsed, android.os.SystemClock.elapsedRealtime()
        )

        /**
         * 拉起服务。Android 12+ 后台启动前台服务有限制，这里用 runCatching 兜住：
         * 万一把服务拦了，调用方还会退回去直接发一条普通通知，不至于没提醒。
         */
        fun start(context: Context): Boolean {
            val ctx = context.applicationContext
            val intent = Intent(ctx, ClassLiveService::class.java)
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ctx.startForegroundService(intent)
                } else {
                    ctx.startService(intent)
                }
            }.onFailure { ReminderDiagnostics.record("service_start_failed", it) }.isSuccess
        }
    }
}
