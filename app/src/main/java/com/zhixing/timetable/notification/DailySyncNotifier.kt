package com.zhixing.timetable.notification

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.zhixing.timetable.MainActivity
import com.zhixing.timetable.R
import com.zhixing.timetable.sync.SyncOutcome
import com.zhixing.timetable.sync.dailySyncSummary

/** 独立通知渠道，不占用上课提醒/流体云的通知ID及会话。 */
object DailySyncNotifier {
    private const val CHANNEL = "daily_sync_summary"

    fun show(context: Context, owner: String, timetable: SyncOutcome?, grades: SyncOutcome?) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "每日同步结果", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "每天首次打开应用自动同步课表和成绩后的结果汇总"
        })
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
        val intent = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val details = dailySyncSummary(timetable, grades)
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_clock)
            .setContentTitle(if (timetable?.failed == true || grades?.failed == true) "每日同步结束，部分更新失败" else "每日同步已完成")
            .setContentText(details.replace("\n", "；"))
            .setStyle(Notification.BigTextStyle().bigText(details))
            .setContentIntent(intent)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .build()
        manager.notify("daily_sync_summary_$owner", 9912, notification)
    }
}
