package com.zhixing.timetable.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.ModalBottomSheetProperties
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import com.zhixing.timetable.AppPrefs
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import com.zhixing.timetable.util.CourseTimeRules
import java.util.Locale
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
 * 星期固定取点选格子；课程默认选节次，日程只选时间，记住上次主动选择的类型。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddCourseSheet(
    dayOfWeek: Int,
    section: Int,
    currentWeek: Int,
    sectionTimes: List<SectionTime>,
    onDismiss: () -> Unit,
    onSubmit: (NewCourseInput, (Boolean) -> Unit) -> Unit,
    initialCourse: com.zhixing.timetable.vm.CourseItem? = null
) {
    val context = LocalContext.current
    val prefs = remember(context) { AppPrefs(context) }
    var showCourseTime by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(Unit) { sheetState.expand() }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    fun closeSheet() {
        keyboard?.hide()
        focus.clearFocus()
        scope.launch { sheetState.hide() }.invokeOnCompletion { if (!sheetState.isVisible) onDismiss() }
    }

    var isEvent by rememberSaveable { mutableStateOf(initialCourse?.isEvent ?: prefs.lastManualEntryIsEvent) }
    var name by rememberSaveable { mutableStateOf(initialCourse?.name.orEmpty()) }
    var room by rememberSaveable { mutableStateOf(initialCourse?.room.orEmpty()) }
    var teacher by rememberSaveable { mutableStateOf(initialCourse?.teacher.orEmpty()) }
    var startSection by rememberSaveable { mutableStateOf(initialCourse?.startSection ?: section) }
    var endSection by rememberSaveable {
        mutableStateOf(initialCourse?.endSection ?: (section + 1).coerceAtMost(WeekUtils.TOTAL_SECTIONS))
    }
    var weeksRaw by rememberSaveable { mutableStateOf(initialCourse?.weeksRaw ?: CourseTimeRules.defaultWeeks(currentWeek)) }
    val selectedDay = initialCourse?.dayOfWeek ?: dayOfWeek
    // 课程与日程的时间草稿分开，切换类型不会把日程时间带进课程。
    var courseStart by rememberSaveable { mutableStateOf(initialCourse?.takeUnless { it.isEvent }?.customStartTime.orEmpty()) }
    var courseEnd by rememberSaveable { mutableStateOf(initialCourse?.takeUnless { it.isEvent }?.customEndTime.orEmpty()) }
    var eventStart by rememberSaveable { mutableStateOf(initialCourse?.takeIf { it.isEvent }?.customStartTime.orEmpty()) }
    var eventEnd by rememberSaveable { mutableStateOf(initialCourse?.takeIf { it.isEvent }?.customEndTime.orEmpty()) }
    var editingEnd by remember { mutableStateOf<Boolean?>(null) }
    val customStart = if (isEvent) eventStart else courseStart
    val customEnd = if (isEvent) eventEnd else courseEnd
    val startTime = customStart.ifBlank { sectionTimes.getOrNull(startSection - 1)?.start.orEmpty() }
    val endTime = customEnd.ifBlank { sectionTimes.getOrNull(endSection - 1)?.end.orEmpty() }
    val timeValid = CourseTimeRules.validCustomRange(startTime, endTime)
    val weeksValid = WeekUtils.parseWeeks(weeksRaw).isNotEmpty()
    val customTime = customStart.isNotBlank() || customEnd.isNotBlank()

    val dayLabel = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")
        .getOrElse(selectedDay - 1) { "周?" }

    ModalBottomSheet(
        modifier = Modifier.edgeBounce(clip = false),
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false),
        containerColor = colors.surface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
        dragHandle = null,
        scrimColor = Color.Black.copy(alpha = 0.45f)
    ) {
        KeyboardFirstBackHandler { if (!saving) closeSheet() }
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
                        text = (if (initialCourse == null) "添加" else "编辑") + if (isEvent) "日程待办" else "课程",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "$dayLabel · 第 $currentWeek 周",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = colors.onSurfaceVariant
                )

                Spacer(Modifier.height(18.dp))

                Row {
                    androidx.compose.material3.FilterChip(selected = !isEvent,
                        enabled = !saving,
                        onClick = { isEvent = false; prefs.lastManualEntryIsEvent = false }, label = { Text("课程") })
                    Spacer(Modifier.width(12.dp))
                    androidx.compose.material3.FilterChip(selected = isEvent,
                        enabled = !saving,
                        onClick = { isEvent = true; prefs.lastManualEntryIsEvent = true }, label = { Text("日程待办") })
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (isEvent) "日程名称（必填）" else "课程名（必填）") },
                    placeholder = { Text(if (isEvent) "例如：提交作业、社团会议" else "例如：线性代数（D）") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = room,
                    onValueChange = { room = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (isEvent) "地点（选填）" else "教室") },
                    placeholder = { Text(if (isEvent) "例如：会议室、线上" else "例如：1教103") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(12.dp))
                if (!isEvent) OutlinedTextField(
                    value = teacher,
                    onValueChange = { teacher = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("老师") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )

                Spacer(Modifier.height(16.dp))
                if (!isEvent) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionPicker(
                            label = "开始节",
                            value = startSection,
                            modifier = Modifier.weight(1f)
                        ) { picked ->
                            if (startSection != picked) {
                                courseStart = ""; courseEnd = ""; showCourseTime = false
                            }
                            startSection = picked
                            if (endSection < picked) endSection = picked
                        }
                        Spacer(Modifier.width(12.dp))
                        SectionPicker(
                            label = "结束节",
                            value = endSection,
                            modifier = Modifier.weight(1f)
                        ) { picked ->
                            if (endSection != picked) {
                                courseStart = ""; courseEnd = ""; showCourseTime = false
                            }
                            endSection = picked
                            if (startSection > picked) startSection = picked
                        }
                    }
                    TextButton(onClick = { showCourseTime = !showCourseTime }) {
                        Text(if (showCourseTime) "收起自定义时间" else "自定义时间")
                    }
                }
                if (isEvent || showCourseTime) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = {
                            keyboard?.hide(); focus.clearFocus(); editingEnd = false
                        }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                            Text("开始 $startTime", fontSize = 13.sp)
                        }
                        Spacer(Modifier.width(12.dp))
                        OutlinedButton(onClick = {
                            keyboard?.hide(); focus.clearFocus(); editingEnd = true
                        }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                            Text("结束 $endTime", fontSize = 13.sp)
                        }
                    }
                }
                if (!timeValid) {
                    Text("结束时间应晚于开始时间", color = colors.error, fontSize = 12.sp)
                }
                if (!isEvent && showCourseTime && customTime) {
                    TextButton(onClick = { courseStart = ""; courseEnd = "" }) {
                        Text("恢复节次时间")
                    }
                }

                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = weeksRaw,
                    onValueChange = { weeksRaw = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("周次") },
                    isError = !weeksValid,
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "支持 1-16周、1-15周(单)、1,3,5周",
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    color = colors.onSurfaceVariant
                )

                Spacer(Modifier.height(22.dp))
                if (saveFailed) Text("未能保存，请检查记录和当前账号后重试", color = colors.error, fontSize = 12.sp)
                Button(
                    onClick = {
                        saving = true
                        saveFailed = false
                        keyboard?.hide()
                        focus.clearFocus()
                        onSubmit(
                            NewCourseInput(
                                editingId = initialCourse?.id,
                                editingOwnerId = initialCourse?.ownerId.orEmpty(),
                                name = name,
                                room = room,
                                teacher = if (isEvent) "" else teacher,
                                dayOfWeek = selectedDay,
                                startSection = startSection,
                                endSection = endSection,
                                weeksRaw = weeksRaw,
                                customStartTime = if (customTime || isEvent) startTime else "",
                                customEndTime = if (customTime || isEvent) endTime else "",
                                isEvent = isEvent
                            )
                        ) { success ->
                            saving = false
                            if (success) closeSheet() else saveFailed = true
                        }
                    },
                    enabled = !saving && name.isNotBlank() && weeksValid && timeValid,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(if (saving) "保存中…" else if (initialCourse == null) "保存" else "保存修改", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = { closeSheet() },
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("取消", color = colors.onSurfaceVariant)
                }
            }
        }
    }
    editingEnd?.let { end ->
        key(end) {
            val value = if (end) endTime else startTime
            val parts = value.split(":")
            val picker = rememberTimePickerState(
                initialHour = parts.getOrNull(0)?.toIntOrNull() ?: 8,
                initialMinute = parts.getOrNull(1)?.toIntOrNull() ?: 0,
                is24Hour = true
            )
            AlertDialog(
                onDismissRequest = { editingEnd = null },
                title = { Text(if (end) "结束时间" else "开始时间") },
                text = {
                    BoxWithConstraints {
                        if (maxWidth < 256.dp) TimeInput(state = picker) else TimePicker(state = picker)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val picked = String.format(Locale.ROOT, "%02d:%02d", picker.hour, picker.minute)
                        // 自定义整段同时保存两端，后续改全局作息不会改变这门课。
                        if (isEvent) {
                            if (end) { eventStart = startTime; eventEnd = picked }
                            else { eventEnd = endTime; eventStart = picked }
                        } else {
                            if (end) { courseStart = startTime; courseEnd = picked }
                            else { courseEnd = endTime; courseStart = picked }
                        }
                        editingEnd = null
                    }) { Text("确定") }
                },
                dismissButton = { TextButton(onClick = { editingEnd = null }) { Text("取消") } },
                properties = DialogProperties(usePlatformDefaultWidth = false),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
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
    var expanded by rememberSaveable { mutableStateOf(false) }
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

