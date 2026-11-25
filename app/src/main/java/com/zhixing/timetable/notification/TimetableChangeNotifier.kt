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
import com.zhixing.timetable.sync.TimetableChanges

/** 独立通知渠道，不占用上课提醒/流体云的通知ID及会话。 */
object TimetableChangeNotifier {
    private const val CHANNEL = "timetable_changes"

    fun show(context: Context, owner: String, changes: List<TimetableChanges.Change>) {
        if (changes.isEmpty()) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "教务变更提醒", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "课表同步后检测到的调课、停课或移除、教室变更"
        })
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        if (!manager.areNotificationsEnabled() || manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
        val intent = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val details = changes.take(20).joinToString("\n") { it.description() } +
            if (changes.size > 20) "\n另有${changes.size - 20}项，请打开课表查看。" else ""
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_clock)
            .setContentTitle("教务课表有${changes.size}项变更")
            .setContentText(changes.first().description())
            .setStyle(Notification.BigTextStyle().bigText(details))
            .setContentIntent(intent)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .build()
        manager.notify("timetable_changes_$owner", 9910, notification)
    }
}
