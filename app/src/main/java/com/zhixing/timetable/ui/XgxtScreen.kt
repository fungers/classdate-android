package com.zhixing.timetable.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private val TAB_NAMES = listOf("综合素质", "申请记录", "奖助学金", "通知公告")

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
    val client = remember { XgxtClient() }

    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var person by remember { mutableStateOf<XgPersonInfo?>(null) }
    var batches by remember { mutableStateOf<List<XgBatch>>(emptyList()) }
    var scores by remember { mutableStateOf<List<XgScore>>(emptyList()) }
    var selectedBatchId by remember { mutableStateOf<String?>(null) }
    var flows by remember { mutableStateOf<XgFlowPage?>(null) }
    var flowRole by remember { mutableStateOf(1) }
    var flowCache by remember { mutableStateOf<Map<Int, XgFlowPage>>(emptyMap()) }
    var aidTasks by remember { mutableStateOf<List<XgAidTask>>(emptyList()) }
    var notices by remember { mutableStateOf<List<XgNotice>>(emptyList()) }
    var tab by remember { mutableStateOf(0) }

    fun loadBatch(batchId: String?) {
        scope.launch {
            try {
                scores = client.scores(batchId)
            } catch (e: Exception) {
                error = e.xgxtMessage()
            }
        }
    }

    fun loadFlows(role: Int) {
        if (flowCache[role] != null) {
            flows = flowCache[role]
            return
        }
        scope.launch {
            try {
                val page = client.flows(role)
                flowCache = flowCache + (role to page)
                if (flowRole == role) flows = page
            } catch (e: Exception) {
                error = e.xgxtMessage()
            }
        }
    }

    fun refreshAll() {
        scope.launch {
            loading = true
            error = null
            flowCache = emptyMap()
            try {
                client.login(app.prefs.xgxtUsername.trim(), app.prefs.xgxtPassword)
                coroutineScope {
                    val personJob = async { client.personInfo() }
                    val batchJob = async { client.batches() }
                    val noticeJob = async { client.notices() }
                    person = personJob.await()
                    batches = batchJob.await()
                    notices = noticeJob.await()
                    val first = batches.firstOrNull()
                    selectedBatchId = first?.batchId
                    scores = if (first != null) client.scores(first.batchId) else emptyList()
                    val page = client.flows(1)
                    flowCache = mapOf(1 to page)
                    flows = page
                    aidTasks = client.aidTasks()
                }
            } catch (e: Exception) {
                error = e.xgxtMessage()
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { refreshAll() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        XgxtTopBar(
            loading = loading,
            onBack = onBack,
            onRefresh = { refreshAll() }
        )

        when {
            loading && person == null -> LoadingBlock("正在登录学工系统…")
            error != null && person == null -> ErrorBlock(error!!) { refreshAll() }
            else -> {
                val colors = MaterialTheme.colorScheme
                LazyColumn(Modifier.fillMaxSize().navigationBarsPadding().padding(horizontal = 16.dp)) {
                    item {
                        person?.let { PersonCard(it) }
                        Spacer(Modifier.height(12.dp))
                        TabChips(tab) { tab = it }
                        if (error != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                error.orEmpty(),
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = colors.error
                            )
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
                            if (scores.isEmpty()) {
                                item { EmptyHint("这个学年还没发布综测成绩，等教务公布后再看") }
                            } else {
                                items(scores) { score -> ScoreCard(score) }
                            }
                        }
                        1 -> {
                            item {
                                FlowRoleChips(flowRole, flows?.total) { role ->
                                    flowRole = role
                                    flows = flowCache[role]
                                    loadFlows(role)
                                }
                            }
                            val rows = flows?.rows.orEmpty()
                            if (rows.isEmpty()) {
                                item {
                                    EmptyHint(
                                        when (flowRole) {
                                            1 -> "还没有发起过申请"
                                            2 -> "没有待你处理的流程"
                                            else -> "没有你办理过的流程"
                                        }
                                    )
                                }
                            } else {
                                items(rows, key = { it.flowId.ifBlank { it.flowNo + it.title } }) { flow ->
                                    FlowCard(flow)
                                }
                            }
                        }
                        2 -> {
                            if (aidTasks.isEmpty()) {
                                item { EmptyHint("目前没有对开的奖助学金或评优任务") }
                            } else {
                                items(aidTasks, key = { it.taskId.ifBlank { it.name } }) { task -> AidCard(task) }
                            }
                        }
                        else -> {
                            if (notices.isEmpty()) {
                                item { EmptyHint("暂时没有通知公告") }
                            } else {
                                items(notices, key = { it.informationId.ifBlank { it.title } }) { notice ->
                                    NoticeCard(notice)
                                }
                            }
                        }
                    }

                    item { Spacer(Modifier.height(28.dp)) }
                }
            }
        }
    }
}

private fun Exception.xgxtMessage(): String =
    if (this is XgxtException) message ?: "学工系统出了点问题" else (message ?: "学工系统出了点问题")

/* ------------------------------------------------------------------ 顶部栏 */

@Composable
private fun XgxtTopBar(loading: Boolean, onBack: () -> Unit, onRefresh: () -> Unit) {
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
        TAB_NAMES.forEachIndexed { index, name ->
            Chip(text = name, selected = index == current) { onSelect(index) }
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
                text = if (index == current && total != null) "$name $total" else name,
                selected = index == current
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
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceVariant.copy(alpha = 0.32f))
            .padding(horizontal = 14.dp, vertical = 12.dp)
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
private fun ErrorBlock(message: String, onRetry: () -> Unit) {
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
            TextButton(onClick = onRetry) { Text("重试") }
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
