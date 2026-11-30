package com.zhixing.timetable.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.R
import com.zhixing.timetable.ZhiXingApp
import com.zhixing.timetable.network.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

private data class XgLocalFile(val field: String, val file: File, val name: String, val mime: String)

/** 两种已核对的起草表单。附件只保存在本机，用户确认提交后才上传。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
@android.annotation.SuppressLint("ApplySharedPref") // 确认提交前必须保证草稿及防重复标记已落盘。
internal fun XgApplicationScreen(application: XgApplication, client: XgxtClient, onBack: () -> Unit,
    onRecords: () -> Unit, officialPath: String? = null, onOpenWeb: (String, String) -> Unit = { _, _ -> }) {
    val context = LocalContext.current
    val app = context.applicationContext as ZhiXingApp
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val account = remember { java.security.MessageDigest.getInstance("SHA-256")
        .digest(app.prefs.xgxtUsername.toByteArray()).take(8).joinToString("") { "%02x".format(it) } }
    val prefs = remember { context.getSharedPreferences("xgxt_application_drafts", android.content.Context.MODE_PRIVATE) }
    val draftKey = "$account/${application.modelId}/${application.versionId}"
    val pendingKey = "$account/${application.modelId}/pending"
    val draft = remember(application) { runCatching { JSONObject(prefs.getString(draftKey, "{}").orEmpty()) }.getOrDefault(JSONObject()) }
    var values by remember(application) { mutableStateOf(application.values.toMutableMap().apply {
        val saved = draft.optJSONObject("values") ?: JSONObject()
        application.inputs.filter { it.editable }.forEach { field ->
            if (saved.has(field.id)) put(field.id, saved.optString(field.id))
            if (field.key.endsWith("Text")) {
                val id = field.form + "/" + field.key.removeSuffix("Text") + "Value"
                if (saved.has(id)) put(id, saved.optString(id))
            }
        }
    }.let { XgApplications.recompute(application, it) }) }
    var nodes by remember(application) { mutableStateOf(JSONArray(application.source.optJSONArray("targetNodes")?.toString() ?: "[]").also { current ->
        val saved = draft.optJSONArray("nodes") ?: JSONArray()
        for (i in 0 until current.length()) {
            val node = current.getJSONObject(i)
            val old = (0 until saved.length()).map { saved.getJSONObject(it) }.firstOrNull { it.optString("nodeId") == node.optString("nodeId") } ?: continue
            if (node.optBoolean("allowDeselect")) node.put("selected", old.optBoolean("selected"))
            if (node.optBoolean("selectUser")) {
                val handlers = node.optJSONArray("nodeHandlers") ?: JSONArray()
                val oldHandlers = old.optJSONArray("nodeHandlers") ?: JSONArray()
                for (j in 0 until handlers.length()) {
                    val handler = handlers.getJSONObject(j)
                    val previous = (0 until oldHandlers.length()).map { oldHandlers.getJSONObject(it) }
                        .firstOrNull { it.optString("userId") == handler.optString("userId") && it.optString("handlerId") == handler.optString("handlerId") }
                    if (previous != null) handler.put("selected", previous.optBoolean("selected"))
                }
            }
        }
    }) }
    var opinion by remember(application) { mutableStateOf(draft.optString("opinion")) }
    var localFiles by remember(application) { mutableStateOf(buildList {
        val saved = draft.optJSONArray("files") ?: JSONArray()
        val directory = File(context.cacheDir, "xgxt-drafts/$account").canonicalFile
        for (i in 0 until saved.length()) {
            val row = saved.getJSONObject(i)
            val file = File(row.optString("path")).canonicalFile
            if (file.parentFile == directory && file.isFile && application.inputs.any { it.id == row.optString("field") })
                add(XgLocalFile(row.getString("field"), file, row.getString("name"), row.getString("mime")))
        }
    }) }
    var errors by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var confirming by remember { mutableStateOf(false) }
    var succeeded by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf(prefs.contains(pendingKey)) }
    var confirmReset by remember { mutableStateOf(false) }
    var pickerField by remember { mutableStateOf<XgInput?>(null) }
    var uploadField by remember { mutableStateOf<XgInput?>(null) }

    fun saveDraft(current: Map<String, String> = values, files: List<XgLocalFile> = localFiles, durable: Boolean = true): Boolean {
        val fileRows = JSONArray()
        files.forEach { f -> fileRows.put(JSONObject().put("field", f.field).put("path", f.file.absolutePath).put("name", f.name).put("mime", f.mime)) }
        val data = JSONObject().put("values", JSONObject(current)).put("opinion", opinion).put("files", fileRows).put("nodes", nodes)
        val editor = prefs.edit().putString(draftKey, data.toString())
        if (durable) return editor.commit()
        editor.apply()
        return true
    }

    LaunchedEffect(values, opinion, localFiles, nodes, succeeded) {
        if (!succeeded) {
            kotlinx.coroutines.delay(600)
            saveDraft(durable = false)
        }
    }

    fun stagedValues(): Map<String, String> = values.toMutableMap().apply {
        localFiles.groupBy { it.field }.forEach { (field, files) ->
            put(field, listOf(get(field).orEmpty(), files.joinToString(",") { "local" }).filter { it.isNotBlank() }.joinToString(","))
        }
    }

    fun leave() {
        if (busy) return
        if (!succeeded && !saveDraft()) { message = "本地填写内容保存失败，请稍后重试"; return }
        keyboard?.hide(); focus.clearFocus(); onBack()
    }
    BackHandler { leave() }

    fun importSelectedFiles(field: XgInput?, uris: List<Uri>) {
        if (field == null || uris.isEmpty()) {
            uploadField = null
            return
        }
        scope.launch {
            busy = true; progress = "正在读取附件…"; message = null
            val added = mutableListOf<XgLocalFile>()
            try {
                val limit = field.config.optInt("limit", 0)
                val existingCount = localFiles.count { it.field == field.id } + values[field.id].orEmpty().split(',').count { it.isNotBlank() }
                require(limit <= 0 || uris.size + existingCount <= limit) { "${field.label}最多允许${limit}个附件" }
                withContext(Dispatchers.IO) {
                    val directory = File(context.cacheDir, "xgxt-drafts/$account").apply { mkdirs() }
                    uris.forEach { uri ->
                        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        } ?: "附件"
                        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                        val target = File(directory, UUID.randomUUID().toString())
                        try {
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                target.outputStream().use { output ->
                                    val buffer = ByteArray(8192); var total = 0L
                                    while (true) { val count = input.read(buffer); if (count < 0) break
                                        total += count; require(total <= 30L * 1024 * 1024) { "单个附件不能超过30MB" }; output.write(buffer, 0, count) }
                                }
                            } ?: throw IllegalArgumentException("无法读取所选文件")
                            require(target.length() > 0) { "不能选择空文件" }
                            added.add(XgLocalFile(field.id, target, name, mime))
                        } catch (e: Exception) { target.delete(); throw e }
                    }
                }
                localFiles = localFiles + added
                saveDraft(files = localFiles)
            } catch (e: CancellationException) { added.forEach { it.file.delete() }; throw e }
            catch (e: Exception) { added.forEach { it.file.delete() }; message = e.message ?: "附件读取失败，请重新选择" }
            finally { busy = false; uploadField = null }
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        importSelectedFiles(uploadField, uris)
    }
    val galleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(100)
    ) { uris ->
        importSelectedFiles(uploadField, uris)
    }

    fun validateForConfirmation() {
        keyboard?.hide(); focus.clearFocus(); message = null
        errors = XgApplications.validate(application, stagedValues())
        if (errors.isNotEmpty()) { message = "请检查标红的填写项"; return }
        try { XgApplications.selectedTargets(nodes) } catch (e: IllegalArgumentException) { message = e.message; return }
        scope.launch {
            busy = true; progress = "正在核对学校表单…"
            try {
                check(saveDraft()) { "本地填写内容保存失败，请稍后重试" }
                client.verifyApplication(application)
                confirming = true
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { message = e.message ?: "学校表单核对失败，请稍后重试" }
            finally { busy = false }
        }
    }

    fun submit() {
        if (busy || pending || succeeded) return
        confirming = false
        busy = true
        scope.launch {
            var requestStarted = false
            try {
                // 附件逐个上传，成功后立即保存ID，服务器明确拒绝时重试无需重复上传。
                val files = localFiles.toList()
                for ((index, file) in files.withIndex()) {
                    progress = "正在上传附件 ${index + 1}/${files.size}…"
                    val uploaded = client.uploadApplicationFile(file.file, file.mime, file.name)
                    val updated = values.toMutableMap()
                    updated[file.field] = listOf(updated[file.field].orEmpty(), uploaded.id).filter { it.isNotBlank() }.joinToString(",")
                    values = updated
                    localFiles = localFiles - file
                    check(saveDraft()) { "附件已上传，但本地保存失败，请返回核对后再试" }
                    file.file.delete()
                }
                progress = "正在提交申请，请稍候…"
                check(prefs.edit().putString(pendingKey, System.currentTimeMillis().toString()).commit()) { "无法记录本次提交，请稍后再试" }
                pending = true; requestStarted = true
                client.submitApplication(application, values, nodes, opinion)
                succeeded = true
                prefs.edit().remove(draftKey).remove(pendingKey).commit()
                pending = false; message = null
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (requestStarted && e is XgSubmissionException && !e.uncertain || requestStarted && e is IllegalArgumentException) {
                    prefs.edit().remove(pendingKey).commit(); pending = false
                }
                message = e.message ?: "操作未完成，请稍后再试"
            } finally { busy = false }
        }
    }

    pickerField?.let { field ->
        XgChoiceDialog(field, client, values, enabled = !busy, onDismiss = { pickerField = null }) { selected ->
            scope.launch {
                busy = true; progress = "正在读取关联信息…"; message = null
                try {
                    values = client.selectApplicationChoices(application, values, field, selected)
                    errors = errors - field.id
                    saveDraft()
                    pickerField = null
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { message = e.message ?: "关联信息读取失败"; pickerField = null }
                finally { busy = false }
            }
        }
    }

    if (confirming) AlertDialog(onDismissRequest = { confirming = false }, title = { Text("确认提交${application.title}？") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                Text("确认后将上传附件并正式提交至学校。")
                Spacer(Modifier.height(12.dp))
                application.inputs.filter { it.kind != "uploader" && (it.editable || it.key == "fdDayNum") }.forEach { field ->
                    val raw = values[field.id].orEmpty()
                    val display = field.options.firstOrNull { it.first == raw }?.second ?: raw
                    Text("${field.label}：${display.ifBlank { "未填写" }}", fontSize = 13.sp, modifier = Modifier.padding(vertical = 3.dp))
                }
                val uploadedCount = application.inputs.filter { it.kind == "uploader" }.sumOf { values[it.id].orEmpty().split(',').count { id -> id.isNotBlank() } }
                Text("附件：已上传 $uploadedCount 个，待上传 ${localFiles.size} 个", fontSize = 13.sp)
                val selected = XgApplications.selectedTargets(nodes)
                for (i in 0 until selected.length()) {
                    val node = selected.getJSONObject(i); val handlers = node.getJSONArray("nodeHandlers")
                    Text(node.optString("nodeName") + "：" + (0 until handlers.length()).joinToString("、") { handlers.getJSONObject(it).optString("userName") }, fontSize = 13.sp)
                }
            }
        }, confirmButton = { TextButton(onClick = { submit() }) { Text("确认提交") } },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text("继续修改") } })

    if (confirmReset) AlertDialog(onDismissRequest = { confirmReset = false }, title = { Text("已核对申请记录？") },
        text = { Text("只有确认申请记录里没有本次申请，才恢复提交。若学校处理较慢，请稍后再次查看，避免重复申请。") },
        confirmButton = { TextButton(onClick = { prefs.edit().remove(pendingKey).commit(); pending = false; confirmReset = false }) { Text("已确认没有，恢复填写") } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("取消") } })

    val personalFields = remember(application) { application.inputs.filter {
        !it.editable && it.kind != "uploader" && it.key != "fdDayNum" &&
            !it.label.contains("说明") && !it.label.contains("承诺") && !it.label.contains("材料")
    } }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { leave() }, enabled = !busy) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "返回") }
            Text(application.title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            if (!busy && !succeeded) TextButton(onClick = { if (saveDraft()) message = "已保存到本机" else message = "保存失败，请稍后重试" }) { Text("保存") }
            if (officialPath != null) {
                IconButton(onClick = { onOpenWeb(application.title, officialPath) }, enabled = !busy) {
                    Icon(painterResource(R.drawable.ic_web), contentDescription = "在学校网页打开", modifier = Modifier.size(20.dp))
                }
            }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (succeeded) item {
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)) {
                    Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("申请已提交", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text("学校已确认接收，可在申请记录中查看办理进度。", fontSize = 14.sp)
                        Button(onClick = onRecords, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("查看申请记录") }
                    }
                }
            } else {
                item {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("填写申请", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("草稿自动保存", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (personalFields.isNotEmpty()) item {
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.32f)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                if (personalFields.any { it.autoFilled }) "本人信息（自动获取）" else "申请人信息",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            personalFields.chunked(2).forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    pair.forEach { field -> Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(field.label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            if (field.autoFilled) {
                                                Spacer(Modifier.width(4.dp))
                                                Text("自动", fontSize = 9.sp, color = MaterialTheme.colorScheme.primary)
                                            }
                                        }
                                        val value = values[field.id].orEmpty()
                                        Text(field.options.firstOrNull { it.first == value }?.second ?: value.ifBlank { "学校未提供" },
                                            fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    } }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
                if (pending) item {
                    Text("上次提交结果尚未确认，请先核对申请记录。", color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRecords, enabled = !busy) { Text("查看申请记录") }
                    TextButton(onClick = { confirmReset = true }, enabled = !busy) { Text("已核对记录，恢复填写") }
                }
                items(application.inputs.filter { it !in personalFields }, key = { it.id }) { field ->
                    val value = values[field.id].orEmpty()
                    val fieldError = errors[field.id]
                    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp)).padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(field.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            if (field.required) Text("必填", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.height(6.dp))
                        when {
                            field.kind == "uploader" -> {
                                val ids = value.split(',').filter { it.isNotBlank() }
                                ids.forEachIndexed { index, id -> Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("已上传附件 ${index + 1}", Modifier.weight(1f), fontSize = 12.sp)
                                    TextButton(onClick = {
                                        values = values + (field.id to ids.filter { it != id }.joinToString(",")); saveDraft()
                                    }, enabled = !busy && !pending && field.editable) { Text("移除") }
                                } }
                                localFiles.filter { it.field == field.id }.forEach { local ->
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                            Text(local.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                            Text("待提交 · %.1f KB".format(local.file.length() / 1024.0), fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        TextButton(
                                            onClick = {
                                                localFiles = localFiles - local
                                                saveDraft()
                                                local.file.delete()
                                            },
                                            enabled = !busy && !pending
                                        ) { Text("移除") }
                                    }
                                }
                                if (field.editable) FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            uploadField = field
                                            galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                        },
                                        enabled = !busy && !pending
                                    ) { Text("从相册选择") }
                                    OutlinedButton(
                                        onClick = {
                                            uploadField = field
                                            filePicker.launch(arrayOf("*/*"))
                                        },
                                        enabled = !busy && !pending
                                    ) { Text("选择其他文件") }
                                }
                            }
                            !field.editable -> Text(field.options.firstOrNull { it.first == value }?.second ?: value.ifBlank { "学校未提供" }, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            field.kind == "date" -> OutlinedButton(onClick = {
                                keyboard?.hide(); focus.clearFocus()
                                val initial = runCatching { LocalDateTime.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) }
                                    .recoverCatching { java.time.LocalDate.parse(value).atStartOfDay() }.getOrDefault(LocalDateTime.now())
                                DatePickerDialog(context, { _, year, month, day ->
                                    val date = "%04d-%02d-%02d".format(java.util.Locale.ROOT, year, month + 1, day)
                                    fun update(text: String) { values = XgApplications.recompute(application, values + (field.id to text)); errors = errors - field.id; saveDraft() }
                                    if (field.config.optString("type") == "datetime") TimePickerDialog(context, { _, hour, minute ->
                                        update(date + " %02d:%02d".format(java.util.Locale.ROOT, hour, minute))
                                    }, initial.hour, initial.minute, true).show() else update(date)
                                }, initial.year, initial.monthValue - 1, initial.dayOfMonth).show()
                            }, enabled = !busy && !pending, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                                Text(value.ifBlank { "选择${field.label}" }, Modifier.weight(1f), color = if (value.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                                Text("›", fontSize = 22.sp)
                            }
                            field.options.isNotEmpty() -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                field.options.forEach { (key, label) -> FilterChip(selected = value == key,
                                    onClick = { values = values + (field.id to key); errors = errors - field.id; saveDraft() },
                                    enabled = !busy && !pending, label = { Text(label, fontSize = 13.sp) }) }
                            }
                            field.kind in setOf("org", "org-text", "selectBox", "select-box-text") -> OutlinedButton(onClick = { pickerField = field }, enabled = !busy && !pending, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(12.dp)) {
                                Text(value.ifBlank { "选择${field.label}" }, Modifier.weight(1f), color = if (value.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                                Text("›", fontSize = 22.sp)
                            }
                            else -> OutlinedTextField(value = value, onValueChange = {
                                values = values + (field.id to it); errors = errors - field.id
                            }, enabled = !busy && !pending, singleLine = field.kind != "textarea", minLines = if (field.kind == "textarea") 3 else 1,
                                isError = fieldError != null, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                        }
                        if (fieldError != null) Text(fieldError, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp)).padding(16.dp)) {
                    Text("审批流程", fontWeight = FontWeight.SemiBold)
                    for (i in 0 until nodes.length()) {
                        val node = nodes.getJSONObject(i)
                        val handlers = node.optJSONArray("nodeHandlers") ?: JSONArray()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = node.optBoolean("selected"), enabled = !busy && !pending && (!node.optBoolean("selected") || node.optBoolean("allowDeselect")), onCheckedChange = { checked ->
                                nodes = JSONArray(nodes.toString()).also { it.getJSONObject(i).put("selected", checked) }
                            })
                            Text(node.optString("nodeName"), fontSize = 14.sp)
                        }
                        for (j in 0 until handlers.length()) {
                            val handler = handlers.getJSONObject(j)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = handler.optBoolean("selected"), enabled = !busy && !pending && node.optBoolean("selectUser"), onCheckedChange = { selected ->
                                    nodes = JSONArray(nodes.toString()).also { it.getJSONObject(i).getJSONArray("nodeHandlers").getJSONObject(j).put("selected", selected) }
                                })
                                Text(handler.optString("userName").ifBlank { handler.optString("handlerName") }, fontSize = 13.sp)
                            }
                        }
                        if (handlers.length() == 0) Text("学校未提供可选处理人，可点右上角学校网页办理", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }
                }
                }
                item { OutlinedTextField(value = opinion, onValueChange = { opinion = it }, enabled = !busy && !pending, label = { Text("提交说明（选填）") }, modifier = Modifier.fillMaxWidth()) }
            }
            if (message != null) item {
                Surface(shape = RoundedCornerShape(12.dp), color = if (message == "已保存到本机") MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer) {
                    Text(message.orEmpty(), Modifier.fillMaxWidth().padding(14.dp), fontSize = 13.sp)
                }
            }
            if (busy) item { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(20.dp)); Spacer(Modifier.width(10.dp)); Text(progress, fontSize = 13.sp) } }
            item { Spacer(Modifier.height(12.dp)) }
        }
        if (!succeeded) Surface(color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Button(onClick = { validateForConfirmation() }, enabled = !busy && !pending,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().height(50.dp)) {
                    Text(if (busy) "正在处理…" else if (pending) "请先核对申请记录" else "核对并提交", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun XgChoiceDialog(field: XgInput, client: XgxtClient, values: Map<String, String>, enabled: Boolean,
    onDismiss: () -> Unit, onConfirm: (List<XgChoice>) -> Unit) {
    val scope = rememberCoroutineScope()
    val supportsStudents = field.config.optString("orgType").contains("student")
    val supportsUsers = field.config.optString("orgType").contains("user")
    val currentClassId = remember(field.id, values) {
        if (!supportsStudents) null else values.entries.firstOrNull { (key, value) ->
            key.endsWith("/fdTyfcthdnfhztcsapValue") && value.matches(Regex("[0-9]+"))
        }?.value?.substringBefore(',')
    }
    var choiceScope by remember(field.id, currentClassId) {
        mutableStateOf(when {
            field.kind in setOf("selectBox", "select-box-text") -> "squad"
            supportsStudents && currentClassId != null -> "class"
            supportsStudents -> "student"
            else -> "user"
        })
    }
    var query by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<XgChoice>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var requestId by remember { mutableStateOf(0) }
    val selected = remember(field.id) { mutableStateListOf<XgChoice>().apply {
        val ids = values[field.form + "/" + field.key.removeSuffix("Text") + "Value"].orEmpty().split(',')
        val names = values[field.id].orEmpty().split(',')
        ids.forEachIndexed { index, id -> if (id.isNotBlank()) add(XgChoice(id, names.getOrElse(index) { id })) }
    } }
    val multiple = field.config.optString("selectType") == "2"
    val availableScopes = buildList {
        if (field.kind in setOf("selectBox", "select-box-text")) add("squad")
        else {
            if (supportsStudents && currentClassId != null) add("class")
            if (supportsStudents) add("student")
            if (supportsUsers) add("user")
        }
    }
    fun scopeLabel(value: String): String = when (value) {
        "class" -> "同班同学"
        "student" -> "全校学生"
        "user" -> "教师"
        else -> "班级"
    }
    fun search(more: Boolean) {
        if (!enabled || (more && busy)) return
        val request = ++requestId
        val requestedScope = choiceScope
        val requestedQuery = query.trim()
        val requestedType = if (requestedScope in setOf("class", "student")) "student"
            else if (requestedScope == "user") "user" else "squad"
        val requestedSquadId = currentClassId.takeIf { requestedScope == "class" }
        busy = true; error = null
        if (!more) {
            rows = emptyList()
            total = 0
        }
        scope.launch {
            try {
                val page = client.applicationChoices(requestedType, requestedQuery, if (more) rows.size else 0, requestedSquadId)
                if (requestId != request) return@launch
                val merged = (if (more) rows + page.rows else page.rows).distinctBy { it.id }
                if (more && merged.size == rows.size && merged.size < page.total) throw IllegalArgumentException("学校没有返回后续选项，请重新查询")
                rows = merged; total = page.total
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (requestId == request) error = e.message ?: "查询失败" }
            finally { if (requestId == request) busy = false }
        }
    }
    LaunchedEffect(field.id, choiceScope, enabled) {
        if (enabled) search(false)
    }
    AlertDialog(onDismissRequest = { if (enabled) onDismiss() }, title = { Text("选择${field.label}") },
        text = { Column(Modifier.heightIn(max = 560.dp)) {
            if (availableScopes.size > 1) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableScopes.forEach { item ->
                        FilterChip(selected = choiceScope == item, enabled = enabled, onClick = {
                            if (choiceScope != item) {
                                choiceScope = item
                                query = ""
                                rows = emptyList()
                                total = 0
                                error = null
                            }
                        }, label = { Text(scopeLabel(item), fontSize = 13.sp) })
                    }
                }
            }
            Text(
                when (choiceScope) {
                    "class" -> "已显示同班预设名单，可以直接勾选"
                    "student" -> "已显示学生预设名单，可以直接勾选"
                    "user" -> "已显示教师预设名单，可以直接勾选"
                    else -> "已显示班级预设名单，可以直接勾选"
                },
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    enabled = enabled && !busy,
                    placeholder = { Text("姓名、学号、工号或班级") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Button(onClick = { search(false) }, enabled = enabled && !busy,
                    contentPadding = PaddingValues(horizontal = 14.dp)) { Text("搜索") }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("已选 ${selected.size} 项", Modifier.weight(1f), fontSize = 12.sp)
                if (multiple) {
                    val allLoadedSelected = rows.isNotEmpty() && rows.all { item -> selected.any { it.id == item.id } }
                    TextButton(
                        onClick = {
                            if (allLoadedSelected) {
                                selected.removeAll { item -> rows.any { it.id == item.id } }
                            } else {
                                rows.forEach { item ->
                                    if (selected.none { it.id == item.id }) selected.add(item)
                                }
                            }
                        },
                        enabled = enabled && rows.isNotEmpty()
                    ) {
                        Text(if (allLoadedSelected) "取消当前全选" else "全选当前名单")
                    }
                }
            }
            Text(
                if (query.isBlank()) "当前预设名单：$total 项" else "搜索结果：$total 项",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(min = 180.dp, max = 340.dp)) {
                items(selected.toList().filter { picked -> rows.none { it.id == picked.id } }, key = { "selected/${it.id}" }) { choice ->
                    TextButton(onClick = { selected.remove(choice) }, enabled = enabled) { Text("${choice.name} ×") }
                }
                items(rows, key = { it.id }) { choice ->
                    Row(Modifier.fillMaxWidth().clickable(enabled = enabled) {
                        if (selected.any { it.id == choice.id }) selected.removeAll { it.id == choice.id }
                        else { if (!multiple) selected.clear(); selected.add(choice) }
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = selected.any { it.id == choice.id }, onCheckedChange = null)
                        Column(Modifier.padding(vertical = 5.dp)) { Text(choice.name, fontSize = 14.sp); Text(choice.detail, fontSize = 11.sp) }
                    }
                }
                if (total > rows.size) item { TextButton(onClick = { search(true) }, enabled = enabled && !busy) { Text("加载更多（${rows.size}/$total）") } }
            }
            if (busy) Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("正在加载名单…", fontSize = 12.sp)
            }
            if (error != null) Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
            if (rows.isEmpty() && !busy && error == null) Text("没有找到可选名单，可以换个关键词搜索。", fontSize = 12.sp)
        } },
        confirmButton = { TextButton(onClick = { onConfirm(selected.toList()) }, enabled = enabled && !busy) { Text("确定") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = enabled) { Text("取消") } })
}
