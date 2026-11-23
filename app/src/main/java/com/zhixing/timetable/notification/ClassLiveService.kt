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
 * 上课期间常驻的前台服务，流体云就挂在它身上。
 *
 * 以前只靠 AlarmManager + 广播：App 被从后台划掉后，ColorOS 会冻结广播，
 * 胶囊再也不弹。改成前台服务后，只要服务活着胶囊就活着；服务内部每 5 分钟
 * 重发一次通知（顺手校准倒计时锚点），用户手动清掉通知也会自动长回来。
 * 下课后再留 2 分钟收工，不挂常驻通知。
 */
class ClassLiveService : Service() {

    private val handler = Handler(Looper.getMainLooper())

    private val tick = object : Runnable {
        override fun run() {
            // refresh 返回下次该隔多久再刷：课中和临上课时是 1 分钟，其余 5 分钟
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

        if (!startForegroundSafely(session)) {
            // 保留会话和独立闹钟；结束这个未能晋升前台的服务，避免系统超时杀进程。
            handler.removeCallbacks(tick)
            stopSelf()
            return START_NOT_STICKY
        }
        ReminderDiagnostics.record("foreground_started")
        handler.removeCallbacks(tick)
        handler.post(tick)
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
        super.onDestroy()
    }

    /**
     * 重建通知 + 续命看门狗。
     *
     * 返回下一次该隔多久刷新：课中、以及上课前 10 分钟内每分钟刷一次，
     * 让「还有 N 分钟」「距下课 N 分钟」按分钟走；其余时段 5 分钟就够了。
     * 返回 0 表示这节课已经结束、服务该收工。
     */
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
