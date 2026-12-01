package com.zhixing.timetable.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.List
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.sync.TimetableUpdateLog
import com.zhixing.timetable.sync.TimetableUpdateRecord
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 课表更新记录：按同步时间倒序展示检测到的调课、停课、教室变更和新增课次。
 * 一次同步有多条变更时，全部逐条列出，不合并成一句。
 */
@Composable
internal fun TimetableUpdatesScreen(
    records: List<TimetableUpdateRecord>,
    onBack: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(colors.background)) {
        Column(
            Modifier.fillMaxWidth().background(colors.surface).statusBarsPadding()
        ) {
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
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "课表更新记录",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    if (records.isNotEmpty()) {
                        Text(
                            text = "共 ${records.size} 次同步检测到变更",
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }
            HorizontalDivider(color = colors.outlineVariant, thickness = 0.8.dp)
        }

        if (records.isEmpty()) {
            Box(
                Modifier.fillMaxSize().padding(horizontal = 36.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.List,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(40.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "还没有课表更新记录",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "同步课表时发现调课、停课、教室变更或新增课次，会按时间记在这里。一次有多条也会逐条列出。",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().edgeBounce().navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        text = "只记录本机同步到的变更，按当前账号分开保存，最多保留最近 ${TimetableUpdateLog.MAX_RECORDS} 次。",
                        modifier = Modifier.padding(horizontal = 2.dp),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = colors.onSurfaceVariant
                    )
                }
                items(records) { record -> UpdateRecordCard(record) }
            }
        }
    }
}

@Composable
private fun UpdateRecordCard(record: TimetableUpdateRecord) {
    val colors = MaterialTheme.colorScheme
    val dark = LocalIsDarkTheme.current
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceVariant.copy(alpha = 0.32f))
            .padding(horizontal = 14.dp, vertical = 13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = formatRecordTime(record.at),
                modifier = Modifier.weight(1f),
                fontSize = 13.5.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )
            Text(
                text = "${record.items.size} 项变更",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.primary.copy(alpha = 0.10f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                color = colors.primary
            )
        }
        if (record.semester.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = record.semester,
                fontSize = 10.sp,
                lineHeight = 14.sp,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(10.dp))
        record.items.forEachIndexed { index, item ->
            if (index > 0) Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                Box(
                    Modifier.padding(top = 5.dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(kindColor(item.kind, dark))
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = item.text,
                    modifier = Modifier.weight(1f),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = colors.onSurface
                )
            }
        }
    }
}

/** 变更类型只影响小圆点颜色，文字本身已经写明「调课 / 教室变更 / 停课 / 新增」。 */
private fun kindColor(kind: String, dark: Boolean): Color = when (kind) {
    "MOVED" -> if (dark) Color(0xFF86A9FF) else Color(0xFF3D6FE0)
    "ROOM" -> if (dark) Color(0xFF6FD3C2) else Color(0xFF2E8B7D)
    "REMOVED" -> if (dark) Color(0xFFFF8A80) else Color(0xFFD9534F)
    "ADDED" -> if (dark) Color(0xFF7BD6A1) else Color(0xFF2E8A57)
    else -> if (dark) Color(0xFF9AA3B5) else Color(0xFF67728A)
}

private fun formatRecordTime(at: Long): String {
    val time = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    val pattern = if (time.year == LocalDate.now().year) "M月d日 HH:mm" else "yyyy年M月d日 HH:mm"
    return DateTimeFormatter.ofPattern(pattern).format(time)
}
