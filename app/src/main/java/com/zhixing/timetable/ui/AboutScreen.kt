package com.zhixing.timetable.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.BuildConfig
import com.zhixing.timetable.network.GitHubRelease
import com.zhixing.timetable.network.GitHubReleaseClient
import com.zhixing.timetable.network.ReleaseComparison
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 「设置 - 关于」二级页面：展示应用信息、GitHub 仓库入口与 GitHub Release 版本对比。
 */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current

    var reloadToken by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var releases by remember { mutableStateOf<List<GitHubRelease>>(emptyList()) }
    var expandedTag by remember { mutableStateOf<String?>(null) }

    BackHandler(onBack = onBack)

    LaunchedEffect(reloadToken) {
        loading = true
        errorMessage = null
        val result = withContext(Dispatchers.IO) {
            runCatching { GitHubReleaseClient.fetchReleases() }
        }
        result.onSuccess { list ->
            releases = list
        }.onFailure { err ->
            errorMessage = err.message?.takeIf { it.isNotBlank() } ?: "获取 GitHub Release 失败"
        }
        loading = false
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        AboutTopBar(onBack = onBack)

        Column(
            Modifier
                .fillMaxSize()
                .edgeBounce()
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

                    // 1. 应用信息
                    AboutCard {
                        Column(Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "智行课程表",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface
                                )
                                AboutBadge(
                                    text = "当前版本 v${BuildConfig.VERSION_NAME}",
                                    containerColor = colors.surfaceVariant,
                                    contentColor = colors.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "智行课程表是一款本地课表工具，可登录广西职业师范学院教务系统，自动解析并同步个人课表，支持周课表查看、周次切换、离线缓存与浅色/深色主题。",
                                fontSize = 12.5.sp,
                                lineHeight = 19.sp,
                                color = colors.onSurface
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "数据来源",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = colors.onSurface
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "jw.gxvnu.edu.cn（正方教务系统）",
                                fontSize = 12.sp,
                                color = colors.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "账号密码仅保存在本机，仅用于登录教务系统抓取课表；本应用不含广告、埋点与任何第三方统计。",
                                fontSize = 11.sp,
                                lineHeight = 17.sp,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    // 2. 开源仓库入口
                    AboutSectionLabel("开源仓库")
                    AboutCard {
                        AboutLinkRow(
                            title = "GitHub 仓库",
                            subtitle = "github.com/${GitHubReleaseClient.REPO_OWNER}/${GitHubReleaseClient.REPO_NAME}",
                            onClick = { openExternalUrl(context, GitHubReleaseClient.REPO_URL) },
                            showDivider = true
                        )
                        AboutLinkRow(
                            title = "全部 Release 页面",
                            subtitle = "在浏览器中查看所有历史发布与安装包",
                            onClick = { openExternalUrl(context, GitHubReleaseClient.RELEASES_PAGE_URL) },
                            showDivider = false
                        )
                    }

                    Spacer(Modifier.height(16.dp))

                    // 3. GitHub Release 版本区
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 6.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "GitHub Release",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.onSurfaceVariant
                        )
                        TextButton(
                            onClick = { if (!loading) reloadToken++ },
                            enabled = !loading,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (loading) "刷新中…" else "刷新",
                                fontSize = 12.sp
                            )
                        }
                    }

                    when {
                        loading && releases.isEmpty() -> {
                            AboutCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 22.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = "正在获取 GitHub Release…",
                                        fontSize = 12.5.sp,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        errorMessage != null && releases.isEmpty() -> {
                            AboutCard {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp)
                                ) {
                                    Text(
                                        text = errorMessage ?: "获取 GitHub Release 失败",
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp,
                                        color = colors.error
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "你也可以点击上方「GitHub 仓库」直接在浏览器查看。",
                                        fontSize = 11.sp,
                                        color = colors.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        TextButton(onClick = { reloadToken++ }) {
                                            Text("重试", fontSize = 12.5.sp)
                                        }
                                    }
                                }
                            }
                        }

                        releases.isEmpty() -> {
                            AboutCard {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 20.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "仓库暂未发布 Release",
                                        fontSize = 12.5.sp,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        else -> {
                            if (errorMessage != null) {
                                Text(
                                    text = "刷新失败：$errorMessage（当前显示上次结果）",
                                    modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
                                    fontSize = 11.sp,
                                    color = colors.error
                                )
                            }

                            val latest = GitHubReleaseClient.selectLatestRelease(releases)
                            if (latest != null) {
                                LatestReleaseCard(
                                    release = latest,
                                    onOpenRelease = { openExternalUrl(context, latest.htmlUrl) }
                                )
                            }

                            val history = releases.filter { it != latest }.take(5)
                            if (history.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                AboutSectionLabel("历史版本")
                                AboutCard {
                                    history.forEachIndexed { index, item ->
                                        val isExpanded = expandedTag == item.tagName
                                        HistoryReleaseRow(
                                            release = item,
                                            expanded = isExpanded,
                                            onToggle = {
                                                expandedTag = if (isExpanded) null else item.tagName
                                            },
                                            onOpenRelease = { openExternalUrl(context, item.htmlUrl) },
                                            showDivider = index < history.lastIndex
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(28.dp))
                }
            }
        }
    }
}

@Composable
private fun AboutTopBar(onBack: () -> Unit) {
    val colors = MaterialTheme.colorScheme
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
            Text(
                text = "关于智行课程表",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )
        }
        HorizontalDivider(color = colors.outlineVariant, thickness = 0.8.dp)
    }
}

@Composable
private fun LatestReleaseCard(
    release: GitHubRelease,
    onOpenRelease: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val comparison = GitHubReleaseClient.compareWithCurrent(release.version, BuildConfig.VERSION_NAME)
    val (badgeText, badgeBg, badgeFg, compareNote) = when (comparison) {
        ReleaseComparison.NEWER -> Quadruple(
            "发现新版本",
            colors.primaryContainer,
            colors.onPrimaryContainer,
            "当前 v${BuildConfig.VERSION_NAME} → 最新 ${release.tagName}"
        )
        ReleaseComparison.CURRENT -> Quadruple(
            "已是最新版本",
            colors.secondaryContainer,
            colors.onSecondaryContainer,
            "与当前安装版本 v${BuildConfig.VERSION_NAME} 一致"
        )
        ReleaseComparison.OLDER -> Quadruple(
            "当前版本较新",
            colors.surfaceVariant,
            colors.onSurfaceVariant,
            "当前 v${BuildConfig.VERSION_NAME} 高于线上 ${release.tagName}"
        )
    }

    AboutCard {
        Column(Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = release.tagName,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    if (release.isPrerelease) {
                        Spacer(Modifier.width(6.dp))
                        AboutBadge(
                            text = "预发布",
                            containerColor = colors.surfaceVariant,
                            contentColor = colors.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                AboutBadge(
                    text = badgeText,
                    containerColor = badgeBg,
                    contentColor = badgeFg
                )
            }

            if (release.name.isNotBlank() && release.name != release.tagName) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = release.name,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.onSurface
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = compareNote,
                fontSize = 11.5.sp,
                color = if (comparison == ReleaseComparison.NEWER) colors.primary else colors.onSurfaceVariant
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = "发布时间：${GitHubReleaseClient.formatPublishedAt(release.publishedAt)}",
                fontSize = 11.5.sp,
                color = colors.onSurfaceVariant
            )

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.7f), thickness = 0.8.dp)
            Spacer(Modifier.height(10.dp))

            Text(
                text = "更新说明",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = GitHubReleaseClient.formatNotes(release.body),
                fontSize = 12.sp,
                lineHeight = 18.5.sp,
                color = colors.onSurfaceVariant
            )

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onOpenRelease,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text("在 GitHub 查看此版本", fontSize = 12.5.sp)
                }
            }
        }
    }
}

@Composable
private fun HistoryReleaseRow(
    release: GitHubRelease,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenRelease: () -> Unit,
    showDivider: Boolean
) {
    val colors = MaterialTheme.colorScheme
    val isCurrent = GitHubReleaseClient.compareWithCurrent(
        release.version,
        BuildConfig.VERSION_NAME
    ) == ReleaseComparison.CURRENT

    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = release.tagName,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface
                    )
                    if (isCurrent) {
                        Spacer(Modifier.width(6.dp))
                        AboutBadge(
                            text = "当前版本",
                            containerColor = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer
                        )
                    }
                    if (release.isPrerelease) {
                        Spacer(Modifier.width(6.dp))
                        AboutBadge(
                            text = "预发布",
                            containerColor = colors.surfaceVariant,
                            contentColor = colors.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = GitHubReleaseClient.formatPublishedAt(release.publishedAt),
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (expanded) "收起" else "详情",
                fontSize = 11.5.sp,
                color = colors.primary
            )
        }

        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceVariant.copy(alpha = 0.35f))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = GitHubReleaseClient.formatNotes(release.body),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = colors.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onOpenRelease,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text("在 GitHub 查看", fontSize = 12.sp)
                    }
                }
            }
        }

        if (showDivider) {
            HorizontalDivider(
                modifier = Modifier.padding(start = 14.dp),
                color = colors.outlineVariant.copy(alpha = 0.7f),
                thickness = 0.8.dp
            )
        }
    }
}

@Composable
private fun AboutSectionLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 6.dp, bottom = 7.dp),
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun AboutCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(content = content)
    }
}

@Composable
private fun AboutLinkRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    showDivider: Boolean
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    color = colors.onSurfaceVariant
                )
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant.copy(alpha = 0.7f)
        )
    }
    if (showDivider) {
        HorizontalDivider(
            modifier = Modifier.padding(start = 14.dp),
            color = colors.outlineVariant.copy(alpha = 0.7f),
            thickness = 0.8.dp
        )
    }
}

@Composable
private fun AboutBadge(
    text: String,
    containerColor: Color,
    contentColor: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = contentColor
        )
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)

private fun openExternalUrl(context: Context, url: String) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    runCatching {
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "未找到可用的浏览器打开链接", Toast.LENGTH_SHORT).show()
    }
}
