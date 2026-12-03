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
 * Android 16（API 36）上走 Live Updates：BigTextStyle + 申请 promoted ongoing（不挂进度条），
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
    const val LEAD_MINUTES = ReminderTiming.LEAD_MINUTES

    /** 所有课程与日程流体云共用同一个通知槽位，切课时原地覆盖，杜绝双流体云残留 */
    const val LIVE_NOTIFICATION_ID = 9900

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
        return nm.areNotificationsEnabled() &&
            (nm.getNotificationChannel(CHANNEL_ID)?.importance ?: NotificationManager.IMPORTANCE_HIGH) >
            NotificationManager.IMPORTANCE_NONE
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
     * 弹一条上课提醒（课前 20 / 5 / 1 分钟、正式上课各调一次）。
     *
     * 先把会话存下来，再按需发布/更新胶囊，并让 [ClassLiveService] 常驻。
     * 通知内容没变时不重发，避免 ColorOS 每次更新都展开流体云；
     * App 被划掉后靠服务和 5 分钟看门狗继续活着，胶囊会一直显示到下课。
     *
     */
    fun showClassReminder(
        context: Context,
        id: Int,
        courseName: String,
        room: String,
        startMillis: Long,
        endMillis: Long,
        silent: Boolean = false,
        breakStartMillis: Long = 0L,
        isEvent: Boolean = false,
        leadMinutes: Int = com.zhixing.timetable.AppPrefs(context).reminderLeadMinutes
    ) {
        ensureChannel(context)
        val now = System.currentTimeMillis()
        // 系统延迟投递的旧闹钟不能让已经结束的课程重新出现。
        if (!ReminderSession(id, courseName, room, startMillis, endMillis, breakStartMillis, isEvent, leadMinutes).activeAt(now)) return
        val existing = LiveSessionStore(context).load()
        // 正在上的课优先：下一节的课前闹钟经常落在上一节还在上时触发，
        // 这种时候不能把胶囊抢过去，等下课那一刻的衔接广播再来换
        if (existing != null && !existing.isEvent && isEvent && existing.activeAt(now)) return
        if (existing != null && existing.isEvent == isEvent &&
            now < existing.endSafe && existing.startMillis < startMillis) return

        val session = ReminderSession(
            id = id,
            courseName = courseName,
            room = room,
            startMillis = startMillis,
            endMillis = endMillis,
            breakStartMillis = breakStartMillis,
            isEvent = isEvent,
            leadMinutes = leadMinutes
        )
        val switchedSession = existing == null || existing.id != session.id
        LiveSessionStore(context).save(session)

        // 切课或服务未运行时统一走 ClassLiveService.start：
        // 前台服务原地更新 LIVE_NOTIFICATION_ID 并按新课重新排分钟定时器，
        // 避免旧前台通知 cancel 失败导致状态栏残留「已下课」双流体云。
        if (switchedSession || !ClassLiveService.isRunning()) {
            if (!ClassLiveService.start(context, silent)) {
                postSession(context, session, now, silent)
            }
        } else {
            postSession(context, session, now, silent)
        }
        cancelStaleLiveNotifications(context, keepId = LIVE_NOTIFICATION_ID)
        ClassReminderScheduler.continueSession(context, session, now)
    }

    /** 过滤出需要清理的多余课程提醒通知 ID（不动当前槽位与测试通知） */
    internal fun staleLiveNotificationIds(
        activeIds: Iterable<Int>,
        keepId: Int? = LIVE_NOTIFICATION_ID
    ): List<Int> = activeIds.filter { it != TEST_NOTIFICATION_ID && it != keepId }.distinct()

    /** 清理本通知渠道里除 keepId 和测试通知以外的所有历史残留（兼容从老版本升级遗留的旧 ID 通知） */
    fun cancelStaleLiveNotifications(context: Context, keepId: Int? = LIVE_NOTIFICATION_ID) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val staleIds = runCatching {
            val channelIds = nm.activeNotifications
                ?.filter { notification ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        notification.notification?.channelId == CHANNEL_ID
                    } else true
                }
                ?.map { it.id }
                .orEmpty()
            staleLiveNotificationIds(channelIds, keepId)
        }.getOrDefault(emptyList())
        staleIds.forEach { nm.cancel(it) }
    }

    /** 通知内容的指纹：标题、正文、副标题、胶囊短字都算上 */
    internal fun signatureOf(
        session: ReminderSession,
        now: Long,
        style: Int = ReminderPresentation.STYLE_COUNTDOWN
    ): String {
        val display = ReminderPresentation.describe(session, now, style)
        return "${session.id}|${display.title}|${display.text}|${display.subLine}|${display.shortText}"
    }

    internal fun signatureOf(context: Context, session: ReminderSession, now: Long): String =
        signatureOf(session, now, com.zhixing.timetable.AppPrefs(context).reminderStyle)

    /**
     * 按当前状态发布或更新胶囊。
     *
     * 内容和上次一样、通知也还在时不重发：ColorOS 会把每次重发当成新内容展开流体云；
     * 使用「上下课时间」模式时同一状态内文案不变，可彻底跳过重复发布。
     *
     * @return 这次是否真的发了通知
     */
    fun postSession(context: Context, session: ReminderSession, now: Long, silent: Boolean): Boolean {
        if (!canPostNotifications(context)) return false
        val nm = context.getSystemService(NotificationManager::class.java) ?: return false
        val store = LiveSessionStore(context)
        val signature = signatureOf(context, session, now)
        val exists = runCatching {
            nm.activeNotifications?.any { it.id == LIVE_NOTIFICATION_ID } == true
        }.getOrDefault(false)
        if (exists && store.loadSignature() == signature) {
            cancelStaleLiveNotifications(context, keepId = LIVE_NOTIFICATION_ID)
            return false
        }

        val posted = runCatching {
            nm.notify(LIVE_NOTIFICATION_ID, buildNotification(context, session, now, silent))
        }.onFailure { ReminderDiagnostics.record("notify_failed", it) }.isSuccess
        if (posted) {
            store.saveSignature(signature)
            cancelStaleLiveNotifications(context, keepId = LIVE_NOTIFICATION_ID)
        }
        return posted
    }

    /**
     * 按「现在这个时刻」构建流体云通知，文案随用户选择的「倒计时 / 上下课时间」切换。
     */
    fun buildNotification(
        context: Context,
        session: ReminderSession,
        now: Long,
        silent: Boolean = false
    ): Notification {
        val startMillis = session.startMillis
        val endSafe = session.endSafe
        val started = now >= startMillis
        val style = com.zhixing.timetable.AppPrefs(context).reminderStyle
        val display = ReminderPresentation.describe(session, now, style)
        val title = display.title
        val text = display.text
        val subLine = display.subLine
        val shortText = display.shortText

        // 倒计时锚点：没上课就数到上课；已经上课就数到下课
        val anchor = if (started) endSafe else startMillis
        // 通知活到下课后再留 90 秒，上课期间一直挂着
        val dismissAfter = (endSafe - now + 90_000L)
            .coerceAtMost(4 * 60 * 60_000L)
            .coerceAtLeast(60_000L)

        val builder = baseBuilder(
            context = context,
            title = title,
            text = text,
            subText = subLine,
            whenMillis = startMillis,
            onlyAlertOnce = silent
        )
        // 只留文字样式，不再挂进度条：ColorOS 展开后会多出一条横向进度条，用户不要
        builder.setStyle(Notification.BigTextStyle().bigText(text))
        // 服务刷新时静默：不响铃、不震动，只有内容静静变（首条提醒仍然会响）
        if (silent) builder.setDefaults(0)
        applyLiveUpdate(
            builder = builder,
            dismissAfterMillis = dismissAfter,
            shortText = shortText,
            anchorMillis = anchor,
            showChronometer = false
        )
        return builder.build()
    }

    /** 设置页里的「测试通知」：马上弹一条同样的样式，2 分钟后自动消失 */
    fun showTestNotification(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        ensureChannel(context)

        val prefs = com.zhixing.timetable.AppPrefs(context)
        val now = System.currentTimeMillis()
        val lead = prefs.reminderLeadMinutes
        val startMillis = now + lead * 60_000L
        val sample = ReminderSession(
            id = TEST_NOTIFICATION_ID,
            courseName = "大学英语Ⅲ",
            room = "2教105",
            startMillis = startMillis,
            endMillis = startMillis + 40 * 60_000L,
            leadMinutes = lead
        )
        val display = ReminderPresentation.describe(sample, now, prefs.reminderStyle)
        val builder = baseBuilder(
            context = context,
            title = display.title,
            text = display.text,
            subText = display.subLine,
            whenMillis = startMillis
        )
        builder.setStyle(Notification.BigTextStyle().bigText(display.text))
        applyLiveUpdate(
            builder = builder,
            dismissAfterMillis = 2 * 60_000L,
            shortText = display.shortText,
            anchorMillis = startMillis,
            showChronometer = false
        )
        nm.notify(TEST_NOTIFICATION_ID, builder.build())
    }

    private fun baseBuilder(
        context: Context,
        title: String,
        text: String,
        subText: String,
        whenMillis: Long,
        onlyAlertOnce: Boolean = true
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
            .setOnlyAlertOnce(onlyAlertOnce)
            .setContentIntent(openAppIntent(context))

    /**
     * 通知上的时间显示。
     *
     * 系统按秒自己倒计时到 anchorMillis（课前数到上课，课中数到下课），
     * 不用我们每分钟唤醒进程去改文字，胶囊上的时间是真的在走。
     */
    private fun applyLiveUpdate(
        builder: Notification.Builder,
        dismissAfterMillis: Long,
        shortText: String,
        anchorMillis: Long,
        showChronometer: Boolean = true
    ) {
        builder.setTimeoutAfter(dismissAfterMillis)
        if (showChronometer) {
            builder
                .setWhen(anchorMillis)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        } else {
            // 关掉系统那个自动走秒的时间，把展开卡的第二行腾出来放教室，
            // 三行才会是「课程名 / 教室 / 倒计时」
            builder.setShowWhen(false)
        }
        if (Build.VERSION.SDK_INT < 36) return
        applyLiveUpdateFields(builder, shortText)
    }

    /**
     * Android 16 提升为胶囊的必备字段。
     * 样式用 BigTextStyle，不挂 ProgressStyle——进度条在 ColorOS 展开后会变成
     * 底部一条横向进度，用户不要这条横条。
     */
    @RequiresApi(36)
    private fun applyLiveUpdateFields(
        builder: Notification.Builder,
        shortText: String
    ) {
        builder
            .setCategory(Notification.CATEGORY_EVENT)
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
