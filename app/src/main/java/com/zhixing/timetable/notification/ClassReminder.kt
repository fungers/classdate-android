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
     * 弹一条上课提醒，或者就地更新已有的那条。
     *
     * 同一个通知 id 会在这几个时刻被重发：上课前 20 / 5 / 1 分钟、正式上课。
     * 每次都会把文字、胶囊短文案、进度条一起刷新，所以胶囊上的时间不会一直停在「20分钟后」。
     * 通知本身开了 chronometer，状态栏上会自己一秒一秒走，不用我们反复唤醒进程。
     *
     * @param minutesLeft 距上课还有几分钟，0 表示已经上课
     */
    fun showClassReminder(
        context: Context,
        id: Int,
        courseName: String,
        room: String,
        startLabel: String,
        endLabel: String,
        startMillis: Long,
        endMillis: Long,
        minutesLeft: Int
    ) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(context)

        val started = minutesLeft <= 0
        val roomLabel = compactRoom(room)
        // 展开态那行读起来是「课程名 · 教室 · 时间」：
        // 标题只放课程名，教室放到 subText，两处各管一段，不重复。
        val title = courseName.ifBlank {
            if (started) "正在上课" else "还有 $minutesLeft 分钟上课"
        }
        val leadText = if (started) "正在上课" else "还有 $minutesLeft 分钟上课"
        val timeRange =
            if (startLabel.isNotBlank() && endLabel.isNotBlank()) "$startLabel-$endLabel" else startLabel
        val text = listOf(leadText, timeRange)
            .filter { it.isNotBlank() }
            .joinToString(" · ")

        // 进度条：从提醒开始的那一刻 0%，到上课时 100%
        val progress = if (started) {
            100
        } else {
            ((LEAD_MINUTES - minutesLeft).coerceIn(0, LEAD_MINUTES) * 100) / LEAD_MINUTES
        }
        // 胶囊上那行短字：优先放教室，让用户一眼知道去哪上课；
        // 系统限制最多 7 个字，超出只会剩个图标，所以这里硬截。
        // 「还有多久」不在这里，交给通知头部的倒计时自己走。
        val shortText = when {
            started -> "上课中"
            room.isNotBlank() -> compactRoom(room)
            courseName.isNotBlank() -> courseName
            else -> "${minutesLeft}分钟后"
        }.take(7)

        val now = System.currentTimeMillis()
        val dismissAfter = if (started) {
            // 上课后到下课再多留一分半
            (endMillis - now + 90_000L).coerceAtLeast(60_000L)
        } else {
            // 提醒到上课后 5 分钟，之后由「上课」那次更新接管
            (startMillis - now + 5 * 60_000L).coerceAtLeast(60_000L)
        }

        val builder = baseBuilder(
            context = context,
            title = title,
            text = text,
            subText = roomLabel.ifBlank { "上课提醒" },
            whenMillis = startMillis
        )
        applyLiveUpdate(
            builder = builder,
            dismissAfterMillis = dismissAfter,
            shortText = shortText,
            progressPercent = progress,
            countDown = !started,
            anchorMillis = startMillis
        )
        nm.notify(id, builder.build())
    }

    /** 设置页里的「测试通知」：马上弹一条同样的样式，2 分钟后自动消失 */
    fun showTestNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(context)

        val now = System.currentTimeMillis()
        val startMillis = now + LEAD_MINUTES * 60_000L
        val builder = baseBuilder(
            context = context,
            title = "大学英语Ⅲ",
            text = "还有 $LEAD_MINUTES 分钟上课 · 08:00-08:40",
            subText = "2教105",
            whenMillis = startMillis
        )
        applyLiveUpdate(
            builder = builder,
            dismissAfterMillis = 2 * 60_000L,
            shortText = "2教105",
            progressPercent = 0,
            countDown = true,
            anchorMillis = startMillis
        )
        nm.notify(TEST_NOTIFICATION_ID, builder.build())
    }

    private fun baseBuilder(
        context: Context,
        title: String,
        text: String,
        subText: String,
        whenMillis: Long
    ): Notification.Builder =
        Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_clock)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(subText)
            .setCategory(Notification.CATEGORY_EVENT)
            .setColor(ACCENT_COLOR)
            .setWhen(whenMillis)
            .setShowWhen(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent(context))

    /**
     * 通知上的时间显示。
     *
     * countDown 时系统自己按秒倒计时到 anchorMillis，不倒数就一直正计时，
     * 这样状态栏/胶囊上的时间是真的在走，不用我们每分钟唤醒一次进程去改文字。
     */
    private fun applyLiveUpdate(
        builder: Notification.Builder,
        dismissAfterMillis: Long,
        shortText: String,
        progressPercent: Int,
        countDown: Boolean,
        anchorMillis: Long
    ) {
        builder
            .setWhen(anchorMillis)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(countDown)
            .setTimeoutAfter(dismissAfterMillis)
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

    /**
     * 教室名压到能塞进胶囊的程度。
     * 教务导出的教室常带校区前缀，比如「(罗文)2教105」，括号里那段对上课没意义，先剥掉。
     */
    private fun compactRoom(room: String): String =
        room.replace(Regex("^(（[^）]*）|\\([^)]*\\))"), "").trim().ifBlank { room.trim() }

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
