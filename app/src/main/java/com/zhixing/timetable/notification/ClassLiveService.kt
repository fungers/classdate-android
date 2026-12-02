package com.zhixing.timetable.notification

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * 课程和日程的常驻前台服务。
 *
 * 通知里的剩余时间由系统 chronometer 自动更新，这里不再每分钟重建通知。
 * 服务只负责持有流体云、接受课前关键节点更新，并在课程结束后退出。
 */
class ClassLiveService : Service() {

    private var foregroundId: Int? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ClassReminder.ensureChannel(this)
        val session = LiveSessionStore(this).load()
        if (session == null || !session.activeAt(System.currentTimeMillis())) {
            shutdown(session?.id, cancelNotification = true)
            return START_NOT_STICKY
        }

        val refresh = intent?.getBooleanExtra(EXTRA_REFRESH_NOTIFICATION, true) ?: true
        val notificationExists = getSystemService(NotificationManager::class.java)
            ?.activeNotifications?.any { it.id == session.id } == true
        if (!refresh && foregroundId == session.id && notificationExists) {
            ClassReminderScheduler.continueSession(this, session, System.currentTimeMillis())
            return START_STICKY
        }

        val silent = intent?.getBooleanExtra(EXTRA_SILENT, true) ?: true
        if (!startForegroundSafely(session, silent)) {
            stopSelf()
            return START_NOT_STICKY
        }

        foregroundId = session.id
        lastHeartbeatElapsed = android.os.SystemClock.elapsedRealtime()
        ReminderDiagnostics.record("foreground_started")
        ClassReminderScheduler.continueSession(this, session, System.currentTimeMillis())
        return START_STICKY
    }

    /** 从最近任务划掉应用后，继续保留下课清理和 5 分钟生存检查。 */
    override fun onTaskRemoved(rootIntent: Intent?) {
        LiveSessionStore(this).load()?.takeIf { it.activeAt(System.currentTimeMillis()) }?.let {
            ClassReminderScheduler.continueSession(this, it, System.currentTimeMillis())
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        lastHeartbeatElapsed = null
        super.onDestroy()
    }

    private fun startForegroundSafely(session: ReminderSession, silent: Boolean): Boolean {
        val notification = ClassReminder.buildNotification(
            this,
            session,
            System.currentTimeMillis(),
            silent = silent
        )
        return runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(
                    session.id,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(session.id, notification)
            }
        }.onFailure { ReminderDiagnostics.record("foreground_failed", it) }.isSuccess
    }

    private fun shutdown(notificationId: Int?, cancelNotification: Boolean) {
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
        @Volatile
        private var lastHeartbeatElapsed: Long? = null

        /** 判断服务进程是否仍持有本次会话；看门狗每 5 分钟检查一次。 */
        fun isHealthy(): Boolean = LiveRefreshPolicy.healthy(
            lastHeartbeatElapsed,
            android.os.SystemClock.elapsedRealtime()
        )

        /**
         * refresh=true 用于课前 20/5/1 分钟和正式上课；
         * refresh=false 用于看门狗恢复，服务仍在时不会重复发布通知。
         */
        fun start(
            context: Context,
            silent: Boolean = true,
            refresh: Boolean = true
        ): Boolean {
            val ctx = context.applicationContext
            val intent = Intent(ctx, ClassLiveService::class.java).apply {
                putExtra(EXTRA_SILENT, silent)
                putExtra(EXTRA_REFRESH_NOTIFICATION, refresh)
            }
            return runCatching {
                ctx.startForegroundService(intent)
            }.onFailure {
                ReminderDiagnostics.record("service_start_failed", it)
            }.isSuccess
        }

        private const val EXTRA_SILENT = "extra_silent"
        private const val EXTRA_REFRESH_NOTIFICATION = "extra_refresh_notification"
    }
}
