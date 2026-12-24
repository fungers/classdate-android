package com.zhixing.timetable.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.ZhiXingApp
import com.zhixing.timetable.network.GradeLevel
import com.zhixing.timetable.network.GradeOverviewParser
import com.zhixing.timetable.network.GradeOrdering
import com.zhixing.timetable.network.GradeSort
import com.zhixing.timetable.network.GradeSummarizer
import com.zhixing.timetable.util.ServerWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import com.zhixing.timetable.network.GradeItem
import com.zhixing.timetable.network.JwglErrorCode
import com.zhixing.timetable.network.JwglException
import com.zhixing.timetable.network.JwglxtClient
import com.zhixing.timetable.network.PasswordResetInfo
import com.zhixing.timetable.vm.PasswordChangePrompt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.SocketTimeoutException

/** 优先读取当前账号本地快照；首次查询或手动刷新才访问教务。 */
@Composable
internal fun GradesRoute(
    ownerId: String,
    onBack: () -> Unit,
    onOpenChangePassword: (PasswordChangePrompt) -> Unit = {}
) {
    val context = LocalContext.current
    val app = context.applicationContext as ZhiXingApp
    val scope = rememberCoroutineScope()
    var grades by remember(ownerId) { mutableStateOf<List<GradeItem>>(emptyList()) }
    var savedAt by remember(ownerId) { mutableStateOf(0L) }
    var currentYear by remember(ownerId) { mutableStateOf(GradeOverviewParser.currentAcademicYear()) }
    var coursesLoaded by remember(ownerId) { mutableStateOf(false) }
    var loading by remember(ownerId) { mutableStateOf(true) }
    var error by remember(ownerId) { mutableStateOf<String?>(null) }
    var errorCode by remember(ownerId) { mutableStateOf<JwglErrorCode?>(null) }
    var pwdReset by remember(ownerId) { mutableStateOf<PasswordResetInfo?>(null) }
    var job by remember(ownerId) { mutableStateOf<Job?>(null) }

    fun refresh() {
        if (ServerWindow.isClosed()) {
            error = ServerWindow.CLOSED_MESSAGE
            errorCode = null
            pwdReset = null
            loading = false
            return
        }
        job?.cancel()
        job = scope.launch {
            loading = true
            error = null
            errorCode = null
            pwdReset = null
            val client = JwglxtClient()
            try {
                val username = app.prefs.username.trim()
                val password = app.prefs.password
                if (ownerId.isBlank() || username != ownerId || password.isBlank()) {
                    throw JwglException("账号已变更，请返回后重新打开成绩查询")
                }
                client.login(username, password)
                val result = client.fetchGradeOverview()
                if (app.prefs.username.trim() != ownerId) throw JwglException("账号已变更，请返回后重新打开成绩查询")
                grades = if (result.coursesLoaded) result.items else
                    GradeOverviewParser.merge(result.items, grades.filter { it.unpublished })
                currentYear = result.currentYear
                coursesLoaded = result.coursesLoaded
                val now = System.currentTimeMillis()
                val saved = withContext(Dispatchers.IO) {
                    runCatching { app.gradeCache.save(ownerId, grades, now, result.currentYear, result.currentTerm, result.coursesLoaded) }.isSuccess
                }
                savedAt = if (saved) now else 0L
                if (!saved) error = "成绩已更新，但本地保存失败，请稍后刷新重试"
                else if (!result.coursesLoaded) error = "成绩已更新，未出分课程加载失败，请刷新重试"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val jwgl = e as? JwglException
                error = com.zhixing.timetable.network.JwglErrors.message(e)
                errorCode = jwgl?.code
                pwdReset = jwgl?.passwordReset
            } finally {
                client.clearSession()
                loading = false
            }
        }
    }

    LaunchedEffect(ownerId) {
        if (ownerId.isBlank() || app.prefs.username.trim() != ownerId) {
            error = "账号已变更，请返回后重新打开成绩查询"
            loading = false
            return@LaunchedEffect
        }
        val cached = withContext(Dispatchers.IO) { app.gradeCache.load(ownerId) }
        if (cached != null) {
            grades = cached.items
            savedAt = cached.savedAtMillis
            currentYear = cached.currentYear.ifBlank { GradeOverviewParser.currentAcademicYear() }
            coursesLoaded = cached.coursesLoaded
            loading = false
        } else refresh()
    }
    val actionLabel = when (errorCode) {
        JwglErrorCode.PASSWORD_CHANGE_REQUIRED -> "去修改密码"
        JwglErrorCode.EVALUATION_REQUIRED,
        JwglErrorCode.ACCOUNT_ACTION_REQUIRED,
        JwglErrorCode.JWGL_BLOCKED -> "打开教务网页"
        else -> "重试"
    }
    val onErrorAction: () -> Unit = {
        when (errorCode) {
            JwglErrorCode.PASSWORD_CHANGE_REQUIRED -> onOpenChangePassword(
                PasswordChangePrompt(
                    studentId = pwdReset?.username?.takeIf { it.isNotBlank() } ?: ownerId,
                    studentName = pwdReset?.studentName.orEmpty(),
                    reason = pwdReset?.reason.orEmpty(),
                    sfcyxmmkl = pwdReset?.sfcyxmmkl ?: "1",
                    minLength = pwdReset?.minLength ?: 8,
                    maxLength = pwdReset?.maxLength ?: 16
                )
            )
            JwglErrorCode.EVALUATION_REQUIRED,
            JwglErrorCode.ACCOUNT_ACTION_REQUIRED,
            JwglErrorCode.JWGL_BLOCKED -> openJwglWeb(context)
            else -> refresh()
        }
    }
    GradesScreen(grades, loading, error, onBack, ::refresh, savedAt, currentYear, coursesLoaded, actionLabel, onErrorAction)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun GradesScreen(
    grades: List<GradeItem>,
    loading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    savedAtMillis: Long = 0L,
    currentYear: String = GradeOverviewParser.currentAcademicYear(),
    coursesLoaded: Boolean = true,
    errorActionLabel: String = "重试",
    onErrorAction: () -> Unit = onRefresh
) {
    BackHandler(onBack = onBack)
    val colors = MaterialTheme.colorScheme
    val filterState = rememberTopAppBarState()
    val filterScroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(filterState)
    val edgeBounce = rememberEdgeBounce()
    val scope = rememberCoroutineScope()
    var year by remember { mutableStateOf("") }
    var term by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(GradeSort.SCORE_DESC) }
    val years = remember(grades, currentYear) {
        (grades.map { it.year } + currentYear + "2026").filter { it.isNotBlank() }.distinct().sortedDescending()
    }
    // 刷新后若原筛选学年已不存在，回到全部，避免出现误导的空列表。
    LaunchedEffect(years) { if (year.isNotBlank() && year !in years) year = "" }
    val filtered = remember(grades, year, term, status, sort) {
        GradeOrdering.sorted(grades.filter {
            (year.isBlank() || it.year == year) && (term.isBlank() || it.term == term) &&
                (status.isBlank() || if (status == "pending") it.unpublished else !it.unpublished)
        }, sort)
    }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text("成绩查询", fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "返回") }
                },
                actions = {
                    IconButton(onClick = {
                        scope.launch {
                            val target = if (filterState.collapsedFraction > 0.5f) 0f else filterState.heightOffsetLimit
                            animate(filterState.heightOffset, target, animationSpec = tween(200)) { value, _ -> filterState.heightOffset = value }
                        }
                    }) {
                        Icon(Icons.Default.ArrowDropDown,
                            if (filterState.collapsedFraction > 0.5f) "展开筛选" else "收起筛选",
                            Modifier.rotate(180f * (1f - filterState.collapsedFraction)))
                    }
                    if (loading) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else IconButton(onClick = onRefresh) { Icon(Icons.Default.Refresh, "刷新成绩") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface)
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
            .nestedScroll(edgeBounce.connection)
            .nestedScroll(filterScroll.nestedScrollConnection)) {
            // 与列表共用嵌套滚动，连续收纳筛选区，避免显隐切换引起列表跳位。
            Layout(modifier = Modifier.fillMaxWidth().clipToBounds(), content = {
            Column {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GradeFilter(
                    selected = year, options = listOf("" to "全部学年") + years.map { value ->
                        value to (value.toIntOrNull()?.let { "$it-${it + 1}" } ?: value)
                    }, modifier = Modifier.weight(1f),
                    displayLabel = if (year.isBlank()) "学年" else year.toIntOrNull()?.let { "${it % 100}–${(it + 1) % 100}" } ?: year,
                    onSelect = { year = it }
                )
                GradeFilter(
                    selected = term,
                    options = listOf("" to "全部学期", "3" to "第一学期", "12" to "第二学期"),
                    modifier = Modifier.weight(1f),
                    displayLabel = when (term) { "3" -> "第一"; "12" -> "第二"; else -> "学期" },
                    onSelect = { term = it }
                )
                GradeFilter(status, listOf("" to "全部记录", "published" to "已出分", "pending" to "未出分"), Modifier.weight(1f),
                    if (status.isBlank()) "全部" else if (status == "pending") "未出分" else "已出分") { status = it }
                GradeFilter(sort.name, listOf(GradeSort.SCORE_DESC.name to "成绩降序", GradeSort.SEMESTER.name to "学期排序"), Modifier.weight(1f),
                    if (sort == GradeSort.SCORE_DESC) "降序" else "学期序") { sort = GradeSort.valueOf(it) }
            }
            if (savedAtMillis > 0L) {
                val time = DateTimeFormatter.ofPattern("M/d HH:mm")
                    .format(Instant.ofEpochMilli(savedAtMillis).atZone(ZoneId.systemDefault()))
                Text("本地记录 · $time", Modifier.padding(start = 18.dp, bottom = 8.dp), fontSize = 11.sp, lineHeight = 15.sp, color = colors.onSurfaceVariant)
            }
            }
            }) { measurables, constraints ->
                val full = measurables.single().measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                filterState.heightOffsetLimit = -full.height.toFloat()
                val offset = filterState.heightOffset.roundToInt()
                layout(full.width, (full.height + offset).coerceAtLeast(0)) {
                    full.placeRelative(0, offset)
                }
            }
            if (error != null) {
                Surface(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), shape = RoundedCornerShape(12.dp), color = colors.errorContainer) {
                    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(error, Modifier.weight(1f), fontSize = 12.sp, lineHeight = 18.sp, color = colors.onErrorContainer)
                        TextButton(onClick = onErrorAction, enabled = !loading) { Text(errorActionLabel) }
                    }
                }
            }
            if (!coursesLoaded && !loading && error == null) {
                TextButton(onClick = onRefresh, modifier = Modifier.padding(horizontal = 8.dp)) { Text("刷新并补齐未出分课程", fontSize = 12.sp) }
            }
            if (grades.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (loading) "正在查询成绩与课程…" else if (error != null) "暂时无法获取成绩" else "暂无成绩或本学期课程记录",
                        color = colors.onSurfaceVariant, fontSize = 14.sp
                    )
                }
            } else {
                val summary = remember(filtered) { GradeSummarizer.summarize(filtered) }
                GradeSummaryBar(summary)
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                // 使用列表位移回弹，避免与系统拉伸效果叠加；标题、筛选和计数保持固定。
                CompositionLocalProvider(LocalOverscrollConfiguration provides null) {
                LazyColumn(
                    Modifier.fillMaxSize().graphicsLayer { translationY = edgeBounce.offset },
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (filtered.isEmpty()) item {
                        Text(when (status) {
                            "pending" -> "暂无匹配的未出分课程"
                            "published" -> "暂无匹配的已出分成绩"
                            else -> "暂无匹配的成绩或课程"
                        }, Modifier.padding(vertical = 32.dp), color = colors.onSurfaceVariant)
                    }
                    items(filtered) { grade ->
                        Surface(shape = RoundedCornerShape(12.dp), color = colors.surface) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(grade.name, Modifier.weight(1f), fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                                    Text(grade.score, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = gradeScoreColor(grade.level))
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "学分 ${grade.credits.ifBlank { "—" }}  ·  绩点 ${grade.gradePoint.ifBlank { "—" }}",
                                    fontSize = 11.sp, lineHeight = 15.sp, color = colors.onSurfaceVariant
                                )
                                Text(
                                    listOf(grade.yearLabel, grade.termLabel, grade.nature, grade.exam.takeUnless { it == "正常考试" }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · "),
                                    modifier = Modifier.padding(top = 2.dp), fontSize = 11.sp, lineHeight = 15.sp, color = colors.onSurfaceVariant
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
}

@Composable
private fun GradeSummaryBar(summary: com.zhixing.timetable.network.GradeSummary) {
    val colors = MaterialTheme.colorScheme
    val creditsText = formatSummaryNumber(summary.earnedCredits, 1)
    val gpaText = summary.weightedGpa?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "—"
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 8.dp),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceVariant.copy(alpha = 0.42f)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GradeMetricCell("已修学分", creditsText, colors.onSurface, Modifier.weight(1f))
                GradeMetricCell("均绩估算", gpaText, colors.primary, Modifier.weight(1f))
                GradeMetricCell(
                    "未通过",
                    "${summary.failedCount} 门",
                    if (summary.failedCount > 0) colors.error else colors.onSurface,
                    Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "${summary.publishedCount} 条成绩 · ${summary.pendingCount} 门未出分",
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GradeMetricCell(label: String, value: String, valueColor: Color, modifier: Modifier) {
    Column(modifier) {
        Text(
            label,
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun formatSummaryNumber(value: Double, decimals: Int): String {
    val rounded = String.format(java.util.Locale.US, "%.${decimals}f", value)
    return rounded.trimEnd('0').trimEnd('.')
}

@Composable
private fun GradeFilter(selected: String, options: List<Pair<String, String>>, modifier: Modifier,
    displayLabel: String? = null, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val fullLabel = options.firstOrNull { it.first == selected }?.second ?: options.first().second
    Box(modifier) {
        Surface(
            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable { expanded = true }
                .semantics { contentDescription = fullLabel },
            shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ) {
            Row(Modifier.padding(horizontal = 4.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(displayLabel ?: fullLabel, Modifier.weight(1f), fontSize = 12.sp, lineHeight = 18.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(12.dp))
            }
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }, modifier = Modifier.heightIn(max = 360.dp).edgeBounce()) {
            options.forEach { (value, label) ->
                DropdownMenuItem(text = { Text(label) }, onClick = { expanded = false; onSelect(value) })
            }
        }
    }
}

@Composable
private fun gradeScoreColor(level: GradeLevel): Color {
    val dark = LocalIsDarkTheme.current
    return when (level) {
        GradeLevel.EXCELLENT -> if (dark) Color(0xFF78D7AA) else Color(0xFF16764D)
        GradeLevel.GOOD -> MaterialTheme.colorScheme.primary
        GradeLevel.PASS -> if (dark) Color(0xFFF0CB7D) else Color(0xFF8A6100)
        GradeLevel.FAIL -> MaterialTheme.colorScheme.error
        GradeLevel.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    }
}
