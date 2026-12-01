package com.zhixing.timetable.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.BuildConfig
import com.zhixing.timetable.util.SchoolCalendars
import com.zhixing.timetable.vm.TimetableUiState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 顶栏和底部操作固定，中间信息可滚动，避免大字号或横屏时入口被挤出屏幕。 */
internal fun settingsDrawerWidth(screenWidthDp: Int) =
    (screenWidthDp * 0.86f).coerceAtMost(320f).dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsDrawer(
    state: TimetableUiState,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGrades: () -> Unit,
    onOpenXgxt: () -> Unit,
    onOpenCalendar: () -> Unit,
    onOpenUpdates: () -> Unit,
    onLogout: () -> Unit,
    onCheckUpdate: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val drawerWidth = settingsDrawerWidth(LocalConfiguration.current.screenWidthDp)
    val latestUpdate = state.updateRecords.firstOrNull()
    val today = LocalDate.now()
    val calendarStatus = SchoolCalendars.forDate(today).let { year ->
        val week = year.weekOf(today)
        if (week != null) "${year.label} 学年 · 第 $week 周" else "${year.label} 学年 · 假期"
    }
    val updateStatus = latestUpdate?.let { record ->
        val time = DateTimeFormatter.ofPattern("M/d HH:mm")
            .format(Instant.ofEpochMilli(record.at).atZone(ZoneId.systemDefault()))
        "最近 $time · ${record.items.size} 项变更"
    } ?: "还没有记录"

    ModalDrawerSheet(
        modifier = Modifier.width(drawerWidth),
        drawerContainerColor = colors.surface,
        drawerShape = RectangleShape
    ) {
        Column(Modifier.fillMaxHeight()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "智行课程表",
                    modifier = Modifier.weight(1f),
                    fontSize = 15.sp, lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "关闭侧边栏", modifier = Modifier.size(20.dp))
                }
            }

            Column(
                Modifier.weight(1f).edgeBounce().verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
            ) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(colors.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            state.studentName.take(1).ifBlank { "学" },
                            fontSize = 18.sp, lineHeight = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onPrimaryContainer
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            state.studentName.ifBlank { "未登录" },
                            fontSize = 16.sp, lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (state.studentNo.isNotBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(state.studentNo, fontSize = 11.sp, lineHeight = 15.sp, color = colors.onSurfaceVariant)
                        }
                        if (state.className.isNotBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                state.className,
                                fontSize = 11.sp, lineHeight = 15.sp,
                                color = colors.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceVariant.copy(alpha = 0.45f))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (state.semesterName.isNotBlank()) {
                        Text(
                            state.semesterName,
                            fontSize = 11.sp, lineHeight = 15.sp,
                            color = colors.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DrawerMetric("当前周", "第 ${state.currentWeek} 周", Modifier.weight(1f))
                        DrawerMetric("课程数", "${state.courses.size}", Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
                    Spacer(Modifier.height(8.dp))
                    val syncTime = if (state.lastSyncMillis > 0L) {
                        DateTimeFormatter.ofPattern("M/d HH:mm")
                            .format(Instant.ofEpochMilli(state.lastSyncMillis).atZone(ZoneId.systemDefault()))
                    } else "未同步"
                    Text(
                        "上次同步  $syncTime",
                        fontSize = 10.sp, lineHeight = 14.sp,
                        color = colors.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(16.dp))
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceVariant.copy(alpha = 0.3f))
                ) {
                    DrawerAction("成绩查询", Icons.Default.Star, onClick = onOpenGrades)
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 46.dp, end = 12.dp),
                        color = colors.outlineVariant.copy(alpha = 0.6f)
                    )
                    DrawerAction("学工系统", Icons.Default.Person, onClick = onOpenXgxt)
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 46.dp, end = 12.dp),
                        color = colors.outlineVariant.copy(alpha = 0.6f)
                    )
                    DrawerAction(
                        title = "校历",
                        icon = Icons.Default.DateRange,
                        status = calendarStatus,
                        onClick = onOpenCalendar
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 46.dp, end = 12.dp),
                        color = colors.outlineVariant.copy(alpha = 0.6f)
                    )
                    DrawerAction(
                        title = "课表更新记录",
                        icon = Icons.Default.List,
                        status = updateStatus,
                        onClick = onOpenUpdates
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 46.dp, end = 12.dp),
                        color = colors.outlineVariant.copy(alpha = 0.6f)
                    )
                    DrawerAction("设置", Icons.Default.Settings, onClick = onOpenSettings)
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 46.dp, end = 12.dp),
                        color = colors.outlineVariant.copy(alpha = 0.6f)
                    )
                    DrawerAction(
                        title = "检查更新",
                        icon = Icons.Default.Refresh,
                        status = when {
                            state.updateChecking -> "正在检查…"
                            state.updateDownloading -> "下载中 ${state.updateProgress}%"
                            else -> null
                        },
                        onClick = {
                            onClose()
                            onCheckUpdate()
                        }
                    )
                }
                Spacer(Modifier.height(20.dp))
            }

            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = {
                    onLogout()
                    onClose()
                }) {
                    Text("退出登录", fontSize = 12.sp, lineHeight = 16.sp, color = colors.error)
                }
                Spacer(Modifier.weight(1f))
                Text("v${BuildConfig.VERSION_NAME}", fontSize = 10.sp, lineHeight = 14.sp, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun DrawerMetric(label: String, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(label, fontSize = 11.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(3.dp))
        Text(
            value,
            fontSize = 17.sp, lineHeight = 21.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DrawerAction(title: String, icon: ImageVector, status: String? = null, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 52.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.5.sp, lineHeight = 17.5.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
            if (!status.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(status, fontSize = 11.sp, lineHeight = 15.sp, color = colors.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}
