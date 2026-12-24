package com.zhixing.timetable.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.BuildConfig
import com.zhixing.timetable.R
import com.zhixing.timetable.SavedAccount
import com.zhixing.timetable.network.JwglErrorCode
import com.zhixing.timetable.network.UpdateInfo
import com.zhixing.timetable.network.UpdateSource
import com.zhixing.timetable.util.CourseSlot
import com.zhixing.timetable.util.CourseSlots
import com.zhixing.timetable.util.SectionTime
import com.zhixing.timetable.util.WeekUtils
import com.zhixing.timetable.vm.CourseItem
import com.zhixing.timetable.vm.NewCourseInput
import com.zhixing.timetable.vm.PasswordChangePrompt
import com.zhixing.timetable.vm.TimetableUiState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.launch

private val TIME_COLUMN_WIDTH = 38.dp
private val MIN_SECTION_HEIGHT = 56.dp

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
    onUpdatePassword: () -> Unit,
    onOpenChangePassword: (PasswordChangePrompt?) -> Unit = {},
    onDismissSyncBlockDialog: () -> Unit = {},
    onSetSemesterStart: (LocalDate) -> Unit,
    onClearCache: () -> Unit,
    onLogout: () -> Unit,
    onThemeChange: (Int) -> Unit,
    onConsumeMessage: () -> Unit,
    onCheckUpdate: () -> Unit,
    onAutoCheckUpdateChange: (Boolean) -> Unit = {},
    onStartUpdate: () -> Unit,
    onStartBackupUpdate: () -> Unit = {},
    onPromptUpdate: (UpdateInfo) -> Unit = {},
    onDismissUpdate: () -> Unit,
    onShowSaturday: (Boolean) -> Unit,
    onShowSunday: (Boolean) -> Unit,
    onShowOtherWeek: (Boolean) -> Unit,
    onSetSectionTimes: (List<SectionTime>) -> Unit,
    onFontScaleChange: (Float) -> Unit,
    onReminderChange: (Boolean) -> Unit,
    onReminderLeadChange: (Int) -> Unit = {},
    onReminderStyleChange: (Int) -> Unit = {},
    onXgxtAccountChanged: () -> Unit = {},
    onClearXgxtAccount: () -> Unit = {},
    onTestNotification: () -> Unit,
    onAddCourse: (NewCourseInput, (Boolean) -> Unit) -> Unit,
    onDeleteCourse: (Long) -> Unit
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var detailCourses by remember { mutableStateOf<List<CourseItem>>(emptyList()) }
    // 每点一次就换一次 key，弹层一定是全新打开的，不会因为同一门课状态没变而不显示
    var detailToken by remember { mutableStateOf(0) }
    // 点了哪个空白格（星期 to 节次），非空就弹「添加课程」
    var addSlot by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var editingCourse by remember(state.currentAccountId) { mutableStateOf<CourseItem?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showGrades by remember { mutableStateOf(false) }
    var showXgxt by remember { mutableStateOf(false) }
    var showCalendar by remember { mutableStateOf(false) }
    var showUpdates by remember { mutableStateOf(false) }
    val drawerWidthPx = with(LocalDensity.current) {
        settingsDrawerWidth(LocalConfiguration.current.screenWidthDp).toPx()
    }
    val sidePageTransition = updateTransition(
        targetState = showGrades || showXgxt || showCalendar || showUpdates,
        label = "首页侧滑页"
    )
    val sidePageProgress by sidePageTransition.animateFloat(
        transitionSpec = {
            if (targetState) tween(300, easing = FastOutSlowInEasing)
            else tween(240, easing = FastOutSlowInEasing)
        },
        label = "课表主界面平移"
    ) { open -> if (open) 1f else 0f }
    // 0 = 课表页，1 = 设置页全屏。系统侧滑返回时这个值直接跟着手指走，
    // 所以设置页是「跟手」退出的，不是播一段固定动画。
    val settingsProgress = remember { Animatable(0f) }

    // 抽屉和侧滑页关闭时不给整个首页套 graphicsLayer：
    // 左右滑课表时少合成一整层，低端机不容易掉帧。
    var homeShiftActive by remember { mutableStateOf(false) }
    LaunchedEffect(drawerState, drawerWidthPx) {
        snapshotFlow {
            val drawerOffset = drawerState.currentOffset
            val live = if (drawerOffset.isNaN() || drawerWidthPx <= 0f) 0f
                else ((drawerWidthPx + drawerOffset) / drawerWidthPx).coerceIn(0f, 1f)
            maxOf(live, sidePageProgress, settingsProgress.value) > 0.001f
        }.collect { homeShiftActive = it }
    }

    fun openSettings() {
        showSettings = true
        scope.launch {
            settingsProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(300, easing = FastOutSlowInEasing)
            )
        }
    }

    fun closeSettings(afterClose: (() -> Unit)? = null) {
        scope.launch {
            settingsProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(220, easing = FastOutSlowInEasing)
            )
            showSettings = false
            afterClose?.invoke()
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
        ModalNavigationDrawer(
            drawerState = drawerState,
            scrimColor = Color.Transparent,
            drawerContent = {
                SettingsDrawer(
                    state = state,
                    onClose = { scope.launch { drawerState.close() } },
                    onOpenSettings = {
                        openSettings()
                    },
                    onOpenGrades = {
                        showGrades = true
                    },
                    onOpenXgxt = {
                        showXgxt = true
                    },
                    onOpenCalendar = {
                        showCalendar = true
                    },
                    onOpenUpdates = {
                        showUpdates = true
                    },
                    onLogout = onLogout,
                    onCheckUpdate = onCheckUpdate
                )
            }
        ) {
            Box(
                modifier = if (homeShiftActive) {
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val drawerOffset = drawerState.currentOffset
                            val liveDrawerProgress = if (drawerOffset.isNaN()) {
                                0f
                            } else {
                                ((drawerWidthPx + drawerOffset) / drawerWidthPx.coerceAtLeast(1f))
                                    .coerceIn(0f, 1f)
                            }
                            val p = maxOf(
                                liveDrawerProgress,
                                sidePageProgress,
                                settingsProgress.value
                            )
                            translationX = drawerWidthPx * p
                        }
                } else {
                    Modifier.fillMaxSize()
                }
            ) {
                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        floatingActionButton = {
                            ReturnToCurrentWeekButton(
                                visible = state.selectedWeek != state.currentWeek,
                                onClick = onToday
                            )
                        },
                        topBar = {
                            TimetableHeader(
                                state = state,
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                onSelectWeek = onSelectWeek,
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
                    ) {
                        if (state.courses.isEmpty()) {
                            EmptyTimetable(state, onRefresh)
                        } else {
                            WeekPager(
                                state = state,
                                onCourseClick = { slot ->
                                    detailCourses = slot.allCourses
                                    detailToken++
                                },
                                onEmptyClick = { day, section -> addSlot = day to section },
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
                    onReminderLeadChange = onReminderLeadChange,
                    onReminderStyleChange = onReminderStyleChange,
                    onXgxtAccountChanged = onXgxtAccountChanged,
                    onClearXgxtAccount = onClearXgxtAccount,
                    onTestNotification = onTestNotification,
                    onUpdatePassword = {
                        closeSettings(afterClose = onUpdatePassword)
                    },
                    onChangePassword = {
                        closeSettings(afterClose = { onOpenChangePassword(null) })
                    },
                    onClearCache = onClearCache,
                    onAutoCheckUpdateChange = onAutoCheckUpdateChange,
                    onCheckUpdate = onCheckUpdate,
                    onRequestUpdate = onPromptUpdate,
                    onLogout = onLogout
                )
            }
        }

        SlidePage(visible = showGrades, onClose = { showGrades = false }) {
            key(state.currentAccountId) {
                GradesRoute(
                    ownerId = state.currentAccountId,
                    onBack = { showGrades = false },
                    onOpenChangePassword = { prompt ->
                        showGrades = false
                        onOpenChangePassword(prompt)
                    }
                )
            }
        }

        SlidePage(visible = showXgxt, onClose = { showXgxt = false; onXgxtAccountChanged() }) {
            XgxtRoute(onBack = { showXgxt = false; onXgxtAccountChanged() })
        }

        SlidePage(visible = showCalendar, onClose = { showCalendar = false }) {
            SchoolCalendarScreen(
                onBack = { showCalendar = false },
                currentSemesterStartMillis = state.semesterStartMillis,
                onApplySemesterStart = onSetSemesterStart
            )
        }

        SlidePage(visible = showUpdates, onClose = { showUpdates = false }) {
            TimetableUpdatesScreen(
                records = state.updateRecords,
                onBack = { showUpdates = false }
            )
        }

        // 设置页和校历页操作完也会提示，snackbar 得跟着浮在上面
        if (showSettings || showCalendar) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            )
        }
    }

    if (detailCourses.isNotEmpty()) {
        key(detailToken) {
            CourseDetailSheet(
                courses = detailCourses,
                currentAccountId = state.currentAccountId,
                sectionTimes = state.sectionTimes,
                onDismiss = { detailCourses = emptyList() },
                onEdit = { course ->
                    detailCourses = emptyList()
                    editingCourse = course
                },
                onDelete = { course ->
                    onDeleteCourse(course.id)
                    detailCourses = emptyList()
                }
            )
        }
    }

    addSlot?.let { (day, section) ->
        key(day to section) {
            AddCourseSheet(
                dayOfWeek = day,
                section = section,
                currentWeek = state.selectedWeek,
                sectionTimes = state.sectionTimes,
                onDismiss = { addSlot = null },
                onSubmit = onAddCourse
            )
        }
    }

    editingCourse?.let { course ->
        key(state.currentAccountId, course.id) {
            AddCourseSheet(
                dayOfWeek = course.dayOfWeek,
                section = course.startSection,
                currentWeek = state.selectedWeek,
                sectionTimes = state.sectionTimes,
                initialCourse = course,
                onDismiss = { editingCourse = null },
                onSubmit = onAddCourse
            )
        }
    }

    // 教务拦截弹窗（强制改密直达应用内改密页，其他拦截引导打开教务网页）
    state.syncBlockDialog?.let { dialog ->
        val ctx = LocalContext.current
        AlertDialog(
            onDismissRequest = onDismissSyncBlockDialog,
            title = { Text(dialog.title, fontWeight = FontWeight.SemiBold) },
            text = { Text(dialog.message, fontSize = 14.sp, lineHeight = 20.sp) },
            confirmButton = {
                TextButton(onClick = {
                    if (dialog.code == JwglErrorCode.PASSWORD_CHANGE_REQUIRED) {
                        onOpenChangePassword(dialog.passwordPrompt)
                    } else {
                        onDismissSyncBlockDialog()
                        openJwglWeb(ctx)
                    }
                }) {
                    Text(
                        if (dialog.code == JwglErrorCode.PASSWORD_CHANGE_REQUIRED) "去修改密码"
                        else "打开教务网页"
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissSyncBlockDialog) {
                    Text(
                        if (dialog.code == JwglErrorCode.PASSWORD_CHANGE_REQUIRED) "稍后"
                        else "知道了"
                    )
                }
            }
        )
    }

    // 发现新版本弹窗（下载中也复用同一个弹窗显示进度）
    val update = state.updateInfo
    if (update != null && state.updateDialogVisible) {
        UpdateDialog(
            info = update,
            downloading = state.updateDownloading,
            progress = state.updateProgress,
            onStart = onStartUpdate,
            onStartBackup = onStartBackupUpdate,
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
    onRefresh: () -> Unit,
    onSwitchAccount: (SavedAccount) -> Unit,
    onAddAccount: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val compactHeader = LocalConfiguration.current.screenWidthDp < 360 || LocalDensity.current.fontScale > 1.15f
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
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onOpenDrawer,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(Icons.Default.Menu, contentDescription = "设置", tint = colors.onSurface)
            }

            Row(
                Modifier.weight(1f).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onSelectWeek(state.selectedWeek - 1) },
                    enabled = state.selectedWeek > 1,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "上一周", Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box {
                        Text(
                            text = "第 ${state.selectedWeek} 周",
                            maxLines = 1,
                            fontSize = 17.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { weekMenuExpanded = true }
                                .padding(horizontal = 2.dp, vertical = 2.dp)
                        )
                        DropdownMenu(
                            expanded = weekMenuExpanded,
                            onDismissRequest = { weekMenuExpanded = false },
                            modifier = Modifier.heightIn(max = 380.dp).edgeBounce(),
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
                        modifier = Modifier.padding(top = 1.dp),
                        fontSize = 11.sp,
                        maxLines = 1,
                        lineHeight = 13.sp,
                        color = colors.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }

                IconButton(
                    onClick = { onSelectWeek(state.selectedWeek + 1) },
                    enabled = state.selectedWeek < state.maxWeek,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "下一周", Modifier.size(20.dp))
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
                    modifier = Modifier.width(268.dp).edgeBounce()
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

/** 保持尺寸和组合稳定，显隐只改变绘制透明度，不反复挂载按钮或重排 Scaffold。 */
@Composable
private fun ReturnToCurrentWeekButton(visible: Boolean, onClick: () -> Unit) {
    val alpha = if (visible) 1f else 0f
    Surface(
        onClick = onClick,
        enabled = visible,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shadowElevation = 0.dp,
        modifier = Modifier
            .graphicsLayer { this.alpha = alpha }
            .then(if (!visible) Modifier.clearAndSetSemantics {} else Modifier)
    ) {
        Row(
            Modifier.height(48.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(20.dp))
            Text("回到本周", maxLines = 1, fontSize = 14.sp)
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
                .padding(top = 8.dp, bottom = 10.dp)
        ) {
            Box(Modifier.width(TIME_COLUMN_WIDTH).height(34.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = (startDate?.plusWeeks((week - 1).toLong())?.monthValue ?: today.monthValue).toString() + "月",
                    fontSize = 10.sp, lineHeight = 14.sp, color = colors.onSurfaceVariant
                )
            }
            for (day in days) {
                val isToday = today.dayOfWeek.value == day && week == state.currentWeek
                Column(
                    modifier = Modifier.weight(1f).padding(horizontal = 2.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isToday) colors.primaryContainer else Color.Transparent)
                        .padding(vertical = 4.dp),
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
        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f), thickness = 0.5.dp)

        // 卡片本身已有「非本周」标记，不额外占用表头高度。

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
    onCourseClick: (CourseSlot) -> Unit,
    onEmptyClick: (Int, Int) -> Unit,
    onSelectWeek: (Int) -> Unit
) {
    val pageCount = state.maxWeek.coerceAtLeast(1)
    val pagerState = rememberPagerState(
        initialPage = (state.selectedWeek - 1).coerceIn(0, pageCount - 1)
    ) { pageCount }

    // 用户滑动完成才回写周次；程序动画期间禁止旧页把目标周覆盖。
    val latestWeek = rememberUpdatedState(state.selectedWeek)
    var programmaticScroll by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState) {
        snapshotFlow { Triple(pagerState.settledPage, pagerState.isScrollInProgress, programmaticScroll) }
            .collect { (page, scrolling, programmatic) ->
                if (!scrolling && !programmatic && page == pagerState.currentPage &&
                    page + 1 != latestWeek.value) onSelectWeek(page + 1)
            }
    }

    LaunchedEffect(state.selectedWeek, pageCount) {
        val target = (state.selectedWeek - 1).coerceIn(0, pageCount - 1)
        if (pagerState.currentPage != target || pagerState.currentPageOffsetFraction != 0f) {
            programmaticScroll = true
            try {
                pagerState.animateScrollToPage(target, animationSpec = tween(280, easing = FastOutSlowInEasing))
            } finally { programmaticScroll = false }
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize().edgeBounce(horizontal = true),
        // 提前组好相邻一周，第一次拖动时不用临时拼一整页网格，起手更跟手。
        beyondViewportPageCount = 1
    ) { page ->
        val week = page + 1
        Column(Modifier.fillMaxSize()) {
            DayHeader(state, week)
            TimetableGrid(
                state = state,
                week = week,
                onCourseClick = onCourseClick,
                onEmptyClick = onEmptyClick
            )
        }
    }
}

@Composable
private fun TimetableGrid(
    state: TimetableUiState,
    week: Int,
    onCourseClick: (CourseSlot) -> Unit,
    onEmptyClick: (Int, Int) -> Unit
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
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(colors.surface)
        ) {
            val sectionHeight = maxOf(
                MIN_SECTION_HEIGHT,
                maxHeight / WeekUtils.TOTAL_SECTIONS
            )
        val dayWidth: Dp = (maxWidth - TIME_COLUMN_WIDTH) / days.size
        val totalHeight = sectionHeight * WeekUtils.TOTAL_SECTIONS
        Column(
            Modifier
                .fillMaxWidth()
                .edgeBounce().verticalScroll(scrollState)
        ) {
            Row(Modifier.fillMaxWidth().height(totalHeight)) {
                // 左侧节次列（行高必须严格等于 SECTION_HEIGHT，否则累加起来会把最后一节顶出去）
                Column(Modifier.width(TIME_COLUMN_WIDTH).fillMaxHeight()) {
                    for (index in 0 until WeekUtils.TOTAL_SECTIONS) {
                        Box(
                            Modifier
                                .height(sectionHeight)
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
                                        .background(colors.outlineVariant.copy(alpha = 0.28f))
                                )
                            }
                        }
                    }
                }

                // 课程列（列数跟着设置走）
                for (day in days) {
                    val gridLine = colors.outlineVariant.copy(alpha = 0.28f)
                    val columnLine = colors.outlineVariant.copy(alpha = 0.32f)
                    Box(
                        Modifier
                            .width(dayWidth)
                            .fillMaxHeight()
                            // 网格线一次画完，避免每天再摆二十多个只有一条线的 Box
                            .drawBehind {
                                drawRect(columnLine, size = Size(0.7.dp.toPx(), size.height))
                                val stroke = 0.6.dp.toPx()
                                for (index in 1 until WeekUtils.TOTAL_SECTIONS) {
                                    drawRect(
                                        gridLine,
                                        topLeft = Offset(0f, sectionHeight.toPx() * index),
                                        size = Size(size.width, stroke)
                                    )
                                }
                            }
                            // 整列一个点击层：按 y 算节次；课程卡自己消费点击，不会误触
                            .pointerInput(day, sectionHeight) {
                                detectTapGestures { position ->
                                    val section = (position.y / sectionHeight.toPx()).toInt() + 1
                                    if (section in 1..WeekUtils.TOTAL_SECTIONS) {
                                        onEmptyClick(day, section)
                                    }
                                }
                            }
                    ) {
                        val courseSlots = remember(state.courses, day, week, state.showOtherWeek) {
                            val dayCourses = state.courses.filter { it.dayOfWeek == day }
                            CourseSlots.build(dayCourses, week, state.showOtherWeek)
                        }

                        // 同一时段挤了几门课也只画一门：一格塞两门会挤成竖排。
                        // 本周真冲突时右上角显示 +N 角标，点开详情可切换查看全部冲突项。
                        courseSlots.forEach { slot ->
                            val course = slot.primary
                            val top = sectionHeight * (course.startSection - 1)
                            val cardHeight =
                                sectionHeight * (course.endSection - course.startSection + 1)
                            Box(
                                Modifier
                                    .offset(y = top)
                                    .width(dayWidth)
                                    .height(cardHeight)
                                    .padding(horizontal = 2.dp, vertical = 2.dp)
                            ) {
                                CourseCard(
                                    course = course,
                                    modifier = Modifier.fillMaxSize(),
                                    ghost = !course.weeks.contains(week),
                                    conflictCount = slot.conflicts.size,
                                    onClick = { onCourseClick(slot) }
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

/** 单张课程卡片；ghost=true 表示这是其他周的课，用浅色描边样式；conflictCount>0 时右上角显示本周冲突角标 */
@Composable
private fun CourseCard(
    course: CourseItem,
    modifier: Modifier = Modifier,
    ghost: Boolean = false,
    conflictCount: Int = 0,
    onClick: () -> Unit
) {
    val dark = LocalIsDarkTheme.current
    val colors = MaterialTheme.colorScheme
    val span = course.endSection - course.startSection + 1
    val base = courseColor(course.name + course.teacher, dark)
    // 其他周的课：淡透明底 + 一圈很细的浅色描边，勾出块在哪又不抢眼
    val background = if (ghost) {
        base.copy(alpha = if (dark) 0.10f else 0.18f)
    } else {
        base
    }
    val hairline = lerp(base, colors.onSurfaceVariant, 0.55f)
        .copy(alpha = if (dark) 0.30f else 0.34f)
    val nameColor = if (ghost) colors.onSurfaceVariant.copy(alpha = 0.72f) else colors.onSurface

    BoxWithConstraints(
        modifier = modifier
            .background(background, RoundedCornerShape(10.dp))
            .then(
                if (ghost) {
                    Modifier.border(0.6.dp, hairline, RoundedCornerShape(10.dp))
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 5.dp)
    ) {
        // 卡片有多高就给课程名留多少行，教室和老师先占位，剩下的全给课程名
        val density = LocalDensity.current
        val nameLine = with(density) { 11.5.sp.toDp() }
        val roomLine = with(density) { 9.5.sp.toDp() }
        val teacherReserved =
            if (span >= 2 && course.teacher.isNotBlank()) roomLine else 0.dp
        val tagReserved = if (ghost) with(density) { 8.5.sp.toDp() } else 0.dp
        val nameLines = ((maxHeight - 2.dp - roomLine * 2 - teacherReserved - tagReserved) / nameLine)
            .toInt()
            .coerceIn(1, 14)

        Column {
            Text(
                text = course.name,
                fontSize = 9.5.sp,
                lineHeight = 11.5.sp,
                fontWeight = if (ghost) FontWeight.Medium else FontWeight.SemiBold,
                color = nameColor,
                maxLines = nameLines,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (course.isEvent) course.room.ifBlank { "日程待办" } else shortRoom(course.room),
                fontSize = 8.sp,
                lineHeight = 9.5.sp,
                color = colors.onSurfaceVariant.copy(alpha = if (ghost) 0.66f else 1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (span >= 2 && course.teacher.isNotBlank()) {
                Text(
                    text = course.teacher,
                    fontSize = 8.sp,
                    lineHeight = 9.5.sp,
                    color = colors.onSurfaceVariant.copy(alpha = if (ghost) 0.6f else 0.9f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (ghost) {
                Text(
                    text = "非本周",
                    fontSize = 7.sp,
                    lineHeight = 8.5.sp,
                    color = colors.onSurfaceVariant.copy(alpha = 0.58f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (conflictCount > 0 && !ghost) {
            Text(
                text = "+$conflictCount",
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(colors.error, RoundedCornerShape(5.dp))
                    .padding(horizontal = 3.dp, vertical = 0.5.dp),
                fontSize = 7.sp,
                lineHeight = 8.5.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onError
            )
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
            .edgeBounce().verticalScroll(rememberScrollState())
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
            text = "点击同步，获取本学期课表",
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

/* ------------------------------------------------------------- 课程详情 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CourseDetailSheet(
    courses: List<CourseItem>,
    currentAccountId: String,
    sectionTimes: List<SectionTime>,
    onDismiss: () -> Unit,
    onDelete: (CourseItem) -> Unit,
    onEdit: (CourseItem) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    val editScope = rememberCoroutineScope()
    var selectedIndex by remember(courses) { mutableStateOf(0) }
    val course = courses.getOrElse(selectedIndex) { courses.first() }
    var copiedText by remember(course.id) { mutableStateOf<String?>(null) }
    // 删除要点两次，防止手滑把手动加的课删掉
    var confirmDelete by remember(course.id) { mutableStateOf(false) }
    LaunchedEffect(copiedText) {
        if (copiedText != null) {
            kotlinx.coroutines.delay(1600)
            copiedText = null
        }
    }
    // 打开就展开，避免弹层停在半高状态
    LaunchedEffect(Unit) {
        sheetState.expand()
    }
    fun copyLine(value: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(course.name, value))
        copiedText = value
    }

    val weekLabel = WeekUtils.formatWeeks(course.weeks, course.weeksRaw)
    val startTime = course.customStartTime.ifBlank { sectionTimes.getOrNull(course.startSection - 1)?.start.orEmpty() }
    val endTime = course.customEndTime.ifBlank { sectionTimes.getOrNull(course.endSection - 1)?.end.orEmpty() }
    val sectionLabel = if (course.isEvent) {
        "日程待办    $startTime - $endTime"
    } else if (startTime.isNotBlank() && endTime.isNotBlank()) {
        "第 ${course.startSection} - ${course.endSection} 节    $startTime - $endTime"
    } else {
        "第 ${course.startSection} - ${course.endSection} 节"
    }
    val roomLabel = buildString {
        append(if (course.isEvent) course.room.ifBlank { "未设置地点" } else shortRoom(course.room))
        if (course.campus.isNotBlank()) {
            append(" · ")
            append(course.campus)
        }
    }
    val canEdit = course.isLocal && course.ownerId == currentAccountId
    val canDelete = course.isLocal

    ModalBottomSheet(
        modifier = Modifier.edgeBounce(clip = false),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        dragHandle = null,
        scrimColor = Color.Black.copy(alpha = 0.45f)
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .verticalScroll(rememberScrollState())
                .padding(bottom = 20.dp)
        ) {
            // 顶部那条小横条
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .width(40.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.onSurfaceVariant.copy(alpha = 0.25f))
                )
            }

            Column(Modifier.padding(horizontal = 22.dp)) {
                if (courses.size > 1) {
                    Text(
                        text = "本时段本周有 ${courses.size} 项安排",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.error
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        courses.forEachIndexed { idx, item ->
                            val active = idx == selectedIndex
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (active) colors.primaryContainer else colors.surfaceVariant.copy(alpha = 0.6f))
                                    .clickable { selectedIndex = idx }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = item.name,
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (active) colors.primary else colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .width(3.5.dp)
                            .height(19.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFF7B61FF))
                    )
                    Spacer(Modifier.width(11.dp))
                    Text(
                        text = course.name,
                        fontSize = 19.sp,
                        lineHeight = 25.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                }

                Spacer(Modifier.height(15.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(0.8.dp)
                        .background(colors.outlineVariant.copy(alpha = 0.32f))
                )
                Spacer(Modifier.height(18.dp))

                CourseDetailRow(R.drawable.ic_detail_calendar, weekLabel) { copyLine(weekLabel) }
                Spacer(Modifier.height(16.dp))
                CourseDetailRow(R.drawable.ic_detail_clock, sectionLabel) { copyLine(sectionLabel) }
                Spacer(Modifier.height(16.dp))
                CourseDetailRow(R.drawable.ic_detail_pin, roomLabel) { copyLine(roomLabel) }
                if (course.teacher.isNotBlank()) {
                    Spacer(Modifier.height(16.dp))
                    CourseDetailRow(R.drawable.ic_detail_person, course.teacher) {
                        copyLine(course.teacher)
                    }
                }

                if (copiedText != null) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "已复制",
                        fontSize = 12.sp,
                        color = colors.primary
                    )
                }

                Spacer(Modifier.height(24.dp))

                if (canEdit) {
                    androidx.compose.material3.Button(
                        onClick = { editScope.launch { sheetState.hide(); onEdit(course) } },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text(if (course.isEvent) "编辑日程待办" else "编辑课程") }
                    Spacer(Modifier.height(8.dp))
                }
                if (canDelete) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                if (confirmDelete) onDelete(course) else confirmDelete = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (confirmDelete) "再点一次确认删除" else if (course.isEvent) "删除这条日程待办" else "删除这门手动添加的课",
                            fontSize = 13.sp,
                            color = colors.error.copy(alpha = if (confirmDelete) 1f else 0.8f)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }

                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.onSurface.copy(alpha = 0.06f))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "关闭",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun CourseDetailRow(iconRes: Int, text: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(19.dp),
            tint = colors.onSurfaceVariant.copy(alpha = 0.85f)
        )
        Spacer(Modifier.width(15.dp))
        Text(
            text = text,
            fontSize = 15.sp,
            lineHeight = 21.sp,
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
    onStartBackup: () -> Unit = {},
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
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onDismiss, enabled = !downloading) { Text("稍后") }
                if (info.source != UpdateSource.OSS_BACKUP && BuildConfig.UPDATE_MANIFEST_URL.isNotBlank()) {
                    TextButton(onClick = onStartBackup, enabled = !downloading) { Text("备用更新") }
                }
            }
        },
        title = {
            Text(
                text = "发现新版本 v${info.version}",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(Modifier.edgeBounce().verticalScroll(rememberScrollState())) {
                val metaParts = buildList {
                    add("当前版本 v${BuildConfig.VERSION_NAME}")
                    add("来源：${info.source.label}")
                    if (info.publishedAt.isNotBlank()) add(info.publishedAt)
                }
                Text(
                    text = metaParts.joinToString(" · "),
                    fontSize = 11.5.sp,
                    color = colors.onSurfaceVariant
                )
                if (!info.fallbackReason.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "GitHub 主通道暂不可用，已自动切换至备用更新源",
                        fontSize = 11.sp,
                        color = colors.primary
                    )
                }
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
                        text = "安装包下载并校验完成后会自动打开系统安装器，请在系统弹窗中确认安装。",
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


