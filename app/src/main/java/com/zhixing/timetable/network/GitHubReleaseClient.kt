package com.zhixing.timetable.network

import com.zhixing.timetable.BuildConfig
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** GitHub Release 条目模型 */
data class GitHubRelease(
    val tagName: String,
    val name: String,
    val version: String,
    val publishedAt: String,
    val body: String,
    val htmlUrl: String,
    val isPrerelease: Boolean = false,
    val apkDownloadUrl: String = "",
    val apkAssetName: String = "",
    val apkSizeBytes: Long = 0L
)

/** 线上 Release 与当前安装版本的比较结果 */
enum class ReleaseComparison {
    NEWER,
    CURRENT,
    OLDER
}

/**
 * GitHub 仓库 Release 客户端与纯解析工具。
 * 复用全局 OkHttp 连接池，仅在用户进入「设置-关于」时按需请求公开接口。
 */
object GitHubReleaseClient {

    const val REPO_OWNER = "fungers"
    const val REPO_NAME = "classdate-android"
    const val REPO_URL = "https://github.com/$REPO_OWNER/$REPO_NAME"
    const val RELEASES_PAGE_URL = "$REPO_URL/releases"
    const val RELEASES_API_URL = "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=10"

    private val PUBLISHED_TIME_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    private val MULTI_BLANK_LINES = Regex("\n{3,}")

    private val client by lazy {
        SharedHttp.client.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /** 拉取仓库最近的 GitHub Releases（已过滤草稿）。 */
    fun fetchReleases(apiUrl: String = RELEASES_API_URL): List<GitHubRelease> {
        val request = Request.Builder()
            .url(apiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "ZhiXingTimetable/${BuildConfig.VERSION_NAME}")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val code = response.code
                val remaining = response.header("X-RateLimit-Remaining")
                when {
                    code == 403 && remaining == "0" ->
                        error("GitHub 接口请求过于频繁，请稍后再试")
                    code == 404 ->
                        error("未找到仓库或暂无公开 Release")
                    else ->
                        error("获取 GitHub Release 失败：HTTP $code")
                }
            }
            val raw = response.body?.string().orEmpty()
            if (raw.isBlank()) return emptyList()
            return parseReleasesJson(raw)
        }
    }

    /** 获取最新正式版 Release 作为应用更新清单（优先用于主更新通道）。 */
    fun fetchLatestUpdate(apiUrl: String = RELEASES_API_URL): UpdateInfo {
        val latest = selectLatestRelease(fetchReleases(apiUrl))
            ?: error("GitHub 仓库暂无可用的 Release 版本")
        if (latest.version.isBlank()) {
            error("最新 GitHub Release 未包含有效版本号")
        }
        if (latest.apkDownloadUrl.isBlank()) {
            error("最新 GitHub Release 未附带可下载的 APK 安装包")
        }
        return UpdateInfo(
            version = latest.version,
            downloadUrl = latest.apkDownloadUrl,
            notes = formatNotes(latest.body),
            source = UpdateSource.GITHUB_RELEASE,
            publishedAt = formatPublishedAt(latest.publishedAt),
            releasePageUrl = latest.htmlUrl
        )
    }

    /** 规范化版本号：去除空白与前导 v/V（如 "v1.2.2" -> "1.2.2"）。 */
    fun normalizeVersion(raw: String): String = raw
        .trim()
        .dropWhile { it == 'v' || it == 'V' }
        .trim()

    /** 逐段比较两个版本号，remote 比 local 新时返回正数。 */
    fun compareVersions(remote: String, local: String): Int {
        val r = parseNumericParts(normalizeVersion(remote))
        val l = parseNumericParts(normalizeVersion(local))
        val size = maxOf(r.size, l.size)
        for (i in 0 until size) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a - b
        }
        return 0
    }

    /** 判断指定 Release 版本相对于当前已安装版本的新旧关系。 */
    fun compareWithCurrent(releaseVersion: String, currentVersion: String): ReleaseComparison {
        val diff = compareVersions(releaseVersion, currentVersion)
        return when {
            diff > 0 -> ReleaseComparison.NEWER
            diff == 0 -> ReleaseComparison.CURRENT
            else -> ReleaseComparison.OLDER
        }
    }

    /** 解析 GitHub Releases 接口返回的 JSON 数组，跳过草稿与无效条目。 */
    fun parseReleasesJson(json: String): List<GitHubRelease> {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) return emptyList()
        val array = JSONArray(trimmed)
        val result = ArrayList<GitHubRelease>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue

            val tagName = obj.optNonNullString("tag_name")
            if (tagName.isBlank()) continue

            val name = obj.optNonNullString("name").ifBlank { tagName }
            val publishedAt = obj.optNonNullString("published_at")
                .ifBlank { obj.optNonNullString("created_at") }
            val body = obj.optNonNullString("body")
            val htmlUrl = obj.optNonNullString("html_url").ifBlank { RELEASES_PAGE_URL }
            val prerelease = obj.optBoolean("prerelease", false)
            val asset = extractApkAsset(obj.optJSONArray("assets"))

            result.add(
                GitHubRelease(
                    tagName = tagName,
                    name = name,
                    version = normalizeVersion(tagName).ifBlank { normalizeVersion(name) },
                    publishedAt = publishedAt,
                    body = body,
                    htmlUrl = htmlUrl,
                    isPrerelease = prerelease,
                    apkDownloadUrl = asset.url,
                    apkAssetName = asset.name,
                    apkSizeBytes = asset.sizeBytes
                )
            )
        }
        return result
    }

    /** 优先选取最新正式版 Release，若全为预发布版则回退到首条。 */
    fun selectLatestRelease(releases: List<GitHubRelease>): GitHubRelease? =
        releases.firstOrNull { !it.isPrerelease } ?: releases.firstOrNull()

    /** 将 ISO-8601 发布时间转换为本地易读格式。 */
    fun formatPublishedAt(isoString: String, zoneId: ZoneId = ZoneId.systemDefault()): String {
        val trimmed = isoString.trim()
        if (trimmed.isEmpty()) return "未知时间"
        return runCatching {
            val instant = Instant.parse(trimmed)
            PUBLISHED_TIME_FORMATTER.format(instant.atZone(zoneId))
        }.getOrElse { trimmed }
    }

    /** 规范化更新说明文本，温和去除常见 Markdown 标记并做空内容兜底。 */
    fun formatNotes(body: String): String {
        val cleaned = body
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lines()
            .joinToString("\n") { rawLine ->
                val trimmedLine = rawLine.trimEnd()
                val withoutHeading = trimmedLine.replace(Regex("^#{1,6}\\s+"), "")
                val normalizedBullet = withoutHeading.replace(Regex("^(\\s*)[-*]\\s+"), "$1• ")
                normalizedBullet
                    .replace("**", "")
                    .replace("`", "")
            }
            .trim()
            .replace(MULTI_BLANK_LINES, "\n\n")
        return cleaned.ifEmpty { "暂无更新说明" }
    }

    private data class ReleaseAssetMatch(
        val name: String = "",
        val url: String = "",
        val sizeBytes: Long = 0L
    )

    private fun extractApkAsset(assets: JSONArray?): ReleaseAssetMatch {
        if (assets == null || assets.length() == 0) return ReleaseAssetMatch()
        var fallbackAnyApk: ReleaseAssetMatch? = null
        var fallbackZip: ReleaseAssetMatch? = null
        for (i in 0 until assets.length()) {
            val item = assets.optJSONObject(i) ?: continue
            val url = item.optNonNullString("browser_download_url")
            if (!url.startsWith("http://") && !url.startsWith("https://")) continue
            val name = item.optNonNullString("name")
            val lower = name.lowercase()
            val size = item.optLong("size", 0L).coerceAtLeast(0L)
            val match = ReleaseAssetMatch(name = name, url = url, sizeBytes = size)
            if (lower.endsWith(".apk")) {
                if (!lower.contains("unsigned") && !lower.contains("debug")) {
                    return match
                }
                if (fallbackAnyApk == null) fallbackAnyApk = match
            } else if (lower.endsWith(".zip") && fallbackZip == null) {
                fallbackZip = match
            }
        }
        return fallbackAnyApk ?: fallbackZip ?: ReleaseAssetMatch()
    }

    private fun parseNumericParts(version: String): List<Int> = version
        .split('.', '-', '_')
        .mapNotNull { part -> part.takeWhile { it.isDigit() }.toIntOrNull() }

    private fun JSONObject.optNonNullString(key: String): String =
        if (!isNull(key)) optString(key, "").trim() else ""
}
