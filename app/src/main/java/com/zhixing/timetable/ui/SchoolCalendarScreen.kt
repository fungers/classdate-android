package com.zhixing.timetable.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.util.AcademicCalendar
import com.zhixing.timetable.util.CalendarBreak
import com.zhixing.timetable.util.CalendarTerm
import com.zhixing.timetable.util.SchoolCalendars
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** 某一周在列表里的位置：每个学期占「标题 + weeks 行 + 假期」这么多行。 */
private fun weekRowIndex(calendar: AcademicCalendar, term: CalendarTerm, week: Int): Int {
    var offset = 0
    calendar.terms.forEach { item ->
        if (item == term) return offset + week
        offset += 1 + item.weeks + 1
    }
    return -1
}

/**
 * 校历：先选学年，再看这个学年的两个学期、每周起止日期和寒暑假。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SchoolCalendarScreen(
    onBack: () -> Unit,
    currentSemesterStartMillis: Long = 0L,
    onApplySemesterStart: ((LocalDate) -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val today = remember { LocalDate.now() }
    val currentSemesterStart = remember(currentSemesterStartMillis) {
        if (currentSemesterStartMillis > 0L) {
            java.time.Instant.ofEpochMilli(currentSemesterStartMillis)
                .atZone(java.time.ZoneId.systemDefault())
                .toLocalDate()
        } else null
    }
    var selectedId by remember { mutableStateOf(SchoolCalendars.forDate(today).id) }
    val calendar = SchoolCalendars.ALL.firstOrNull { it.id == selectedId }
        ?: SchoolCalendars.ALL.first()
    val currentTerm = calendar.termOf(today)
    val currentWeek = calendar.weekOf(today)
    val listState = rememberLazyListState()
    // 学期标题是吸顶的，滚动时要给它让出位置，否则本周那行会被盖住
    val headerHeightPx = with(LocalDensity.current) { 48.dp.roundToPx() }

    // 打开时直接落在本周；不在学期里就从头开始
    LaunchedEffect(calendar.id) {
        val target = if (currentTerm != null && currentWeek != null) {
            weekRowIndex(calendar, currentTerm, currentWeek)
        } else {
            -1
        }
        listState.scrollToItem(if (target >= 0) target else 0, -headerHeightPx)
    }

    Column(Modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxWidth().background(colors.surface).statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .height(54.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = "返回课表",
                        tint = colors.onSurface
                    )
                }
                Text(
                    text = "校历",
                    modifier = Modifier.weight(1f),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
            }
            Row(
                Modifier.fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SchoolCalendars.ALL.forEach { year ->
                    FilterChip(
                        selected = year.id == calendar.id,
                        onClick = { selectedId = year.id },
                        label = { Text(year.label, fontSize = 12.5.sp) }
                    )
                }
            }
            HorizontalDivider(color = colors.outlineVariant, thickness = 0.8.dp)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().edgeBounce().navigationBarsPadding(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp)
        ) {
            calendar.terms.forEachIndexed { index, term ->
                stickyHeader(key = "term-${term.name}") {
                    TermHeaderRow(
                        term = term,
                        isApplied = currentSemesterStart == term.start,
                        onApply = onApplySemesterStart?.let { cb -> { cb(term.start) } }
                    )
                }
                items((1..term.weeks).toList(), key = { "week-${term.name}-$it" }) { week ->
                    WeekRow(
                        term = term,
                        week = week,
                        current = term == currentTerm && week == currentWeek
                    )
                }
                val holiday = if (index == 0) calendar.winterBreak else calendar.summerBreak
                item(key = "break-${holiday.name}") { BreakRow(holiday) }
            }
        }
    }
}

@Composable
private fun TermHeaderRow(
    term: CalendarTerm,
    isApplied: Boolean = false,
    onApply: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .background(colors.background)
            .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = term.name,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "${fullDate.format(term.start)} – ${fullDate.format(term.end)}",
            fontSize = 11.sp,
            color = colors.onSurfaceVariant
        )
        Spacer(Modifier.weight(1f))
        if (onApply != null) {
            Text(
                text = if (isApplied) "当前开学日" else "设为开学日",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isApplied) colors.primaryContainer else colors.surfaceVariant.copy(alpha = 0.7f))
                    .then(if (!isApplied) Modifier.clickable(onClick = onApply) else Modifier)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (isApplied) colors.primary else colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WeekRow(term: CalendarTerm, week: Int, current: Boolean) {
    val colors = MaterialTheme.colorScheme
    val start = term.weekStart(week)
    val end = term.weekEnd(week)
    Column(
        Modifier.fillMaxWidth().background(
            if (current) colors.primary.copy(alpha = 0.10f) else colors.background
        )
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "第 $week 周",
                modifier = Modifier.width(58.dp),
                fontSize = 13.sp,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                color = if (current) colors.primary else colors.onSurface
            )
            Text(
                text = shortRange(start, end),
                modifier = Modifier.weight(1f),
                fontSize = 13.sp,
                color = colors.onSurface
            )
            if (current) {
                Text(
                    text = "本周",
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(colors.primary)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    fontSize = 10.sp,
                    color = colors.onPrimary
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = 18.dp),
            color = colors.outlineVariant.copy(alpha = 0.55f),
            thickness = 0.7.dp
        )
    }
}

@Composable
private fun BreakRow(item: CalendarBreak) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = item.name,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "${item.weeks} 周",
            fontSize = 11.sp,
            color = colors.onSurfaceVariant
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = shortRange(item.start, item.end),
            fontSize = 12.sp,
            color = colors.onSurfaceVariant
        )
    }
}

private val fullDate: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/M/d")

private val shortDate: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d")

private fun shortRange(start: LocalDate, end: LocalDate): String =
    "${shortDate.format(start)} – ${shortDate.format(end)}"
