package com.zhixing.timetable.ui

import android.Manifest
import android.app.AlarmManager
import android.app.ActivityManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.platform.LocalLifecycleOwner
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.AppPrefs
import com.zhixing.timetable.BuildConfig
import com.zhixing.timetable.ZhiXingApp
import com.zhixing.timetable.notification.ClassReminder
import com.zhixing.timetable.util.SectionTime
import com.zhixing.timetable.util.SectionTimes
import com.zhixing.timetable.vm.TimetableUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * 独立设置页：课表外观、显示范围、学期与数据。
 *
 * 顶栏固定，内容区按屏幕宽度自适应（最宽 600dp 居中），横屏、平板都不会被拉成一张长条。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: TimetableUiState,
    onBack: () -> Unit,
    onThemeChange: (Int) -> Unit,
    onShowSaturday: (Boolean) -> Unit,
    onShowSunday: (Boolean) -> Unit,
    onShowOtherWeek: (Boolean) -> Unit,
    onSetSemesterStart: (LocalDate) -> Unit,
    onSetSectionTimes: (List<SectionTime>) -> Unit,
    onFontScaleChange: (Float) -> Unit,
    onReminderChange: (Boolean) -> Unit,
    onReminderLeadChange: (Int) -> Unit,
    onReminderStyleChange: (Int) -> Unit,
    onXgxtAccountChanged: () -> Unit,
    onClearXgxtAccount: () -> Unit,
    onTestNotification: () -> Unit,
    onUpdatePassword: () -> Unit,
    onClearCache: () -> Unit,
    onAutoCheckUpdateChange: (Boolean) -> Unit = {},
    onCheckUpdate: () -> Unit,
    onLogout: () -> Unit,
    onBackProgress: (Float) -> Unit = {}
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    // 通知权限改成「用到才要」：打开提醒开关、或点测试通知时才申请，不打扰刚进 App 的人
    fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

    val reminderPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onReminderChange(true)
        } else {
            Toast.makeText(context, "没给通知权限，上课提醒开不起来", Toast.LENGTH_SHORT).show()
        }
    }
    val testPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onTestNotification()
        } else {
            Toast.makeText(context, "没给通知权限，测试通知发不出来", Toast.LENGTH_SHORT).show()
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var capsuleStatus by remember { mutableStateOf(ClassReminder.liveUpdateStatus(context)) }
    fun exactAllowed() = Build.VERSION.SDK_INT < 31 ||
        context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
    fun backgroundRestricted() = Build.VERSION.SDK_INT >= 28 &&
        context.getSystemService(ActivityManager::class.java)?.isBackgroundRestricted == true
    var exactReady by remember { mutableStateOf(exactAllowed()) }
    var backgroundBlocked by remember { mutableStateOf(backgroundRestricted()) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                capsuleStatus = ClassReminder.liveUpdateStatus(context)
                exactReady = exactAllowed()
                backgroundBlocked = backgroundRestricted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var showDatePicker by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showSectionTimes by remember { mutableStateOf(false) }
    var showXgxtAccountDialog by remember { mutableStateOf(false) }

    // 系统侧滑返回：把手势进度实时抛给外层，设置页才能跟着手指往右走。
    // 提交（松手划过阈值）时进度流正常结束 → 关掉设置页；中途缩回去会取消，让外层弹回原位。
    PredictiveBackHandler(enabled = !showSectionTimes) { progressFlow ->
        try {
            progressFlow.collect { event -> onBackProgress(event.progress) }
            onBack()
        } catch (cancelled: CancellationException) {
            onBackProgress(0f)
            throw cancelled
        }
    }

    if (showSectionTimes) {
        SectionTimesScreen(
            times = state.sectionTimes,
            onBack = { showSectionTimes = false },
            onSave = { times ->
                onSetSectionTimes(times)
                showSectionTimes = false
            }
        )
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        SettingsTopBar(onBack = onBack, onLogout = onLogout)

        Column(
            Modifier
                .fillMaxSize()
                .edgeBounce().verticalScroll(rememberScrollState())
                .navigationBarsPadding()
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                        )
                        .padding(horizontal = 16.dp)
                ) {
                    Spacer(Modifier.height(10.dp))

                    SectionLabel("课表外观")
                    SettingsCard {
                        ThemeRow(selected = state.themeMode, onSelect = onThemeChange)
                        ItemDivider()
                        FontScaleRow(selected = state.fontScale, onSelect = onFontScaleChange)
                    }
                    Spacer(Modifier.height(16.dp))

                    SectionLabel("课表显示")
                    SettingsCard {
                        SwitchRow(
                            title = "显示周六",
                            checked = state.showSaturday,
                            onCheckedChange = onShowSaturday
                        )
                        ItemDivider()
                        SwitchRow(
                            title = "显示周日",
                            checked = state.showSunday,
                            onCheckedChange = onShowSunday
                        )
                        ItemDivider()
                        SwitchRow(
                            title = "显示非本周课程",
                            checked = state.showOtherWeek,
                            onCheckedChange = onShowOtherWeek,
                            showDivider = false
                        )
                    }
                    Spacer(Modifier.height(16.dp))

                    SectionLabel("学期")
                    SettingsCard {
                        NavRow(
                            title = "开学第一周",
                            subtitle = state.semesterStartMillis.toLocalDateOrNull()?.let { date ->
                                String.format("%d 年 %d 月 %d 日（周一）", date.year, date.monthValue, date.dayOfMonth)
                            } ?: "未设置",
                            onClick = { showDatePicker = true }
                        )
                        ItemDivider()
                        NavRow(
                            title = "当前学期",
                            subtitle = state.semesterName.ifBlank { "同步课表后自动获取" },
                            onClick = null,
                            trailing = "第 ${state.currentWeek} 周"
                        )
                    }
                    Spacer(Modifier.height(16.dp))

                    SectionLabel("课表时间")
                    SettingsCard {
                        NavRow(
                            title = "上课时间",
                            subtitle = state.sectionTimes.firstOrNull()?.let { first ->
                                "第 1 节 ${SectionTimes.rangeLabel(first)}，共 ${state.sectionTimes.size} 节"
                            } ?: "点这里逐节修改上下课时间",
                            onClick = { showSectionTimes = true },
                            showDivider = false
                        )
                    }
                    Spacer(Modifier.height(16.dp))

                    SectionLabel("上课提醒")
                    SettingsCard {
                        SwitchRow(
                            title = "上课前提醒",
                            checked = state.reminderEnabled,
                            onCheckedChange = { checked ->
                                when {
                                    !checked -> onReminderChange(false)
                                    hasNotificationPermission() -> onReminderChange(true)
                                    else -> reminderPermission.launch(
                                        Manifest.permission.POST_NOTIFICATIONS
                                    )
                                }
                            }
                        )
                        LeadMinutesRow(
                            selected = state.reminderLeadMinutes,
                            onSelect = onReminderLeadChange
                        )
                        ItemDivider()
                        ReminderStyleRow(
                            selected = state.reminderStyle,
                            onSelect = onReminderStyleChange
                        )
                        ItemDivider()
                        NavRow(
                            title = "胶囊通知",
                            subtitle = when (capsuleStatus) {
                                ClassReminder.LiveUpdateStatus.Ready -> "已开启"
                                ClassReminder.LiveUpdateStatus.NeedToggle -> "实时通知未开启"
                                ClassReminder.LiveUpdateStatus.NoPermission -> "通知权限未开启"
                                ClassReminder.LiveUpdateStatus.NotSupported -> "设备不支持胶囊"
                            },
                            onClick = { ClassReminder.openPromoteSettings(context) },
                            showDivider = true
                        )
                        NavRow(
                            title = "后台提醒",
                            subtitle = when {
                                backgroundBlocked -> "后台运行受限"
                                !exactReady -> "精确提醒未允许，可能延迟"
                                else -> "精确提醒已允许"
                            },
                            onClick = {
                                val action = if (!exactReady && Build.VERSION.SDK_INT >= 31)
                                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM
                                else Settings.ACTION_APPLICATION_DETAILS_SETTINGS
                                runCatching {
                                    context.startActivity(Intent(action, Uri.parse("package:${context.packageName}")))
                                }.onFailure {
                                    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${context.packageName}"))) }
                                }
                            }
                        )
                        NavRow(
                            title = "测试通知",
                            onClick = {
                                if (hasNotificationPermission()) {
                                    onTestNotification()
                                } else {
                                    testPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            showDivider = false
                        )
                    }
                    Spacer(Modifier.height(16.dp))

                    SectionLabel("账号")
                    SettingsCard {
                        NavRow(
                            title = "更新教务密码",
                            subtitle = state.studentNo.ifBlank { "未登录" },
                            onClick = onUpdatePassword,
                            showDivider = true
                        )
                        NavRow(
                            title = "学工系统账号",
                            subtitle = state.xgxtUsername.ifBlank { "未登录" },
                            onClick = { showXgxtAccountDialog = true },
                            showDivider = false
                        )
                    }
                    Spacer(Modifier.height(16.dp))

                    SectionLabel("数据")
                    SettingsCard {
                        NavRow(
                            title = "清除课表缓存",
                            onClick = { showClearConfirm = true },
                            showDivider = true
                        )
                        SwitchRow(
                            title = "自动检测更新",
                            checked = state.autoCheckUpdate,
                            onCheckedChange = onAutoCheckUpdateChange,
                            showDivider = true
                        )
                        NavRow(
                            title = "检查更新",
                            subtitle = when {
                                state.updateChecking -> "正在检查…"
                                state.updateDownloading -> "正在下载更新（${state.updateProgress}%）"
                                else -> ""
                            },
                            onClick = onCheckUpdate,
                            showDivider = true
                        )
                        NavRow(
                            title = "关于智行课程表",
                            onClick = { showAbout = true },
                            showDivider = false
                        )
                    }

                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = "v${BuildConfig.VERSION_NAME}",
                        modifier = Modifier.fillMaxWidth(),
                        fontSize = 10.5.sp,
                        textAlign = TextAlign.Center,
                        color = colors.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                    Spacer(Modifier.height(26.dp))
                }
            }
        }
    }

    // 开学日期选择
    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.semesterStartMillis.takeIf { it > 0L }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val millis = pickerState.selectedDateMillis
                    if (millis != null) {
                        onSetSemesterStart(
                            Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        )
                    }
                    showDatePicker = false
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消") }
            }
        ) {
            DatePicker(state = pickerState, showModeToggle = false, modifier = Modifier.edgeBounce().edgeBounce(horizontal = true))
        }
    }

    // 清缓存确认
    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            containerColor = colors.surface,
            shape = RoundedCornerShape(18.dp),
            title = { Text("清除课表缓存？", fontSize = 16.sp) },
            text = {
                Text(
                    "将删除本机保存的课程数据，之后点右上角刷新会重新从教务系统拉取。",
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onClearCache()
                    showClearConfirm = false
                }) { Text("清除", color = colors.error) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            }
        )
    }

    if (showAbout) {
        AboutDialog(onDismiss = { showAbout = false })
    }

    if (showXgxtAccountDialog) {
        XgxtAccountDialog(
            initialAccount = state.xgxtUsername,
            hasSavedAccount = state.xgxtUsername.isNotBlank(),
            onDismiss = { showXgxtAccountDialog = false },
            onSaved = {
                onXgxtAccountChanged()
                showXgxtAccountDialog = false
            },
            onClear = {
                onClearXgxtAccount()
                showXgxtAccountDialog = false
            }
        )
    }
}

/* ------------------------------------------------------------------ 顶栏 */

@Composable
private fun SettingsTopBar(onBack: () -> Unit, onLogout: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .statusBarsPadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .height(54.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回课表",
                    tint = colors.onSurface
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "设置",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
            }
            TextButton(onClick = onLogout) {
                Text("退出登录", fontSize = 11.5.sp, color = colors.error.copy(alpha = 0.9f))
            }
        }
        HorizontalDivider(color = colors.outlineVariant, thickness = 0.8.dp)
    }
}

/* ------------------------------------------------------------------ 组件 */

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 6.dp, bottom = 7.dp),
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(content = content)
    }
}

@Composable
private fun ItemDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 14.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
        thickness = 0.8.dp
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String = "",
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    showDivider: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(start = 14.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    color = colors.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
    if (showDivider) ItemDivider()
}

@Composable
private fun NavRow(
    title: String,
    subtitle: String = "",
    onClick: (() -> Unit)?,
    trailing: String? = null,
    showDivider: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    color = colors.onSurfaceVariant
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(text = trailing, fontSize = 11.sp, color = colors.onSurfaceVariant)
        }
        if (onClick != null) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = colors.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
    if (showDivider) ItemDivider()
}

@Composable
private fun ThemeRow(selected: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)) {
        Text(
            text = "主题",
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface
        )
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceVariant)
                .padding(3.dp)
        ) {
            listOf("跟随系统", "浅色", "深色").forEachIndexed { index, label ->
                val active = selected == index
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) colors.surface else Color.Transparent)
                        .clickable { onSelect(index) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) colors.primary else colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun FontScaleRow(selected: Float, onSelect: (Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)) {
        Text(
            text = "字体大小",
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface
        )
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceVariant)
                .padding(3.dp)
        ) {
            listOf("标准" to 1.0f, "大" to 1.1f, "特大" to 1.25f).forEach { (label, scale) ->
                val active = selected == scale
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) colors.surface else Color.Transparent)
                        .clickable { onSelect(scale) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) colors.primary else colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun LeadMinutesRow(selected: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)) {
        Text(
            text = "提前提醒",
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface
        )
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceVariant)
                .padding(3.dp)
        ) {
            AppPrefs.REMINDER_LEAD_OPTIONS.forEach { minutes ->
                val active = selected == minutes
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) colors.surface else Color.Transparent)
                        .clickable { onSelect(minutes) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${minutes}分",
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) colors.primary else colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ReminderStyleRow(selected: Int, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp)) {
        Text(
            text = "流体云文案",
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface
        )
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceVariant)
                .padding(3.dp)
        ) {
            listOf(
                "倒计时" to AppPrefs.REMINDER_STYLE_COUNTDOWN,
                "上下课时间" to AppPrefs.REMINDER_STYLE_ABSOLUTE
            ).forEach { (label, style) ->
                val active = selected == style
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) colors.surface else Color.Transparent)
                        .clickable { onSelect(style) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) colors.primary else colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun XgxtAccountDialog(
    initialAccount: String,
    hasSavedAccount: Boolean,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
    onClear: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as ZhiXingApp
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    var account by remember { mutableStateOf(initialAccount) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = colors.surface,
        shape = RoundedCornerShape(18.dp),
        title = { Text("学工系统账号", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column {
                OutlinedTextField(
                    value = account,
                    onValueChange = { account = it; error = null },
                    label = { Text("学工账号") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; error = null },
                    label = { Text("学工密码") },
                    singleLine = true,
                    enabled = !busy,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(error!!, fontSize = 12.sp, color = colors.error)
                }
                if (hasSavedAccount) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = onClear,
                        enabled = !busy
                    ) {
                        Text("清除已保存的学工账号", fontSize = 12.sp, color = colors.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    val trimmed = account.trim()
                    if (trimmed.isBlank() || password.isBlank()) {
                        error = "账号和密码都要填"
                        return@TextButton
                    }
                    scope.launch {
                        busy = true
                        error = null
                        try {
                            val previous = app.prefs.xgxtUsername.trim()
                            app.xgxtClient.login(trimmed, password)
                            if (previous.isNotBlank() && previous != trimmed) {
                                withContext(Dispatchers.IO) { app.xgxtCache.remove(previous) }
                            }
                            app.prefs.saveXgxtCredentials(trimmed, password)
                            Toast.makeText(context, "学工系统账号已更新", Toast.LENGTH_SHORT).show()
                            onSaved()
                        } catch (e: Exception) {
                            error = e.message?.takeIf { it.isNotBlank() } ?: "学工登录失败，请检查账号密码"
                            busy = false
                        }
                    }
                }
            ) {
                Text(if (busy) "验证中…" else "验证并保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("取消") }
        }
    )
}

/* ---------------------------------------------------------------- 关于页 */
@Composable
internal fun AboutDialog(onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("知道了") }
        },
        title = {
            Text("关于智行课程表", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        },
        text = {
            Column(Modifier.edgeBounce().verticalScroll(rememberScrollState())) {
                Text(
                    "版本 ${BuildConfig.VERSION_NAME}",
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "智行课程表是一款本地课表工具，可登录广西职业师范学院教务系统，自动解析并同步个人课表，支持周课表查看、周次切换、离线缓存与浅色/深色主题。",
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp,
                    color = colors.onSurface
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "数据来源",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface
                )
                Text(
                    "jw.gxvnu.edu.cn（正方教务系统）",
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "账号密码仅保存在本机，仅用于登录教务系统抓取课表；本应用不含广告、埋点与任何第三方统计。",
                    fontSize = 11.sp,
                    lineHeight = 17.sp,
                    color = colors.onSurfaceVariant
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp)
    )
}

private fun Long.toLocalDateOrNull(): LocalDate? {
    if (this <= 0L) return null
    return Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()
}
