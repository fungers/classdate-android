package com.zhixing.timetable.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.util.SectionTime
import com.zhixing.timetable.util.WeekUtils
import com.zhixing.timetable.vm.NewCourseInput

/**
 * 点课表空白格弹出的「添加课程」。
 * 星期和开始节次由点的那一格带进来，结束节次默认往后连一节，周次默认整学期。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCourseSheet(
    dayOfWeek: Int,
    section: Int,
    currentWeek: Int,
    sectionTimes: List<SectionTime>,
    onDismiss: () -> Unit,
    onSubmit: (NewCourseInput) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(Unit) { sheetState.expand() }

    var name by remember { mutableStateOf("") }
    var room by remember { mutableStateOf("") }
    var teacher by remember { mutableStateOf("") }
    var startSection by remember { mutableStateOf(section) }
    var endSection by remember {
        mutableStateOf((section + 1).coerceAtMost(WeekUtils.TOTAL_SECTIONS))
    }
    var weeksRaw by remember { mutableStateOf("1-19周") }

    val dayLabel = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
        .getOrElse(dayOfWeek - 1) { "周?" }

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
                .imePadding()
                .navigationBarsPadding()
                .padding(bottom = 20.dp)
        ) {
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
                        text = "添加课程",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "$dayLabel · 点了第 $section 节这一格，手动加的课同步教务时不会被清掉",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = colors.onSurfaceVariant
                )

                Spacer(Modifier.height(18.dp))

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("课程名（必填）") },
                    placeholder = { Text("例如：线性代数（D）") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = room,
                    onValueChange = { room = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("教室") },
                    placeholder = { Text("例如：1教103") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = teacher,
                    onValueChange = { teacher = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("老师") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionPicker(
                        label = "开始节",
                        value = startSection,
                        modifier = Modifier.weight(1f)
                    ) { picked ->
                        startSection = picked
                        if (endSection < picked) endSection = picked
                    }
                    Spacer(Modifier.width(12.dp))
                    SectionPicker(
                        label = "结束节",
                        value = endSection,
                        modifier = Modifier.weight(1f)
                    ) { picked ->
                        endSection = picked
                        if (startSection > picked) startSection = picked
                    }
                }
                val startTime = sectionTimes.getOrNull(startSection - 1)?.start.orEmpty()
                val endTime = sectionTimes.getOrNull(endSection - 1)?.end.orEmpty()
                if (startTime.isNotBlank() && endTime.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "$startTime - $endTime",
                        fontSize = 11.sp,
                        color = colors.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = weeksRaw,
                    onValueChange = { weeksRaw = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("周次") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "写法跟教务一样：1-16周 / 1-15周(单) / 1,3,5周；只加本周就填 ${currentWeek}周",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = colors.onSurfaceVariant
                )

                Spacer(Modifier.height(22.dp))
                Button(
                    onClick = {
                        onSubmit(
                            NewCourseInput(
                                name = name,
                                room = room,
                                teacher = teacher,
                                dayOfWeek = dayOfWeek,
                                startSection = startSection,
                                endSection = endSection,
                                weeksRaw = weeksRaw
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("保存", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("取消", color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

/** 节次下拉选择：1 到 11 节 */
@Composable
private fun SectionPicker(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
    onChange: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("$label  第 $value 节", fontSize = 13.sp)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (index in 1..WeekUtils.TOTAL_SECTIONS) {
                DropdownMenuItem(
                    text = { Text("第 $index 节") },
                    onClick = {
                        onChange(index)
                        expanded = false
                    }
                )
            }
        }
    }
}
