package com.zhixing.timetable.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.ZhiXingApp
import com.zhixing.timetable.network.XgAidTask
import com.zhixing.timetable.network.XgBatch
import com.zhixing.timetable.network.XgFlow
import com.zhixing.timetable.network.XgFlowPage
import com.zhixing.timetable.network.XgNotice
import com.zhixing.timetable.network.XgPersonInfo
import com.zhixing.timetable.network.XgScore
import com.zhixing.timetable.network.XgxtClient
import com.zhixing.timetable.network.XgxtException
import android.content.Intent
import android.graphics.BitmapFactory
import androidx.core.content.FileProvider
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.produceState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.zhixing.timetable.network.XgAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.foundation.text.selection.SelectionContainer
import com.zhixing.timetable.R
import com.zhixing.timetable.network.XgService
import com.zhixing.timetable.network.XgDocument
import com.zhixing.timetable.network.XgSection
import com.zhixing.timetable.network.XgField
import com.zhixing.timetable.network.XgxtDocuments
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val TAB_NAMES = listOf("综合素质", "申请记录", "奖助学金", "通知公告", "服务大厅")

/**
 * 学工系统页面。数据全部走 [XgxtClient] 的原生接口，不嵌 WebView。
 *
 * 进页面先登录一次，然后把个人信息、综测、申请记录、奖助、公告一次拉齐；
 * 数据量很小（都是几十条以内），一次拉完比按需加载更好维护。
 */
@Composable
internal fun XgxtRoute(onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as ZhiXingApp
    val scope = rememberCoroutineScope()
    val client = remember { app.xgxtClient }

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var savedAtMillis by remember { mutableStateOf(0L) }
    var person by remember { mutableStateOf<XgPersonInfo?>(null) }
    var batches by remember { mutableStateOf<List<XgBatch>>(emptyList()) }
    var scores by remember { mutableStateOf<List<XgScore>>(emptyList()) }
    var selectedBatchId by remember { mutableStateOf<String?>(null) }
    var flows by remember { mutableStateOf<XgFlowPage?>(null) }
    var flowRole by remember { mutableStateOf(1) }
    var flowQuery by remember { mutableStateOf("") }
    var flowStatus by remember { mutableStateOf(-1) }
    var flowCache by remember { mutableStateOf<Map<Int, XgFlowPage>>(emptyMap()) }
    var aidTasks by remember { mutableStateOf<List<XgAidTask>>(emptyList()) }
    var notices by remember { mutableStateOf<List<XgNotice>>(emptyList()) }
    var tab by remember { mutableStateOf(4) }
    var services by remember { mutableStateOf<List<XgService>>(emptyList()) }
    var flowBusy by remember { mutableStateOf(false) }
    var flowJob by remember { mutableStateOf<Job?>(null) }
    var flowRequestId by remember { mutableStateOf(0) }
    var batchBusy by remember { mutableStateOf(false) }
    var dataGeneration by remember { mutableStateOf(0) }
    var documentOpen by remember { mutableStateOf(false) }
    var documentTitle by remember { mutableStateOf("") }
    var document by remember { mutableStateOf<XgDocument?>(null) }
    var documentError by remember { mutableStateOf<String?>(null) }
    var documentJob by remember { mutableStateOf<Job?>(null) }
    var documentLoader by remember { mutableStateOf<(suspend () -> XgDocument)?>(null) }
    var webOpen by remember { mutableStateOf(false) }
    var webTitle by remember { mutableStateOf("") }
    var webUrl by remember { mutableStateOf("") }

    suspend fun ensureSessionReady() {
        val account = app.prefs.xgxtUsername.trim()
        val pwd = app.prefs.xgxtPassword
        if (account.isBlank() || pwd.isBlank()) throw XgxtException("请先登录学工系统")
        client.ensureSession(account, pwd)
    }

    fun openWeb(title: String, path: String) {
        val safe = XgxtDocuments.safePath(path) ?: return
        webTitle = title.ifBlank { "学校网页" }
        webUrl = XgxtClient.DEFAULT_BASE_URL + safe
        if (client.hasSessionFor(app.prefs.xgxtUsername)) {
            webOpen = true
        } else {
            scope.launch {
                runCatching { ensureSessionReady() }
                webOpen = true
            }
        }
    }

    fun openDocument(title: String, loader: suspend () -> XgDocument) {
        documentJob?.cancel()
        documentTitle = title
        document = null
        documentError = null
        documentOpen = true
        documentLoader = loader
        documentJob = scope.launch {
            try {
                ensureSessionReady()
                document = loader()
            }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { documentError = e.xgxtMessage() }
        }
    }

    fun closeDocument() {
        documentJob?.cancel()
        documentOpen = false
    }

    /** 学工账号和教务账号不通用，首次进来必须自己登录一次 */
    var showLogin by remember { mutableStateOf(!app.prefs.xgxtHasCredentials) }
    var loginBusy by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }

    fun loadBatch(batchId: String?) {
        val generation = dataGeneration
        selectedBatchId = batchId
        batchBusy = true
        scores = emptyList()
        scope.launch {
            try {
                ensureSessionReady()
                val result = client.scores(batchId)
                if (generation == dataGeneration && batchId == selectedBatchId) scores = result
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (generation == dataGeneration) error = e.xgxtMessage() }
            finally { if (generation == dataGeneration && batchId == selectedBatchId) batchBusy = false }
        }
    }

    fun loadFlows(role: Int, more: Boolean = false) {
        if (more && flowBusy) return
        flowJob?.cancel()
        val requestId = ++flowRequestId
        error = null
        if (!more && flowCache[role] != null) {
            flows = flowCache[role]
            flowBusy = false
            return
        }
        val generation = dataGeneration
        val previous = if (more) flowCache[role] else null
        flowBusy = true
        flowJob = scope.launch {
            try {
                ensureSessionReady()
                val page = client.flows(role, offset = previous?.rows?.size ?: 0)
                val merged = page.copy(rows = (previous?.rows.orEmpty() + page.rows).distinctBy { it.flowId })
                if (previous != null && merged.rows.size == previous.rows.size && merged.rows.size < page.total)
                    throw XgxtException("学校没有返回后续记录，请稍后重试")
                if (generation == dataGeneration && requestId == flowRequestId) {
                    flowCache = flowCache + (role to merged)
                    if (flowRole == role) flows = merged
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (generation == dataGeneration && requestId == flowRequestId) error = e.xgxtMessage() }
            finally { if (generation == dataGeneration && requestId == flowRequestId) flowBusy = false }
        }
    }

    fun refreshAll() {
        flowJob?.cancel()
        flowRequestId++
        dataGeneration++
        flowBusy = false
        batchBusy = false
        val generation = dataGeneration
        val requestedRole = flowRole
        val account = app.prefs.xgxtUsername.trim()
        scope.launch {
            loading = true
            error = null
            flowCache = emptyMap()
            try {
                ensureSessionReady()
                // 单个模块故障不清空其他模块；各读取请求由客户端处理会话失效。
                suspend fun <T> module(block: suspend () -> T): T? = try { block() }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    if (generation == dataGeneration) error = e.xgxtMessage()
                    null
                }
                coroutineScope {
                    val p = async { module { client.personInfo() } }
                    val b = async { module { client.batches() } }
                    val n = async { module { client.notices() } }
                    val f = async { module { client.flows(requestedRole) } }
                    val a = async { module { client.aidTasks() } }
                    val m = async { module { client.services() } }
                    val newPerson = p.await()
                    val newBatches = b.await()
                    val newNotices = n.await()
                    val newFlows = f.await()
                    val newAid = a.await()
                    val newServices = m.await()
                    if (generation == dataGeneration) {
                        if (newPerson != null) person = newPerson
                        if (newBatches != null) batches = newBatches
                        if (newNotices != null) notices = newNotices
                        if (newFlows != null) {
                            flows = newFlows
                            flowCache = mapOf(requestedRole to newFlows)
                        }
                        if (newAid != null) aidTasks = newAid
                        if (newServices != null) services = newServices
                        val first = batches.firstOrNull { it.batchId == selectedBatchId } ?: batches.firstOrNull()
                        selectedBatchId = first?.batchId
                        val newScores = if (first != null) module { client.scores(first.batchId) } else emptyList()
                        if (newScores != null) scores = newScores
                        val hasData = person != null || services.isNotEmpty() || flows != null || notices.isNotEmpty() || aidTasks.isNotEmpty()
                        if (hasData && account.isNotBlank() && account == app.prefs.xgxtUsername.trim()) {
                            val now = System.currentTimeMillis()
                            val snapshot = com.zhixing.timetable.data.XgxtSnapshot(
                                person = person,
                                batches = batches,
                                scores = scores,
                                selectedBatchId = selectedBatchId,
                                flows = flows,
                                flowRole = requestedRole,
                                aidTasks = aidTasks,
                                notices = notices,
                                services = services,
                                savedAtMillis = now
                            )
                            val saved = withContext(Dispatchers.IO) {
                                runCatching { app.xgxtCache.save(account, snapshot) }.isSuccess
                            }
                            if (saved) savedAtMillis = now
                        }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (generation == dataGeneration) error = e.xgxtMessage() }
            finally { if (generation == dataGeneration) loading = false }
        }
    }

    /**
     * 提交学工账号密码：先真登录一次验证，成功了再落盘记住，
     * 避免把错误密码记进配置，下次进来又报同一个错。
     */
    fun submitLogin(account: String, pwd: String) {
        if (account.isBlank() || pwd.isBlank()) {
            loginError = "账号和密码都要填"
            return
        }
        scope.launch {
            loginBusy = true
            loginError = null
            try {
                val trimmed = account.trim()
                val previous = app.prefs.xgxtUsername.trim()
                client.login(trimmed, pwd)
                if (previous.isNotBlank() && previous != trimmed) {
                    withContext(Dispatchers.IO) { app.xgxtCache.remove(previous) }
                }
                app.prefs.saveXgxtCredentials(trimmed, pwd)
                savedAtMillis = 0L
                showLogin = false
                loginBusy = false
                // showLogin 变回 false 后，上方的 LaunchedEffect 会重新挂载并拉数据
            } catch (e: Exception) {
                loginError = e.xgxtMessage()
                loginBusy = false
            }
        }
    }

    fun openLoginForm() {
        dataGeneration++
        documentJob?.cancel()
        documentOpen = false
        client.clearSession()
        savedAtMillis = 0L
        person = null
        scores = emptyList()
        batches = emptyList()
        flows = null
        flowCache = emptyMap()
        flowQuery = ""
        flowStatus = -1
        aidTasks = emptyList()
        notices = emptyList()
        services = emptyList()
        flowBusy = false
        batchBusy = false
        error = null
        loginError = null
        showLogin = true
    }

    // 优先展示本地快照秒开；首次无缓存或登录切换后再拉取最新数据
    LaunchedEffect(showLogin, app.prefs.xgxtUsername) {
        if (!showLogin && app.prefs.xgxtHasCredentials) {
            val account = app.prefs.xgxtUsername.trim()
            val cached = withContext(Dispatchers.IO) { app.xgxtCache.load(account) }
            if (cached != null) {
                person = cached.person
                batches = cached.batches
                scores = cached.scores
                selectedBatchId = cached.selectedBatchId
                flows = cached.flows
                flowRole = cached.flowRole
                flowCache = cached.flows?.let { mapOf(cached.flowRole to it) }.orEmpty()
                aidTasks = cached.aidTasks
                notices = cached.notices
                services = cached.services
                savedAtMillis = cached.savedAtMillis
                loading = false
            } else {
                refreshAll()
            }
        }
    }

    LaunchedEffect(flowQuery, flowStatus, flowRole, flows?.rows?.size, flowBusy, loading, error) {
        if (!showLogin && !loading && !flowBusy && error == null &&
            (flowQuery.isNotBlank() || flowStatus != -1) && (flows?.rows?.size ?: 0) < (flows?.total ?: 0)) {
            loadFlows(flowRole, more = true)
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        XgxtTopBar(
            loading = loading && !showLogin,
            onBack = onBack,
            onOpenWeb = { openWeb("学校网页", "sys/portal") },
            onRefresh = { refreshAll() }
        )

        when {
            showLogin -> XgxtLoginForm(
                initialAccount = app.prefs.xgxtUsername,
                busy = loginBusy,
                error = loginError,
                onSubmit = { account, pwd -> submitLogin(account, pwd) }
            )
            loading && person == null -> LoadingBlock("正在登录学工系统…")
            error != null && person == null && services.isEmpty() && flows == null && notices.isEmpty() && aidTasks.isEmpty() -> ErrorBlock(error!!, onRetry = { refreshAll() }, onSwitchAccount = { openLoginForm() })
            else -> {
                val colors = MaterialTheme.colorScheme
                LazyColumn(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 16.dp)) {
                    item {
                        person?.let { p ->
                            Box(Modifier.clickable { openDocument("个人学籍信息") { client.studentDetail() } }) { PersonCard(p) }
                        }
                        if (savedAtMillis > 0L) {
                            Spacer(Modifier.height(6.dp))
                            val time = java.time.format.DateTimeFormatter.ofPattern("M/d HH:mm")
                                .format(java.time.Instant.ofEpochMilli(savedAtMillis).atZone(java.time.ZoneId.systemDefault()))
                            Text(
                                "本地记录 · $time",
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        TabChips(tab) { tab = it }
                        if (error != null) {
                            Spacer(Modifier.height(8.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    error.orEmpty(),
                                    modifier = Modifier.weight(1f),
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = colors.error
                                )
                                TextButton(onClick = { openLoginForm() }) {
                                    Text("更新密码", fontSize = 11.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    when (tab) {
                        0 -> {
                            item {
                                BatchChips(batches, selectedBatchId) { id ->
                                    if (id != selectedBatchId) {
                                        selectedBatchId = id
                                        loadBatch(id)
                                    }
                                }
                            }
                            if (batchBusy) {
                                item { EmptyHint("正在读取综测成绩…") }
                            } else if (scores.isEmpty()) {
                                item { EmptyHint("这个学年还没发布综测成绩，等教务公布后再看") }
                            } else {
                                items(scores) { score -> ScoreCard(score) }
                            }
                        }
                        1 -> {
                            item {
                                FlowRoleChips(flowRole, flows?.total) { role ->
                                    if (!loading && flowRole != role) {
                                        flowRole = role
                                        flowStatus = -1
                                        flowQuery = ""
                                        flows = flowCache[role]
                                        loadFlows(role)
                                    }
                                }
                            }
                            item {
                                OutlinedTextField(value = flowQuery, onValueChange = { flowQuery = it },
                                    label = { Text("搜索标题、编号或日期") }, singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
                                Spacer(Modifier.height(8.dp))
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(-1 to "全部", 0 to "草稿", 1 to "办理中", 2 to "已完成", 3 to "已终止", 4 to "已撤销").forEach { (value, label) ->
                                        Chip(label, flowStatus == value) { flowStatus = value }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                            val allRows = flows?.rows.orEmpty()
                            val rows = XgxtDocuments.filterFlows(allRows, flowQuery, flowStatus)
                            if (rows.isEmpty()) {
                                item {
                                    EmptyHint(
                                        if (flowQuery.isNotBlank() || flowStatus != -1) {
                                            if (flowBusy) "正在查找申请…" else "没有匹配的申请"
                                        } else when (flowRole) {
                                            1 -> "还没有发起过申请"
                                            2 -> "没有待你处理的流程"
                                            else -> "没有你办理过的流程"
                                        }
                                    )
                                }
                            } else {
                                items(rows, key = { it.flowId.ifBlank { it.flowNo + it.title } }) { flow ->
                                    Box(Modifier.clickable { openDocument(flow.title) { client.flowDetail(flow) } }) { FlowCard(flow) }
                                }
                            }
                            item {
                                if (flowBusy) EmptyHint("正在读取记录…")
                                else if ((flows?.total ?: 0) > allRows.size) {
                                    TextButton(onClick = { loadFlows(flowRole, more = true) }, modifier = Modifier.fillMaxWidth()) {
                                        Text("加载更多（${allRows.size}/${flows?.total ?: 0}）")
                                    }
                                }
                            }
                        }
                        2 -> {
                            if (aidTasks.isEmpty()) {
                                item { EmptyHint("目前没有对开的奖助学金或评优任务") }
                            } else {
                                items(aidTasks, key = { it.taskId.ifBlank { it.name } }) { task ->
                                    Box(Modifier.clickable { openDocument(task.name) { client.aidDetail(task) } }) { AidCard(task) }
                                }
                            }
                        }
                        3 -> {
                            if (notices.isEmpty()) {
                                item { EmptyHint("暂时没有通知公告") }
                            } else {
                                items(notices, key = { it.informationId.ifBlank { it.title } }) { notice ->
                                    Box(Modifier.clickable { openDocument(notice.title) { client.noticeDetail(notice) } }) { NoticeCard(notice) }
                                }
                            }
                        }
                    }

                    if (tab == 4) {
                        item {
                            Text("学校服务", fontWeight = FontWeight.SemiBold, fontSize = 16.sp,
                                modifier = Modifier.padding(vertical = 8.dp))
                        }
                        if (services.isEmpty()) item { EmptyHint("学校暂未返回可用服务，可刷新重试") }
                        items(services.chunked(4), key = { it.first().path }) { row ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { service ->
                                    XgServiceButton(service, Modifier.weight(1f)) {
                                        when {
                                            service.modelId.isNotBlank() -> openDocument(service.title) { client.application(service) }
                                            service.path.startsWith("student/custom/page/studentCustomMainEdit") -> openDocument(service.title) { client.studentDetail() }
                                            service.path.contains("flowPersonalList") -> tab = 1
                                            service.path.contains("aidProjectTaskStudentList") -> tab = 2
                                            service.path.contains("studentScorePersonList") -> tab = 0
                                            else -> openDocument(service.title) { XgDocument(service.title, emptyList(),
                                                "可点右上角学校网页继续办理", service.path) }
                                        }
                                    }
                                }
                                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(28.dp)) }
                }
            }
        }
    }
    AnimatedVisibility(visible = documentOpen,
        enter = slideInHorizontally(tween(260)) { it },
        exit = slideOutHorizontally(tween(240)) { it }) {
        XgDocumentScreen(documentTitle, document, documentError, client, ::closeDocument, onOpenWeb = ::openWeb, onRecords = {
            closeDocument()
            tab = 1
            flowRole = 1
            flowStatus = -1
            flowQuery = ""
            refreshAll()
        }) {
            documentLoader?.let { openDocument(documentTitle, it) }
        }
    }
    AnimatedVisibility(visible = webOpen,
        enter = slideInHorizontally(tween(260)) { it },
        exit = slideOutHorizontally(tween(240)) { it }) {
        XgWebScreen(webTitle, webUrl, client.webCookies()) { webOpen = false }
    }
    BackHandler(enabled = documentOpen) { closeDocument() }
    }
}

@Composable
private fun XgServiceButton(service: XgService, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val icon = when {
        service.path.startsWith("student/custom/page/studentCustomMainEdit") -> Icons.Default.AccountCircle
        service.path.contains("flowPersonalList") -> Icons.Default.List
        service.path.contains("aidProjectTaskStudentList") || service.path.contains("studentScorePersonList") -> Icons.Default.Star
        service.title.contains("请假") -> Icons.Default.DateRange
        service.modelId.isNotBlank() -> Icons.Default.Edit
        else -> Icons.Default.Info
    }
    Column(modifier.height(106.dp).clip(RoundedCornerShape(16.dp))
        .background(colors.surfaceVariant.copy(alpha = 0.32f)).clickable(onClick = onClick)
        .padding(horizontal = 4.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(25.dp))
        Spacer(Modifier.height(9.dp))
        Text(service.title, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
            color = colors.onSurface)
    }
}

@Composable
private fun XgDocumentScreen(title: String, document: XgDocument?, error: String?, client: XgxtClient,
    onBack: () -> Unit, onRecords: () -> Unit, onOpenWeb: (String, String) -> Unit, onRetry: () -> Unit) {
    document?.application?.let { application ->
        XgApplicationScreen(application, client, onBack, onRecords,
            officialPath = document?.officialPath?.let { XgxtDocuments.safePath(it) },
            onOpenWeb = onOpenWeb)
        return
    }
    val context = LocalContext.current
    val app = context.applicationContext as ZhiXingApp
    val scope = rememberCoroutineScope()
    var busyFile by remember { mutableStateOf<String?>(null) }
    var fileError by remember { mutableStateOf<String?>(null) }
    var imagePreview by remember { mutableStateOf<java.io.File?>(null) }
    fun openAttachment(attachment: XgAttachment) {
        if (busyFile != null) return
        busyFile = attachment.id
        fileError = null
        scope.launch {
            try {
                val suffix = attachment.name.substringAfterLast('.', "bin").lowercase()
                    .takeIf { it.matches(Regex("[a-z0-9]{1,8}")) } ?: "bin"
                val account = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(app.prefs.xgxtUsername.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
                val target = java.io.File(context.cacheDir, "xgxt/$account/${attachment.id}.$suffix")
                val file = client.downloadAttachment(attachment, target)
                if (attachment.mime.startsWith("image/") || suffix in listOf("jpg", "jpeg", "png", "webp", "gif")) {
                    imagePreview = file
                } else {
                    val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                    val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(suffix)
                        ?: attachment.mime
                    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                }
            } catch (e: CancellationException) { throw e }
            catch (e: android.content.ActivityNotFoundException) { fileError = "手机上没有可打开此类附件的应用" }
            catch (e: Exception) { fileError = e.xgxtMessage() }
            finally { busyFile = null }
        }
    }
    imagePreview?.let { file -> XgImagePreview(file) { imagePreview = null } }
    val officialPath = document?.let { XgxtDocuments.safePath(it.officialPath) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "返回") }
            Text(document?.title ?: title, Modifier.weight(1f).padding(end = 16.dp), fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (document != null && officialPath != null) {
                IconButton(onClick = { onOpenWeb(document.title, officialPath) }) {
                    Icon(painterResource(R.drawable.ic_web), contentDescription = "在学校网页打开", modifier = Modifier.size(20.dp))
                }
            }
        }
        when {
            error != null -> ErrorBlock(error, onRetry)
            document == null -> LoadingBlock("正在读取学校数据…")
            else -> {
                val historyFields = document.sections
                    .firstOrNull { it.title == "流转记录" || it.fields.any { field -> field.kind == "history" } }
                    ?.fields.orEmpty()
                if (historyFields.isNotEmpty()) {
                    XgFlowDocumentTabs(
                        document = document,
                        historyFields = historyFields,
                        busyFile = busyFile,
                        fileError = fileError,
                        onOpenAttachment = ::openAttachment,
                        onRetry = onRetry
                    )
                } else {
                    LazyColumn(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 16.dp)) {
                        if (fileError != null) item {
                            Text(fileError.orEmpty(), color = MaterialTheme.colorScheme.error, fontSize = 12.sp,
                                modifier = Modifier.padding(vertical = 8.dp))
                        }
                        if (document.notice.isNotBlank()) item {
                            Text(document.notice, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp))
                        }
                        document.sections.forEach { section ->
                            item { Text(section.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 12.dp)) }
                            item {
                                CardBox {
                                    section.fields.forEachIndexed { index, field ->
                                        if (index > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                                        Text(field.label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(Modifier.height(5.dp))
                                        val value = field.value.ifBlank {
                                            if (!field.available) "学校未返回此项" else "未填写"
                                        }
                                        SelectionContainer { Text(value, fontSize = 14.sp, lineHeight = 21.sp) }
                                        field.attachments.forEach { attachment ->
                                            TextButton(onClick = { openAttachment(attachment) }, enabled = busyFile == null) {
                                                Text(if (busyFile == attachment.id) "正在下载…" else attachment.name,
                                                    fontSize = 13.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (document.sections.all { it.fields.isEmpty() }) item { EmptyHint("此页暂无可展示的详情") }
                        item { TextButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("重新加载详情") } }
                    }
                }
            }
        }
    }
}

private data class XgFlowDetailTab(
    val title: String,
    val sections: List<XgSection> = emptyList(),
    val history: List<XgField> = emptyList()
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun XgFlowDocumentTabs(
    document: XgDocument,
    historyFields: List<XgField>,
    busyFile: String?,
    fileError: String?,
    onOpenAttachment: (XgAttachment) -> Unit,
    onRetry: () -> Unit
) {
    val overview = document.sections.filter { it.title == "流程信息" }
    val formSections = document.sections.filterNot { section ->
        section.title == "流程信息" || section.fields.any { it.kind == "history" }
    }
    val tabs = remember(document.sections, historyFields) {
        buildList {
            if (formSections.any { it.fields.isNotEmpty() }) {
                add(XgFlowDetailTab("表单信息", sections = formSections.filter { it.fields.isNotEmpty() }))
            }
            if (overview.isNotEmpty()) add(XgFlowDetailTab("流程信息", sections = overview))
            add(XgFlowDetailTab("流转记录", history = historyFields))
        }
    }
    val pagerState = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        if (fileError != null) {
            Text(fileError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        if (document.notice.isNotBlank()) {
            Text(document.notice, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        ScrollableTabRow(
            selectedTabIndex = pagerState.currentPage,
            edgePadding = 8.dp,
            divider = {}
        ) {
            tabs.forEachIndexed { index, tab ->
                Tab(
                    selected = pagerState.currentPage == index,
                    onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                    text = { Text(tab.title, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
                )
            }
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().weight(1f).edgeBounce(horizontal = true)
        ) { page ->
            val tab = tabs[page]
            if (tab.history.isNotEmpty()) {
                XgFlowHistoryPage(tab.history)
            } else {
                XgFlowSectionPage(
                    sections = tab.sections,
                    busyFile = busyFile,
                    onOpenAttachment = onOpenAttachment,
                    onRetry = onRetry
                )
            }
        }
    }
}

@Composable
private fun XgFlowSectionPage(
    sections: List<XgSection>,
    busyFile: String?,
    onOpenAttachment: (XgAttachment) -> Unit,
    onRetry: () -> Unit
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        sections.forEach { section ->
            item(key = "title/${section.title}") {
                Text(section.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
            }
            item(key = "section/${section.title}") {
                CardBox {
                    section.fields.forEachIndexed { index, field ->
                        if (index > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                        Text(field.label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(5.dp))
                        val value = field.value.ifBlank {
                            if (!field.available) "学校未返回此项" else "未填写"
                        }
                        SelectionContainer { Text(value, fontSize = 14.sp, lineHeight = 21.sp) }
                        field.attachments.forEach { attachment ->
                            TextButton(onClick = { onOpenAttachment(attachment) }, enabled = busyFile == null) {
                                Text(if (busyFile == attachment.id) "正在下载…" else attachment.name, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
        if (sections.all { it.fields.isEmpty() }) item { EmptyHint("此页暂无可展示的详情") }
        item {
            TextButton(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("重新加载详情") }
        }
    }
}

@Composable
private fun XgFlowHistoryPage(history: List<XgField>) {
    val colors = MaterialTheme.colorScheme
    val recordCount = history.count { it.kind == "history" }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 20.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("审批流转", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("$recordCount 条记录", fontSize = 12.sp, color = colors.onSurfaceVariant)
            }
        }
        itemsIndexed(history, key = { _, field -> field.name }) { index, field ->
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.width(34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.size(28.dp).clip(CircleShape).background(colors.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${index + 1}", color = colors.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (index < history.lastIndex) {
                        Box(Modifier.width(2.dp).height(72.dp).background(colors.outlineVariant.copy(alpha = 0.55f)))
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceVariant.copy(alpha = 0.30f)).padding(14.dp)
                ) {
                    Column {
                        Text(field.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface)
                        Spacer(Modifier.height(7.dp))
                        val lines = field.value.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
                        if (lines.isEmpty()) {
                            Text("学校未返回此节点的处理信息", fontSize = 13.sp, color = colors.onSurfaceVariant)
                        } else {
                            lines.forEachIndexed { lineIndex, line ->
                                if (lineIndex > 0) Spacer(Modifier.height(4.dp))
                                Text(
                                    line,
                                    fontSize = if (lineIndex == 0) 13.sp else 13.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = if (lineIndex == 0) FontWeight.Medium else FontWeight.Normal,
                                    color = if (lineIndex == 0) colors.onSurface else colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            if (index < history.lastIndex) Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun XgImagePreview(file: java.io.File, onClose: () -> Unit) {
    val previewHeight = (LocalConfiguration.current.screenHeightDp * 0.65f).coerceIn(180f, 460f).dp
    var loading by remember(file) { mutableStateOf(true) }
    var scale by remember(file) { mutableStateOf(1f) }
    var pan by remember(file) { mutableStateOf(Offset.Zero) }
    val image by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                val options = BitmapFactory.Options().apply { inSampleSize = 1 }
                while (bounds.outWidth / options.inSampleSize > 3072 || bounds.outHeight / options.inSampleSize > 3072)
                    options.inSampleSize *= 2
                BitmapFactory.decodeFile(file.absolutePath, options)?.asImageBitmap()
            }.getOrNull()
        }
        loading = false
    }
    Dialog(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface).padding(12.dp)) {
            Box(Modifier.fillMaxWidth().height(previewHeight).clipToBounds()
                .pointerInput(file) {
                    detectTransformGestures { _, shift, zoom, _ ->
                        val previous = scale
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        pan = if (scale <= 1f) Offset.Zero else pan * (scale / previous) + shift
                        val maxX = size.width * (scale - 1f) / 2f
                        val maxY = size.height * (scale - 1f) / 2f
                        pan = Offset(pan.x.coerceIn(-maxX, maxX), pan.y.coerceIn(-maxY, maxY))
                    }
                }.pointerInput(file) {
                    detectTapGestures(onDoubleTap = {
                        scale = if (scale > 1f) 1f else 2.5f
                        pan = Offset.Zero
                    })
                }, contentAlignment = Alignment.Center) {
                when {
                    loading -> CircularProgressIndicator(Modifier.size(24.dp))
                    image != null -> Image(image!!, "申请附件", Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale; scaleY = scale; translationX = pan.x; translationY = pan.y
                    }, contentScale = ContentScale.Fit)
                    else -> Text("图片暂时无法显示")
                }
            }
            Text("双指缩放 · 双击放大或复原", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
            TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("关闭") }
        }
    }
}

private fun Exception.xgxtMessage(): String =
    if (this is XgxtException) message ?: "学工系统暂时不可用，请稍后重试" else "暂时无法读取学工数据，请稍后重试"

/* ------------------------------------------------------------------ 顶部栏 */

@Composable
private fun XgxtTopBar(
    loading: Boolean,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit,
    onRefresh: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "返回",
                tint = colors.onSurface,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            "学工系统",
            modifier = Modifier.weight(1f),
            fontSize = 16.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface
        )
        if (loading) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(10.dp))
        }
        IconButton(onClick = onRefresh, enabled = !loading) {
            Icon(
                Icons.Default.Refresh,
                contentDescription = "刷新",
                tint = if (loading) colors.onSurfaceVariant.copy(alpha = 0.4f) else colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        IconButton(onClick = onOpenWeb) {
            Icon(
                painterResource(R.drawable.ic_web),
                contentDescription = "打开学校网页",
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/* ---------------------------------------------------------------- 登录表单 */

/**
 * 学工系统登录表单。只在首次进入（或主动换号）时出现，
 * 登录成功后账号密码会记到本地，下次进页面直接拉数据。
 */
@Composable
private fun XgxtLoginForm(
    initialAccount: String,
    busy: Boolean,
    error: String?,
    onSubmit: (String, String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var account by remember { mutableStateOf(initialAccount) }
    var pwd by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 26.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "登录学工系统",
            fontSize = 19.sp,
            lineHeight = 24.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface
        )
        Spacer(Modifier.height(7.dp))
        Text(
            "学工系统和课表（教务）是两套账号，需要单独登录一次",
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = account,
            onValueChange = { account = it },
            label = { Text("学号 / 账号", fontSize = 12.sp) },
            singleLine = true,
            enabled = !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
            shape = RoundedCornerShape(12.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = pwd,
            onValueChange = { pwd = it },
            label = { Text("密码", fontSize = 12.sp) },
            singleLine = true,
            enabled = !busy,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            shape = RoundedCornerShape(12.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp),
            modifier = Modifier.fillMaxWidth()
        )

        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                error,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = colors.error,
                textAlign = TextAlign.Center
            )
        }

        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { onSubmit(account, pwd) },
            enabled = !busy,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(46.dp)
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.onPrimary)
            } else {
                Text("登录", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "账号密码只存在本机，用来调学工系统的查询接口",
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = colors.onSurfaceVariant.copy(alpha = 0.75f),
            textAlign = TextAlign.Center
        )
    }
}

/* --------------------------------------------------------------- 个人信息 */

@Composable
private fun PersonCard(person: XgPersonInfo) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.primaryContainer.copy(alpha = 0.55f))
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                    .background(colors.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    person.name.take(1).ifBlank { "学" },
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    person.name.ifBlank { "未取到姓名" },
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                val sub = buildList {
                    if (person.studentNo.isNotBlank()) add(person.studentNo)
                    if (person.squadName.isNotBlank()) add(person.squadName)
                }.joinToString(" · ")
                if (sub.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(sub, fontSize = 11.sp, lineHeight = 15.sp, color = colors.onSurfaceVariant)
                }
            }
        }
        val extras = buildList {
            if (person.mobile.isNotBlank()) add("手机 ${person.mobile}")
            if (person.identityCardMasked.isNotBlank()) add("身份证 ${person.identityCardMasked}")
        }
        if (extras.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                extras.joinToString("    "),
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = colors.onSurfaceVariant
            )
        }
    }
}

/* ------------------------------------------------------------------ 切换条 */

@Composable
private fun TabChips(current: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(4, 0, 1, 2, 3).forEach { index ->
            Chip(text = TAB_NAMES[index], selected = index == current) { onSelect(index) }
        }
    }
}

@Composable
private fun BatchChips(batches: List<XgBatch>, selected: String?, onSelect: (String) -> Unit) {
    if (batches.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        batches.forEach { batch ->
            Chip(
                text = "${batch.schoolYear} 学年" + if (!batch.published) "（未发布）" else "",
                selected = batch.batchId == selected
            ) { onSelect(batch.batchId) }
        }
    }
}

@Composable
private fun FlowRoleChips(current: Int, total: Int?, onSelect: (Int) -> Unit) {
    val roleNames = listOf("我发起的", "待我处理", "我办理过")
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        roleNames.forEachIndexed { index, name ->
            Chip(
                text = if (index + 1 == current && total != null) "$name $total" else name,
                selected = index + 1 == current
            ) { onSelect(index + 1) }
        }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) colors.primary else colors.surfaceVariant.copy(alpha = 0.5f))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp)
    ) {
        Text(
            text,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.onPrimary else colors.onSurfaceVariant
        )
    }
}

/* ------------------------------------------------------------------ 内容卡 */

@Composable
private fun ScoreCard(score: XgScore) {
    CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${score.schoolYear} 学年".trim(),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "${score.totalScore}（总评分）".trim(),
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (score.squadRank.isNotBlank()) {
                Badge(text = "班级第 ${score.squadRank}", color = Color(0xFF3D6FE0))
            }
        }
        Spacer(Modifier.height(10.dp))
        InfoRow("平均学分绩点", score.avgScorePoint)
        InfoRow("绩点专业排名", score.avgScorePointRank)
        InfoRow("平时成绩", score.dailyScore)
        InfoRow("第二课堂", score.secondClassScore)
        InfoRow("总评专业排名", score.professionRank)
    }
}

@Composable
private fun FlowCard(flow: XgFlow) {
    CardBox {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    flow.title.ifBlank { "未命名流程" },
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                val meta = buildList {
                    if (flow.createTime.isNotBlank()) add(flow.createTime)
                    if (flow.flowNo.isNotBlank()) add("编号 ${flow.flowNo}")
                }.joinToString("    ")
                Text(
                    meta,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(10.dp))
            Badge(text = flow.statusText, color = flowStatusColor(flow.status))
        }
    }
}

@Composable
private fun AidCard(task: XgAidTask) {
    CardBox {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    task.name.ifBlank { "未命名任务" },
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (task.info.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        task.info,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Badge(text = task.statusText, color = Color(0xFF8E8E93))
        }
    }
}

@Composable
private fun NoticeCard(notice: XgNotice) {
    CardBox {
        Text(
            notice.title.ifBlank { "（无标题）" },
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        val meta = buildList {
            if (notice.publishTime.isNotBlank()) add(notice.publishTime)
            if (notice.orgName.isNotBlank()) add(notice.orgName)
        }.joinToString("    ")
        if (meta.isNotBlank()) {
            Text(meta, fontSize = 10.5.sp, lineHeight = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CardBox(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceVariant.copy(alpha = 0.24f))
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        content()
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth().padding(top = 5.dp)) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(text, fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, color = color)
    }
}

private fun flowStatusColor(status: Int): Color = when (status) {
    1 -> Color(0xFFE8A33D)
    2 -> Color(0xFF34A853)
    3, 4 -> Color(0xFFD9534F)
    else -> Color(0xFF8E8E93)
}

/* ---------------------------------------------------------------- 占位状态 */

@Composable
private fun LoadingBlock(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.2.dp)
            Spacer(Modifier.height(12.dp))
            Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ErrorBlock(message: String, onRetry: () -> Unit, onSwitchAccount: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                message,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            Row {
                TextButton(onClick = onRetry) { Text("重试") }
                if (onSwitchAccount != null) {
                    TextButton(onClick = onSwitchAccount) { Text("换账号登录") }
                }
            }
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}
