package com.zhixing.timetable.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.BuildConfig
import com.zhixing.timetable.util.SectionTime
import com.zhixing.timetable.util.SectionTimes
import com.zhixing.timetable.util.WeekUtils
import com.zhixing.timetable.vm.TimetableUiState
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
    onClearCache: () -> Unit,
    onCheckUpdate: () -> Unit,
    onLogout: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var showDatePicker by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    var showSectionTimes by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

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
                .verticalScroll(rememberScrollState())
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

                    // 实时预览：改开关就能看到方格/浅色卡片的变化
                    TimetablePreview(state)
                    Spacer(Modifier.height(18.dp))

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
                            subtitle = weekdayHint(state, 6),
                            checked = state.showSaturday,
                            onCheckedChange = onShowSaturday
                        )
                        ItemDivider()
                        SwitchRow(
                            title = "显示周日",
                            subtitle = weekdayHint(state, 7),
                            checked = state.showSunday,
                            onCheckedChange = onShowSunday
                        )
                        ItemDivider()
                        SwitchRow(
                            title = "显示非本周课程",
                            subtitle = if (state.showOtherWeek) {
                                "其他周的课程以浅色卡片铺在课表里，本周课程仍是实色"
                            } else {
                                "关掉后只显示所选这一周排了的课"
                            },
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
                            } ?: "未设置，点这里选开学第一周周一的日期",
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

                    SectionLabel("数据")
                    SettingsCard {
                        NavRow(
                            title = "清除课表缓存",
                            subtitle = "清空本机缓存的课程，下拉刷新可重新同步",
                            onClick = { showClearConfirm = true }
                        )
                        ItemDivider()
                        NavRow(
                            title = "检查更新",
                            subtitle = when {
                                state.updateChecking -> "正在检查…"
                                state.updateDownloading -> "正在下载更新（${state.updateProgress}%）"
                                else -> "当前版本 v${BuildConfig.VERSION_NAME}"
                            },
                            onClick = onCheckUpdate
                        )
                        ItemDivider()
                        NavRow(
                            title = "关于智行课程表",
                            subtitle = "版本 ${BuildConfig.VERSION_NAME}",
                            onClick = { showAbout = true },
                            showDivider = false
                        )
                    }

                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = "设置只存在本机，换账号也不会丢",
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
            DatePicker(state = pickerState, showModeToggle = false)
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
                    "将删除本机保存的课程数据，下次下拉刷新会重新从教务系统拉取。",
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
                Text(
                    text = "课表外观与显示",
                    fontSize = 10.sp,
                    color = colors.onSurfaceVariant
                )
            }
            TextButton(onClick = onLogout) {
                Text("退出登录", fontSize = 11.5.sp, color = colors.error.copy(alpha = 0.9f))
            }
        }
        HorizontalDivider(color = colors.outlineVariant, thickness = 0.8.dp)
    }
}

/* ------------------------------------------------------------ 课表预览 */

@Composable
private fun TimetablePreview(state: TimetableUiState) {
    val colors = MaterialTheme.colorScheme
    val dark = LocalIsDarkTheme.current
    val days = state.visibleDays
    val rows = 4
    val rowHeight = 16.dp

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .border(0.8.dp, colors.outlineVariant, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "这样看",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurfaceVariant
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "${days.size} 天 × ${WeekUtils.TOTAL_SECTIONS} 节",
                fontSize = 10.sp,
                color = colors.onSurfaceVariant.copy(alpha = 0.85f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            days.forEach { day ->
                Text(
                    text = WeekUtils.weekdayShort(day),
                    modifier = Modifier.weight(1f),
                    fontSize = 9.sp,
                    textAlign = TextAlign.Center,
                    color = colors.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth().height(rowHeight * rows)) {
            days.forEachIndexed { index, _ ->
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    // 本周课程：实色卡片
                    if (index == 0) {
                        PreviewBlock(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowHeight * 2)
                                .padding(1.dp),
                            color = courseColor("高等数学", dark),
                            ghost = false,
                            dark = dark,
                            label = "课"
                        )
                    }
                    if (index == 1) {
                        PreviewBlock(
                            modifier = Modifier
                                .offset(y = rowHeight)
                                .fillMaxWidth()
                                .height(rowHeight)
                                .padding(1.dp),
                            color = courseColor("大学英语", dark),
                            ghost = false,
                            dark = dark
                        )
                    }
                    // 其他周课程：浅色描边
                    if (state.showOtherWeek && index == 3) {
                        PreviewBlock(
                            modifier = Modifier
                                .offset(y = rowHeight)
                                .fillMaxWidth()
                                .height(rowHeight * 2)
                                .padding(1.dp),
                            color = courseColor("电路分析", dark),
                            ghost = true,
                            dark = dark
                        )
                    }
                    if (state.showOtherWeek && index == days.size - 1) {
                        PreviewBlock(
                            modifier = Modifier
                                .offset(y = rowHeight * 2)
                                .fillMaxWidth()
                                .height(rowHeight)
                                .padding(1.dp),
                            color = courseColor("体育", dark),
                            ghost = true,
                            dark = dark
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (state.showOtherWeek) "实色是本周课，浅色是其他周" else "只画所选这一周排了的课",
            fontSize = 9.5.sp,
            color = colors.onSurfaceVariant.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun PreviewBlock(
    modifier: Modifier,
    color: Color,
    ghost: Boolean,
    dark: Boolean,
    label: String? = null
) {
    Box(
        modifier
            .clip(RoundedCornerShape(3.dp))
            .background(if (ghost) color.copy(alpha = if (dark) 0.22f else 0.4f) else color)
            .then(
                if (ghost) {
                    Modifier.border(
                        width = 1.dp,
                        color = lerp(
                            color,
                            MaterialTheme.colorScheme.onSurfaceVariant,
                            0.45f
                        ),
                        shape = RoundedCornerShape(3.dp)
                    )
                } else {
                    Modifier
                }
            )
    ) {
        if (label != null) {
            Text(
                text = label,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                fontSize = 8.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (dark) Color(0xFFE8EBF2) else Color(0xFF1B2433)
            )
        }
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
    subtitle: String,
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
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 10.5.sp,
                lineHeight = 15.sp,
                color = colors.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
    if (showDivider) ItemDivider()
}

@Composable
private fun NavRow(
    title: String,
    subtitle: String,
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
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontSize = 10.5.sp,
                lineHeight = 15.sp,
                color = colors.onSurfaceVariant
            )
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
        Spacer(Modifier.height(2.dp))
        Text(
            text = "跟随系统会随手机的深浅色自动切换",
            fontSize = 10.5.sp,
            color = colors.onSurfaceVariant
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
        Spacer(Modifier.height(2.dp))
        Text(
            text = "只放大界面文字，课表格子里的字保持原样，避免课程名换行",
            fontSize = 10.5.sp,
            color = colors.onSurfaceVariant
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

/** 这个学期有几门课排在周六/周日，写进副标题提醒一下 */private fun weekdayHint(state: TimetableUiState, day: Int): String {
    val count = state.courses.count { it.dayOfWeek == day }
    val dayLabel = "周${WeekUtils.weekdayShort(day)}"
    return when {
        count == 1 -> "本学期有 1 门课排在$dayLabel，关掉后课表里看不到它"
        count > 1 -> "本学期有 $count 门课排在$dayLabel，关掉后课表里看不到它们"
        else -> "本学期${dayLabel}没有课，关掉能让课表更宽"
    }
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
            Column {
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
