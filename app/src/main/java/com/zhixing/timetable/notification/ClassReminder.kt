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
import android.os.Bundle
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.zhixing.timetable.MainActivity
import com.zhixing.timetable.R

/**
 * 上课提醒通知。
 *
 * Android 16（API 36）上走 Live Updates：ProgressStyle + 申请 promoted ongoing，
 * 系统会把它渲染成状态栏胶囊（ColorOS 16 上就是「流体云」），锁屏和通知栏里
 * 显示一条带进度条的实时通知。低版本、或者系统没允许胶囊时，自动回退成
 * 普通的高优先级通知，功能不受影响。
 *
 * 官方要求（缺一条就不会提升为胶囊）：
 * 1. 清单里声明 POST_PROMOTED_NOTIFICATIONS
 * 2. 用 EXTRA_REQUEST_PROMOTED_ONGOING 这个 extra 申请，不是 FLAG_PROMOTED_ONGOING
 * 3. style 必须是标准样式 / BigTextStyle / CallStyle / ProgressStyle / MetricStyle
 * 4. 必须 ongoing，必须有 contentTitle，不能有自定义 RemoteViews，不能 colorized
 * 5. 渠道重要性不能是 IMPORTANCE_MIN
 * 6. 用户在系统设置里给这个 App 开了「实时通知 / 实时更新」
 */
object ClassReminder {

    const val CHANNEL_ID = "class_reminder"

    /** 提前多少分钟提醒 */
    const val LEAD_MINUTES = 20

    /** 测试通知用固定 id，重复点只留一条 */
    const val TEST_NOTIFICATION_ID = 9901

    /** 和 App 主题主色一致，胶囊和进度条都用这个蓝 */
    private const val ACCENT_COLOR = 0xFF3D6FE0.toInt()

    /**
     * 申请提升为胶囊用的 extra。
     * Notification.FLAG_PROMOTED_ONGOING 是系统回填的结果标志（只能读），
     * 拿它去 setFlag 申请是没效果的，官方指定用这个 extra。
     */
    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"

    /** 设置页要显示的胶囊状态 */
    enum class LiveUpdateStatus(val text: String) {
        Ready("已开启，上课前会弹状态栏胶囊"),
        NeedToggle("系统还没允许实时通知，点这里去打开"),
        NoPermission("通知权限没开，先允许通知"),
        NotSupported("这台手机不支持胶囊，会走普通通知")
    }

    /** 通知渠道建一次就够，重复调用没有副作用 */
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "上课提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "上课前 ${LEAD_MINUTES} 分钟提醒，Android 16 上会显示为胶囊通知"
            enableVibration(true)
            setShowBadge(true)
        }
        nm.createNotificationChannel(channel)
    }

    /** 通知能不能发出去：Android 13+ 要运行时权限，再叠一层系统总开关 */
    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        return nm.areNotificationsEnabled()
    }

    /** 系统是否允许把通知提升成胶囊（用户可以在设置里关掉） */
    fun canPromote(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        return nm.canPostPromotedNotifications()
    }

    /** 设置页上显示的一句话状态 */
    fun liveUpdateStatus(context: Context): LiveUpdateStatus {
        if (Build.VERSION.SDK_INT < 36) return LiveUpdateStatus.NotSupported
        if (!canPostNotifications(context)) return LiveUpdateStatus.NoPermission
        return if (canPromote(context)) LiveUpdateStatus.Ready else LiveUpdateStatus.NeedToggle
    }

    /** 跳到系统里「实时通知 / 流体云」的开关页，进不去就退回应用通知设置 */
    fun openPromoteSettings(context: Context) {
        val pkg = context.packageName
        if (Build.VERSION.SDK_INT >= 36) {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
        val fallback = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(fallback) }
    }

    /**
     * 弹一条上课提醒。
     * 通知会在课程开始 5 分钟后自动消失，不用自己再去清。
     */
    fun showClassReminder(
        context: Context,
        id: Int,
        courseName: String,
        room: String,
        startLabel: String,
        startMillis: Long
    ) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(context)

        val text = listOf(courseName, room, startLabel)
            .filter { it.isNotBlank() }
            .joinToString(" · ")

        val builder = baseBuilder(
            context = context,
            title = "还有 ${LEAD_MINUTES} 分钟上课",
            text = text,
            whenMillis = startMillis
        )
        val dismissAfter = (LEAD_MINUTES + 5) * 60_000L
        applyLiveUpdate(builder, dismissAfter, "20分钟后", progressPercent = 0)
        nm.notify(id, builder.build())
    }

    /** 设置页里的「测试通知」：马上弹一条同样的样式，2 分钟后自动消失 */
    fun showTestNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(context)

        val builder = baseBuilder(
            context = context,
            title = "上课提醒测试",
            text = "大学英语Ⅲ · (罗文)2教105 · 08:00",
            whenMillis = System.currentTimeMillis() + LEAD_MINUTES * 60_000L
        )
        applyLiveUpdate(builder, 2 * 60_000L, "测试通知", progressPercent = 0)
        nm.notify(TEST_NOTIFICATION_ID, builder.build())
    }

    private fun baseBuilder(
        context: Context,
        title: String,
        text: String,
        whenMillis: Long
    ): Notification.Builder =
        Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_clock)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText("上课提醒")
            .setCategory(Notification.CATEGORY_EVENT)
            .setColor(ACCENT_COLOR)
            .setWhen(whenMillis)
            .setShowWhen(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent(context))

    /**
     * Android 16 上补上胶囊需要的字段；低版本只设自动消失时间。
     * 申请提升后如果系统不认（没开实时通知、渠道被降级），
     * 系统会当成普通通知显示，不会丢。
     */
    private fun applyLiveUpdate(
        builder: Notification.Builder,
        dismissAfterMillis: Long,
        shortText: String,
        progressPercent: Int
    ) {
        builder.setTimeoutAfter(dismissAfterMillis)
        if (Build.VERSION.SDK_INT < 36) return
        applyLiveUpdateFields(builder, shortText, progressPercent)
    }

    @RequiresApi(36)
    private fun applyLiveUpdateFields(
        builder: Notification.Builder,
        shortText: String,
        progressPercent: Int
    ) {
        val style = Notification.ProgressStyle()
            .setStyledByProgress(false)
            .setProgress(progressPercent.coerceIn(0, 100))
            .setProgressSegments(
                listOf(
                    Notification.ProgressStyle.Segment(100).setColor(ACCENT_COLOR)
                )
            )

        builder
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setStyle(style)
            // 官方硬性要求：必须 ongoing，否则不提升
            .setOngoing(true)
            // 胶囊上那行短文字，超过 7 个字系统会只留图标
            .setShortCriticalText(shortText)
            // 申请提升为胶囊
            .addExtras(
                Bundle().apply {
                    putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
                }
            )
    }

    private fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
