package com.zhixing.timetable.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.BuildConfig
import com.zhixing.timetable.SavedAccount
import com.zhixing.timetable.network.UpdateInfo
import com.zhixing.timetable.util.SectionTime
import com.zhixing.timetable.util.WeekUtils
import com.zhixing.timetable.vm.CourseItem
import com.zhixing.timetable.vm.TimetableUiState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

private val TIME_COLUMN_WIDTH = 38.dp
private val SECTION_HEIGHT = 62.dp
/** 上午/下午/晚上之间的午休空档，额外撑开这么高，卡片才不会被看成连成一整节 */
private val SECTION_LONG_BREAK = 14.dp

private fun timeToMinutes(text: String): Int? {
    val pieces = text.split(":")
    if (pieces.size != 2) return null
    val hour = pieces[0].toIntOrNull() ?: return null
    val minute = pieces[1].toIntOrNull() ?: return null
    return hour * 60 + minute
}

/** 相邻两节之间空档 ≥45 分钟就算一天里的分段（上午 / 下午 / 晚上） */
private fun isLongBreak(current: SectionTime?, next: SectionTime?): Boolean {
    if (current == null || next == null) return false
    val end = timeToMinutes(current.end) ?: return false
    val start = timeToMinutes(next.start) ?: return false
    return start - end >= 45
}

/**
 * 课表主页：顶部日期与周次 + 网格课表 + 侧边设置抽屉。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimetableScreen(
    state: TimetableUiState,
    onSelectWeek: (Int) -> Unit,
    onToday: () -> Unit,
    onRefresh: () -> Unit,
    onSwitchAccount: (SavedAccount) -> Unit,
    onAddAccount: () -> Unit,
    onSetSemesterStart: (LocalDate) -> Unit,
    onClearCache: () -> Unit,
    onLogout: () -> Unit,
    onThemeChange: (Int) -> Unit,
    onConsumeMessage: () -> Unit,
    onCheckUpdate: () -> Unit,
    onStartUpdate: () -> Unit,
    onDismissUpdate: () -> Unit,
    onShowSaturday: (Boolean) -> Unit,
    onShowSunday: (Boolean) -> Unit,
    onShowOtherWeek: (Boolean) -> Unit,
    onSetSectionTimes: (List<SectionTime>) -> Unit,
    onFontScaleChange: (Float) -> Unit,
    onReminderChange: (Boolean) -> Unit,
    onTestNotification: () -> Unit
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var detailCourse by remember { mutableStateOf<CourseItem?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    // 0 = 课表页，1 = 设置页全屏。系统侧滑返回时这个值直接跟着手指走，
    // 所以设置页是「跟手」退出的，不是播一段固定动画。
    val settingsProgress = remember { Animatable(0f) }

    fun openSettings() {
        showSettings = true
        scope.launch {
            settingsProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(300, easing = FastOutSlowInEasing)
            )
        }
    }

    fun closeSettings() {
        scope.launch {
            settingsProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(220, easing = FastOutSlowInEasing)
            )
            showSettings = false
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            onConsumeMessage()
        }
    }

    // 抽屉打开时，返回键先关抽屉，而不是直接退出 App
    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    Box(Modifier.fillMaxSize()) {
        // 课表页常驻在最底下：设置页盖在上面，侧滑返回时它会跟着手指从左边回位。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = settingsProgress.value
                    translationX = -size.width * 0.22f * p
                    alpha = 1f - 0.6f * p
                }
        ) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    SettingsDrawer(
                        state = state,
                        onClose = { scope.launch { drawerState.close() } },
                        onOpenSettings = {
                            scope.launch { drawerState.close() }
                            openSettings()
                        },
                        onLogout = onLogout,
                        onCheckUpdate = onCheckUpdate
                    )
                }
            ) {
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        topBar = {
                            TimetableHeader(
                                state = state,
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                onSelectWeek = onSelectWeek,
                                onToday = onToday,
                                onRefresh = onRefresh,
                                onSwitchAccount = onSwitchAccount,
                                onAddAccount = onAddAccount
                            )
                        }
                    ) { innerPadding ->
                    // 不再用下拉刷新：同步统一走右上角的刷新按钮，避免和左右滑切周抢手势
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                            )
                            .padding(innerPadding)
                            .navigationBarsPadding()
                    ) {
                        if (state.courses.isEmpty()) {
                            EmptyTimetable(state, onRefresh)
                        } else {
                            WeekPager(
                                state = state,
                                onCourseClick = { detailCourse = it },
                                onSelectWeek = onSelectWeek
                            )
                        }
                    }
                }
            }
        }

        // 设置页盖在最上层，位置完全由 settingsProgress 决定：
        // 常态是 1（铺满），侧滑返回时跟着手指走，就能看到它一点点退出去、课表页一点点回来。
        if (showSettings) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = (1f - settingsProgress.value) * size.width
                    }
            ) {
                SettingsScreen(
                    state = state,
                    onBack = { closeSettings() },
                    onBackProgress = { progress ->
                        if (progress <= 0f) {
                            // 手势中途缩回去，弹回原位
                            scope.launch { settingsProgress.animateTo(1f, tween(160)) }
                        } else {
                            // 跟手：手指走到哪，设置页就退到哪
                            scope.launch { settingsProgress.snapTo(1f - progress) }
                        }
                    },
                    onThemeChange = onThemeChange,
                    onShowSaturday = onShowSaturday,
                    onShowSunday = onShowSunday,
                    onShowOtherWeek = onShowOtherWeek,
                    onSetSemesterStart = onSetSemesterStart,
                    onSetSectionTimes = onSetSectionTimes,
                    onFontScaleChange = onFontScaleChange,
                    onReminderChange = onReminderChange,
                    onTestNotification = onTestNotification,
                    onClearCache = onClearCache,
                    onCheckUpdate = onCheckUpdate,
                    onLogout = onLogout
                )
            }
        }

        // 设置页里操作完也会提示，snackbar 得跟着浮在上面
        if (showSettings) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            )
        }
    }

    detailCourse?.let { course ->
        CourseDetailDialog(course = course, onDismiss = { detailCourse = null })
    }

    // 发现新版本弹窗（下载中也复用同一个弹窗显示进度）
    val update = state.updateInfo
    if (update != null && state.updateDialogVisible) {
        UpdateDialog(
            info = update,
            downloading = state.updateDownloading,
            progress = state.updateProgress,
            onStart = onStartUpdate,
            onDismiss = onDismissUpdate
        )
    }
}

/* ------------------------------------------------------------------ 顶部栏 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimetableHeader(
    state: TimetableUiState,
    onOpenDrawer: () -> Unit,
    onSelectWeek: (Int) -> Unit,
    onToday: () -> Unit,
    onRefresh: () -> Unit,
    onSwitchAccount: (SavedAccount) -> Unit,
    onAddAccount: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var weekMenuExpanded by remember { mutableStateOf(false) }
    var accountMenuExpanded by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Default.Menu, contentDescription = "设置", tint = colors.onSurface)
            }

            Column(Modifier.weight(1f)) {
                Box {
                    Text(
                        text = "第 ${state.selectedWeek} 周",
                        fontSize = 17.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { weekMenuExpanded = true }
                            .padding(horizontal = 10.dp)
                    )
                    DropdownMenu(
                        expanded = weekMenuExpanded,
                        onDismissRequest = { weekMenuExpanded = false },
                        modifier = Modifier.heightIn(max = 380.dp),
                        containerColor = colors.surface,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        for (week in 1..state.maxWeek) {
                            DropdownMenuItem(
                                modifier = Modifier.height(40.dp),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                                text = {
                                    Text(
                                        text = if (week == state.currentWeek) "第 $week 周（本周）" else "第 $week 周",
                                        fontSize = 13.sp
                                    )
                                },
                                onClick = {
                                    onSelectWeek(week)
                                    weekMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                val todayDate = LocalDate.now()
                Text(
                    text = String.format(
                        "%d/%02d/%02d",
                        todayDate.year,
                        todayDate.monthValue,
                        todayDate.dayOfMonth
                    ),
                    modifier = Modifier.padding(start = 10.dp, top = 1.dp),
                    fontSize = 11.sp,
                    lineHeight = 13.sp,
                    color = colors.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }

            // 已经在当前周了，「今天」就没必要占位置
            if (state.selectedWeek != state.currentWeek) {
                TextButton(onClick = onToday) {
                    Text("今天", fontSize = 12.sp, color = colors.primary)
                }
            }

            // 右上角账号头像：点一下就能切到别的账号的课表
            Box {
                IconButton(
                    onClick = { accountMenuExpanded = true },
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(colors.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = state.studentName.take(1).ifBlank { "学" },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onPrimaryContainer
                        )
                    }
                }

                DropdownMenu(
                    expanded = accountMenuExpanded,
                    onDismissRequest = { accountMenuExpanded = false },
                    containerColor = colors.surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.width(268.dp)
                ) {
                    state.savedAccounts.forEach { account ->
                        val isCurrent = account.studentId == state.currentAccountId
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (isCurrent) colors.primary.copy(alpha = 0.14f)
                                                else colors.surfaceVariant
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = account.name.take(1)
                                                .ifBlank { account.studentId.take(1) },
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isCurrent) colors.primary else colors.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = account.name.ifBlank { account.studentId },
                                            fontSize = 13.5.sp,
                                            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                            color = colors.onSurface
                                        )
                                        Text(
                                            text = listOf(account.studentId, account.className)
                                                .filter { it.isNotBlank() }
                                                .joinToString(" · "),
                                            fontSize = 10.sp,
                                            color = colors.onSurfaceVariant
                                        )
                                    }
                                }
                            },
                            trailingIcon = {
                                if (isCurrent) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "当前账号",
                                        tint = colors.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            onClick = {
                                accountMenuExpanded = false
                                onSwitchAccount(account)
                            }
                        )
                    }

                    HorizontalDivider(color = colors.outlineVariant)

                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("添加其他账号", fontSize = 13.sp, color = colors.primary)
                            }
                        },
                        onClick = {
                            accountMenuExpanded = false
                            onAddAccount()
                        }
                    )
                }
            }

            // 刷新：点击后原地转圈，别只是图标一动不动
            if (state.isRefreshing) {
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary
                    )
                }
            } else {
                IconButton(onClick = onRefresh, modifier = Modifier.size(44.dp)) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = "刷新",
                        tint = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/* -------------------------------------------------------------- 星期表头 */

@Composable
private fun DayHeader(state: TimetableUiState, week: Int) {
    val colors = MaterialTheme.colorScheme
    val startDate = state.semesterStartMillis.toLocalDateOrNull()
    val today = LocalDate.now()
    val days = state.visibleDays

    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
        ) {
            Spacer(Modifier.width(TIME_COLUMN_WIDTH))
            for (day in days) {
                val isToday = today.dayOfWeek.value == day && week == state.currentWeek
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = WeekUtils.weekdayShort(day),
                        fontSize = 12.sp,
                        lineHeight = 13.sp,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                        color = if (isToday) colors.primary else colors.onSurface
                    )
                    Text(
                        text = if (startDate != null) WeekUtils.dateLabel(startDate, week, day) else "",
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        color = if (isToday) colors.primary else colors.onSurfaceVariant
                    )
                }
            }
        }
        HorizontalDivider(color = colors.outlineVariant, thickness = 0.8.dp)

        // 其他周课程打开时给个图例，浅色卡片不至于看得莫名其妙
        if (state.showOtherWeek) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = TIME_COLUMN_WIDTH + 4.dp, top = 4.dp, bottom = 1.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.primary.copy(alpha = 0.28f))
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "浅色卡片 = 其他周的课程",
                    fontSize = 9.sp,
                    color = colors.onSurfaceVariant.copy(alpha = 0.85f)
                )
            }
        }
    }
}

/* -------------------------------------------------------------- 课表网格 */

/**
 * 按周分页的课表。
 *
 * 用 HorizontalPager 而不是自己算手势：手指拖动时页面跟着走、松手按速度吸附到下一页，
 * 这些是系统控件的标准手感，连带着惯性动画都不用自己写。
 * 两头的状态要双向同步：滑完一页回写 ViewModel，顶栏点了箭头/选了周再带动画滚过去。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WeekPager(
    state: TimetableUiState,
    onCourseClick: (CourseItem) -> Unit,
    onSelectWeek: (Int) -> Unit
) {
    val pageCount = state.maxWeek.coerceAtLeast(1)
    val pagerState = rememberPagerState(
        initialPage = (state.selectedWeek - 1).coerceIn(0, pageCount - 1)
    ) { pageCount }

    // 滑动停稳 → 回写当前周，顶栏「第 X 周」跟着变。
    // selectedWeek 必须经 rememberUpdatedState 读取：LaunchedEffect(pagerState) 只在首次组合时启动一次，
    // 直接闭包捕获的话读到的永远是启动那一刻的旧周次，滑回原来那一周时会被判成「没变」而跳过，顶栏就不刷新。
    val latestWeek = rememberUpdatedState(state.selectedWeek)
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page + 1 != latestWeek.value) onSelectWeek(page + 1)
        }
    }

    // 外部改周（点箭头、选周菜单、点「今天」）→ 带动画滚到那一页
    LaunchedEffect(state.selectedWeek, pageCount) {
        val target = (state.selectedWeek - 1).coerceIn(0, pageCount - 1)
        if (pagerState.currentPage != target && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(target)
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize()
    ) { page ->
        val week = page + 1
        Column(Modifier.fillMaxSize()) {
            DayHeader(state, week)
            TimetableGrid(
                state = state,
                week = week,
                onCourseClick = onCourseClick
            )
        }
    }
}

@Composable
private fun TimetableGrid(
    state: TimetableUiState,
    week: Int,
    onCourseClick: (CourseItem) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val dark = LocalIsDarkTheme.current
    val scrollState = rememberScrollState()
    val days = state.visibleDays

    // 格子宽度固定，字号跟着设置放大会让课程名换行，所以网格内使用原始字号
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, 1.0f)
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.surface)
                .verticalScroll(scrollState)
        ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val dayWidth: Dp = (maxWidth - TIME_COLUMN_WIDTH) / days.size

            // 每两节之间是否是一天里的分段（5→6 是午休、10→11 是晚饭档），这些位置额外留白
            val sectionTimes = state.sectionTimes
            val longBreaks = List(WeekUtils.TOTAL_SECTIONS) { index ->
                if (index >= WeekUtils.TOTAL_SECTIONS - 1) {
                    false
                } else {
                    isLongBreak(
                        sectionTimes.getOrNull(index),
                        sectionTimes.getOrNull(index + 1)
                    )
                }
            }
            val extrasBefore = IntArray(WeekUtils.TOTAL_SECTIONS + 1)
            for (index in 0 until WeekUtils.TOTAL_SECTIONS) {
                extrasBefore[index + 1] = extrasBefore[index] + if (longBreaks[index]) 1 else 0
            }
            // 第 section 节（从 1 开始）的顶部偏移，已经把午休空档算进去
            fun topOf(section: Int): Dp =
                SECTION_HEIGHT * (section - 1) + SECTION_LONG_BREAK * extrasBefore[section - 1]

            val totalHeight = SECTION_HEIGHT * WeekUtils.TOTAL_SECTIONS +
                SECTION_LONG_BREAK * extrasBefore[WeekUtils.TOTAL_SECTIONS]

            // 一门课跨过午休时（例如 4-7 节），在空档处拆成两段，上午一节块、下午一节块
            fun segmentsOf(course: CourseItem): List<Pair<Int, Int>> {
                val segments = mutableListOf<Pair<Int, Int>>()
                var start = course.startSection
                for (section in course.startSection until course.endSection) {
                    if (longBreaks.getOrElse(section - 1) { false }) {
                        segments.add(start to section)
                        start = section + 1
                    }
                }
                segments.add(start to course.endSection)
                return segments
            }

            Row(Modifier.fillMaxWidth().height(totalHeight)) {
                // 左侧节次列（每节固定 SECTION_HEIGHT，午休空档单独占位，文字才不会下坠）
                Column(Modifier.width(TIME_COLUMN_WIDTH).fillMaxHeight()) {
                    for (index in 0 until WeekUtils.TOTAL_SECTIONS) {
                        Box(
                            Modifier
                                .height(SECTION_HEIGHT)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "${index + 1}",
                                    fontSize = 11.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurfaceVariant
                                )
                                val time = state.sectionTimes.getOrNull(index)
                                if (time != null) {
                                    Text(
                                        text = time.start,
                                        fontSize = 7.5.sp,
                                        lineHeight = 8.5.sp,
                                        color = colors.onSurfaceVariant.copy(alpha = 0.7f)
                                    )
                                    Text(
                                        text = time.end,
                                        fontSize = 7.5.sp,
                                        lineHeight = 8.5.sp,
                                        color = colors.onSurfaceVariant.copy(alpha = 0.7f)
                                    )
                                }
                            }
                            if (index != WeekUtils.TOTAL_SECTIONS - 1) {
                                // 画在格子内部，不额外占高度
                                Box(
                                    Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(0.6.dp)
                                        .background(colors.outlineVariant.copy(alpha = 0.6f))
                                )
                            }
                        }
                        if (longBreaks[index]) {
                            Spacer(Modifier.height(SECTION_LONG_BREAK))
                        }
                    }
                }

                // 课程列（列数跟着设置走）
                for (day in days) {
                    Box(
                        Modifier
                            .width(dayWidth)
                            .fillMaxHeight()
                    ) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .width(0.7.dp)
                                .background(colors.outlineVariant.copy(alpha = 0.7f))
                        )

                        // 节次分隔横线
                        for (index in 1 until WeekUtils.TOTAL_SECTIONS) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .offset(y = topOf(index + 1))
                                    .height(0.6.dp)
                                    .background(colors.outlineVariant.copy(alpha = 0.6f))
                            )
                        }

                        val dayCourses = state.courses.filter { it.dayOfWeek == day }
                        val inWeek = dayCourses.filter { it.weeks.contains(week) }
                        val otherWeek = if (state.showOtherWeek) {
                            dayCourses.filterNot { it.weeks.contains(week) }
                        } else {
                            emptyList()
                        }

                        // 先铺其他周的浅色卡片，本周课程压在上面
                        if (otherWeek.isNotEmpty()) {
                            layoutCourses(otherWeek).forEach { layout ->
                                val laneWidth = dayWidth / layout.laneCount
                                segmentsOf(layout.course).forEach { (startSection, endSection) ->
                                    val top = topOf(startSection)
                                    val cardHeight = topOf(endSection + 1) - topOf(startSection)
                                    Box(
                                        Modifier
                                            .offset(x = laneWidth * layout.lane, y = top)
                                            .width(laneWidth)
                                            .height(cardHeight)
                                            .padding(horizontal = 1.5.dp, vertical = 1.5.dp)
                                    ) {
                                        CourseCard(
                                            course = layout.course,
                                            modifier = Modifier.fillMaxSize(),
                                            ghost = true,
                                            visibleSpan = endSection - startSection + 1,
                                            onClick = { onCourseClick(layout.course) }
                                        )
                                    }
                                }
                            }
                        }

                        layoutCourses(inWeek).forEach { layout ->
                            val laneWidth = dayWidth / layout.laneCount
                            segmentsOf(layout.course).forEach { (startSection, endSection) ->
                                val top = topOf(startSection)
                                val cardHeight = topOf(endSection + 1) - topOf(startSection)
                                Box(
                                    Modifier
                                        .offset(x = laneWidth * layout.lane, y = top)
                                        .width(laneWidth)
                                        .height(cardHeight)
                                        .padding(horizontal = 1.5.dp, vertical = 1.5.dp)
                                ) {
                                    CourseCard(
                                        course = layout.course,
                                        modifier = Modifier.fillMaxSize(),
                                        visibleSpan = endSection - startSection + 1,
                                        onClick = { onCourseClick(layout.course) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
    }
}

/** 课程卡片布局结果 */
private data class LaidOutCourse(val course: CourseItem, val lane: Int, val laneCount: Int)

/**
 * 计算同一天内课程的泳道，避免重叠卡片互相遮挡。
 */
private fun layoutCourses(courses: List<CourseItem>): List<LaidOutCourse> {
    if (courses.isEmpty()) return emptyList()
    val sorted = courses.sortedWith(compareBy({ it.startSection }, { -it.endSection }))
    val clusters = mutableListOf<MutableList<CourseItem>>()
    for (course in sorted) {
        val last = clusters.lastOrNull()
        val lastEnd = last?.maxOfOrNull { it.endSection } ?: 0
        if (last != null && course.startSection <= lastEnd) {
            last.add(course)
        } else {
            clusters.add(mutableListOf(course))
        }
    }

    val result = mutableListOf<LaidOutCourse>()
    for (cluster in clusters) {
        val laneEnds = mutableListOf<Int>()
        val assigned = mutableListOf<Pair<CourseItem, Int>>()
        for (course in cluster) {
            var lane = laneEnds.indexOfFirst { it < course.startSection }
            if (lane == -1) {
                laneEnds.add(course.endSection)
                lane = laneEnds.size - 1
            } else {
                laneEnds[lane] = course.endSection
            }
            assigned.add(course to lane)
        }
        val laneCount = laneEnds.size
        assigned.forEach { (course, lane) ->
            result.add(LaidOutCourse(course, lane, laneCount))
        }
    }
    return result
}

/** 单张课程卡片；ghost=true 表示这是其他周的课，用浅色描边样式 */
@Composable
private fun CourseCard(
    course: CourseItem,
    modifier: Modifier = Modifier,
    ghost: Boolean = false,
    visibleSpan: Int = 0,
    onClick: () -> Unit
) {
    val dark = LocalIsDarkTheme.current
    val colors = MaterialTheme.colorScheme
    val span = if (visibleSpan > 0) visibleSpan else course.endSection - course.startSection + 1
    val base = courseColor(course.name + course.teacher, dark)
    val background = if (ghost) {
        base.copy(alpha = if (dark) 0.22f else 0.4f)
    } else {
        base
    }
    val outline = if (ghost) {
        lerp(base, colors.onSurfaceVariant, 0.45f)
    } else {
        base
    }
    val nameColor = if (ghost) colors.onSurfaceVariant else colors.onSurface

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .then(
                if (ghost) {
                    Modifier.border(
                        width = 1.dp,
                        color = outline.copy(alpha = if (dark) 0.75f else 0.85f),
                        shape = RoundedCornerShape(10.dp)
                    )
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 3.dp)
    ) {
        Column {
            Text(
                text = course.name,
                fontSize = 9.5.sp,
                lineHeight = 11.5.sp,
                fontWeight = if (ghost) FontWeight.Medium else FontWeight.SemiBold,
                color = nameColor,
                maxLines = if (span >= 2) 4 else 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = shortRoom(course.room),
                fontSize = 8.sp,
                lineHeight = 9.5.sp,
                color = colors.onSurfaceVariant.copy(alpha = if (ghost) 0.8f else 1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (span >= 2 && course.teacher.isNotBlank()) {
                Text(
                    text = course.teacher,
                    fontSize = 8.sp,
                    lineHeight = 9.5.sp,
                    color = colors.onSurfaceVariant.copy(alpha = if (ghost) 0.7f else 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** 去掉教室名前的校区前缀，例如「(罗文)2教105」→「2教105」 */
private fun shortRoom(room: String): String {
    val trimmed = room.trim()
    if (trimmed.isEmpty()) return "未排地点"
    return trimmed.replace(Regex("^\\([^)]*\\)"), "").ifBlank { trimmed }
}

/* ---------------------------------------------------------------- 空状态 */

@Composable
private fun EmptyTimetable(state: TimetableUiState, onRefresh: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(100.dp))
        Box(
            Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(colors.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text("课", fontSize = 22.sp, color = colors.primary, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = "还没有课表数据",
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onBackground
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "登录教务系统后，下拉或点击按钮同步本学期课表",
            fontSize = 12.sp,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        TextButton(onClick = onRefresh) {
            Text("立即同步", fontSize = 13.sp, color = colors.primary)
        }
    }
}

/* ------------------------------------------------------------ 侧边设置页 */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsDrawer(
    state: TimetableUiState,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onLogout: () -> Unit,
    onCheckUpdate: () -> Unit
) {
    val colors = MaterialTheme.colorScheme

    ModalDrawerSheet(
        drawerContainerColor = colors.surface,
        modifier = Modifier.width(300.dp)
    ) {
        Column(
            Modifier
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
        ) {
            // 顶部学生信息
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(colors.primary, colors.primary.copy(alpha = 0.82f))
                        )
                    )
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 4.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "关闭侧边栏",
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(20.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = state.studentName.take(1).ifBlank { "学" },
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = state.studentName.ifBlank { "未登录" },
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = listOfNotNull(
                                state.studentNo.takeIf { it.isNotBlank() },
                                state.className.takeIf { it.isNotBlank() }
                            ).joinToString(" · ").ifBlank { "登录后可同步课表" },
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // 概要：做成一张浅色卡片，跟下面的分组卡片对齐
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 14.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceVariant.copy(alpha = 0.45f))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("课程数", fontSize = 10.sp, color = colors.onSurfaceVariant)
                    Text(
                        "${state.courses.size}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                }
                Column {
                    Text("当前周", fontSize = 10.sp, color = colors.onSurfaceVariant)
                    Text(
                        "第 ${state.currentWeek} 周",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                }
                Column {
                    Text("上次同步", fontSize = 10.sp, color = colors.onSurfaceVariant)
                    Text(
                        formatSyncTime(state.lastSyncMillis),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface
                    )
                }
            }

            HorizontalDivider(color = colors.outlineVariant)

            // 课表设置
            SectionTitle("课表")
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceVariant.copy(alpha = 0.45f))
            ) {
                DrawerItem(
                    title = "课表外观与显示",
                    subtitle = listOf(
                        "${state.visibleDays.size} 天",
                        if (state.showOtherWeek) "含其他周课程" else "只看本周"
                    ).joinToString(" · "),
                    icon = Icons.Default.Settings,
                    onClick = onOpenSettings
                )
                DrawerDivider()
                DrawerItem(
                    title = "开学第一周",
                    subtitle = state.semesterStartMillis.toLocalDateOrNull()?.let { date ->
                        String.format("%d年%d月%d日（周一）", date.year, date.monthValue, date.dayOfMonth)
                    } ?: "未设置，进入设置选择日期",
                    icon = Icons.Default.DateRange,
                    onClick = onOpenSettings
                )
            }

            // 其他
            SectionTitle("其他")
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceVariant.copy(alpha = 0.45f))
            ) {
                DrawerItem(
                    title = "检查更新",
                    subtitle = when {
                        state.updateChecking -> "正在检查…"
                        state.updateDownloading -> "正在下载更新（${state.updateProgress}%）"
                        else -> "当前版本 v${BuildConfig.VERSION_NAME}"
                    },
                    icon = Icons.Default.Refresh,
                    onClick = {
                        onClose()
                        onCheckUpdate()
                    }
                )
                DrawerDivider()
                DrawerItem(
                    title = "退出登录",
                    subtitle = "退出后需重新输入教务账号",
                    onClick = {
                        onLogout()
                        onClose()
                    },
                    titleColor = colors.error
                )
            }

            Spacer(Modifier.height(22.dp))
            Text(
                text = "智行课程表 v${BuildConfig.VERSION_NAME}",
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                fontSize = 10.sp,
                color = colors.onSurfaceVariant.copy(alpha = 0.55f)
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun DrawerDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        thickness = 0.7.dp
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 18.dp, top = 16.dp, bottom = 6.dp),
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun DrawerItem(
    title: String,
    subtitle: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
    titleColor: Color = MaterialTheme.colorScheme.onSurface
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = titleColor
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 10.5.sp,
                    color = colors.onSurfaceVariant
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
}

/* ------------------------------------------------------------- 课程详情 */
@Composable
private fun CourseDetailDialog(course: CourseItem, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("知道了") }
        },
        title = {
            Text(
                text = course.name,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column {
                DetailRow("教师", course.teacher.ifBlank { "未填写" })
                DetailRow("教室", course.room.ifBlank { "未排地点" })
                if (course.campus.isNotBlank()) DetailRow("校区", course.campus)
                DetailRow(
                    "时间",
                    "${WeekUtils.weekdayFull(course.dayOfWeek)} 第${course.startSection}-${course.endSection}节"
                )
                DetailRow("周次", course.weeksRaw)
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp)
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            text = label,
            modifier = Modifier.width(46.dp),
            fontSize = 12.sp,
            color = colors.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 12.sp,
            color = colors.onSurface
        )
    }
}

/* ---------------------------------------------------------------- 更新弹窗 */

@Composable
private fun UpdateDialog(
    info: UpdateInfo,
    downloading: Boolean,
    progress: Int,
    onStart: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = { if (!downloading) onDismiss() },
        confirmButton = {
            TextButton(onClick = onStart, enabled = !downloading) {
                Text(if (downloading) "下载中…" else "立即更新")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !downloading) { Text("稍后") }
        },
        title = {
            Text(
                text = "发现新版本 v${info.version}",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column {
                Text(
                    text = "当前版本 v${BuildConfig.VERSION_NAME}",
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariant
                )
                if (info.notes.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = info.notes,
                        fontSize = 12.5.sp,
                        lineHeight = 19.sp,
                        color = colors.onSurface
                    )
                }
                Spacer(Modifier.height(12.dp))
                if (downloading) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.primary
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "正在下载 $progress%，完成后会自动打开安装",
                        fontSize = 11.5.sp,
                        color = colors.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "安装包下载完成后会自动改名为 APK 并跳转系统安装器，请在系统弹窗中确认安装。",
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp)
    )
}

/* ----------------------------------------------------------------- 工具 */


private fun Long.toLocalDateOrNull(): LocalDate? {
    if (this <= 0L) return null
    return Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalDate()
}

private fun formatSyncTime(millis: Long): String {
    if (millis <= 0L) return "未同步"
    val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    return String.format("%d/%d %02d:%02d", date.monthValue, date.dayOfMonth, date.hour, date.minute)
}
