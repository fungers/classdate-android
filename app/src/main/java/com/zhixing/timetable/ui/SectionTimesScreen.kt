package com.zhixing.timetable.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.util.SectionTime
import com.zhixing.timetable.util.SectionTimes

/**
 * 上课时间编辑页：逐节改开始/结束时间，默认是「每节 40 分钟」那套作息。
 *
 * 点时间胶囊在页面内弹出时间选择器（24 小时制），改完点右上角保存才写回本机。
 * 用页面内弹层而不是 Dialog，避免弹出瞬间又被触摸结束事件关掉。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SectionTimesScreen(
    times: List<SectionTime>,
    onBack: () -> Unit,
    onSave: (List<SectionTime>) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    // 编辑中的副本，点保存之前不影响课表
    val draft = remember(times) {
        mutableStateListOf<SectionTime>().apply {
            addAll(if (times.isEmpty()) SectionTimes.DEFAULT else times)
        }
    }

    // 正在编辑哪一节：null 表示没弹层；editingEnd 区分改开始还是结束
    var editingSlot by remember { mutableStateOf<Int?>(null) }
    var editingEnd by remember { mutableStateOf(false) }

    BackHandler {
        if (editingSlot != null) editingSlot = null else onBack()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Column(Modifier.fillMaxSize()) {
            // 顶栏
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
                            contentDescription = "返回设置",
                            tint = colors.onSurface
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "上课时间",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Text(
                            text = "共 ${draft.size} 节，24 小时制",
                            fontSize = 10.sp,
                            color = colors.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onSave(draft.toList()) }) {
                        Text(
                            text = "保存",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary
                        )
                    }
                }
                HorizontalDivider(color = colors.outlineVariant, thickness = 0.8.dp)
            }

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
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "点时间就能改，改完点右上角保存。课表左侧的时间会跟着变，课程格子位置不变。",
                            modifier = Modifier.padding(horizontal = 6.dp),
                            fontSize = 10.5.sp,
                            lineHeight = 16.sp,
                            color = colors.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = colors.surface,
                            border = BorderStroke(0.8.dp, colors.outlineVariant)
                        ) {
                            Column {
                                draft.forEachIndexed { index, time ->
                                    SlotRow(
                                        index = index,
                                        time = time,
                                        onEditStart = {
                                            editingSlot = index
                                            editingEnd = false
                                        },
                                        onEditEnd = {
                                            editingSlot = index
                                            editingEnd = true
                                        }
                                    )
                                    if (index != draft.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 14.dp),
                                            color = colors.outlineVariant.copy(alpha = 0.7f),
                                            thickness = 0.8.dp
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        TextButton(
                            onClick = {
                                draft.clear()
                                draft.addAll(SectionTimes.DEFAULT)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "恢复默认作息（每节 40 分钟）",
                                fontSize = 11.5.sp,
                                color = colors.onSurfaceVariant
                            )
                        }

                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "只在本机生效，换账号也不会丢",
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

        // 时间选择弹层
        val slot = editingSlot
        if (slot != null && slot in draft.indices) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { editingSlot = null }
            )
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                key(slot, editingEnd) {
                    val current = draft[slot]
                    val initial = if (editingEnd) current.end else current.start
                    val pickerState = rememberTimePickerState(
                        initialHour = initial.substringBefore(":").toIntOrNull() ?: 8,
                        initialMinute = initial.substringAfter(":").toIntOrNull() ?: 0,
                        is24Hour = true
                    )
                    Surface(
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { },
                        shape = RoundedCornerShape(20.dp),
                        color = colors.surface,
                        border = BorderStroke(0.8.dp, colors.outlineVariant)
                    ) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                            Text(
                                text = "第 ${slot + 1} 节 · ${if (editingEnd) "结束" else "开始"}时间",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurface
                            )
                            Spacer(Modifier.height(10.dp))
                            TimePicker(state = pickerState)
                            Spacer(Modifier.height(4.dp))
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(onClick = { editingSlot = null }) {
                                    Text("取消", color = colors.onSurfaceVariant)
                                }
                                TextButton(onClick = {
                                    val picked = String.format(
                                        "%02d:%02d",
                                        pickerState.hour,
                                        pickerState.minute
                                    )
                                    draft[slot] = if (editingEnd) {
                                        draft[slot].copy(end = picked)
                                    } else {
                                        draft[slot].copy(start = picked)
                                    }
                                    editingSlot = null
                                }) {
                                    Text("确定", color = colors.primary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 一行：「第 N 节」 + 开始胶囊 + 短横线 + 结束胶囊 */
@Composable
private fun SlotRow(
    index: Int,
    time: SectionTime,
    onEditStart: () -> Unit,
    onEditEnd: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "第 ${index + 1} 节",
            modifier = Modifier.weight(1f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface
        )
        TimeChip(text = time.start, onClick = onEditStart)
        Text(
            text = "–",
            modifier = Modifier.padding(horizontal = 7.dp),
            fontSize = 12.sp,
            color = colors.onSurfaceVariant
        )
        TimeChip(text = time.end, onClick = onEditEnd)
    }
}

@Composable
private fun TimeChip(text: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceVariant.copy(alpha = 0.6f),
        border = BorderStroke(0.8.dp, colors.outline.copy(alpha = 0.7f)),
        modifier = Modifier.widthIn(min = 62.dp)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 10.dp),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = colors.onSurface,
            textAlign = TextAlign.Center
        )
    }
}
