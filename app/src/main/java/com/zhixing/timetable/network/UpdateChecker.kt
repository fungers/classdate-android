package com.zhixing.timetable.network

import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** 更新来源通道 */
enum class UpdateSource(val label: String) {
    GITHUB_RELEASE("GitHub Release"),
    OSS_BACKUP("备用更新源 (OSS)")
}

/** 远程更新清单：版本号 + 安装包地址 +（可选）更新说明 + 来源通道 */
data class UpdateInfo(
    val version: String,
    val downloadUrl: String,
    val notes: String,
    val source: UpdateSource = UpdateSource.OSS_BACKUP,
    val publishedAt: String = "",
    val releasePageUrl: String = "",
    val fallbackReason: String? = null
)

/**
 * 远程更新检查器。
 * - 主通道：拉取 GitHub Releases 最新正式版及 APK 产物；
 * - 备用通道：保留原有 OSS「更新.txt」静态清单，当 GitHub 不可达或暂无 APK 时自动回退。
 */
object UpdateChecker {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** 主备双通道检查更新：先请求 GitHub Releases，失败则回退到 OSS 备用地址。 */
    fun fetchWithFallback(
        manifestUrl: String,
        primaryFetcher: () -> UpdateInfo = { GitHubReleaseClient.fetchLatestUpdate() },
        backupFetcher: (String) -> UpdateInfo = { url -> fetch(url) }
    ): UpdateInfo {
        val primaryError = try {
            return primaryFetcher()
        } catch (e: Exception) {
            e
        }

        if (manifestUrl.isBlank()) {
            throw primaryError
        }

        val reason = primaryError.message?.takeIf { it.isNotBlank() } ?: "GitHub 主通道暂时不可用"
        return try {
            val backup = backupFetcher(manifestUrl)
            backup.copy(
                source = UpdateSource.OSS_BACKUP,
                fallbackReason = reason
            )
        } catch (backupError: Exception) {
            val backupMsg = backupError.message?.takeIf { it.isNotBlank() } ?: "网络异常"
            error("主通道与备用源均获取失败（GitHub：$reason；备用 OSS：$backupMsg）")
        }
    }

    /** 拉取并解析备用 OSS「更新.txt」清单。 */
    fun fetch(manifestUrl: String): UpdateInfo {
        val request = Request.Builder()
            .url(bypassCache(manifestUrl))
            .header("User-Agent", "ZhiXingTimetable")
            .header("Cache-Control", "no-cache")
            .header("Pragma", "no-cache")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("检查更新失败：HTTP ${response.code}")
            val body = response.body?.string().orEmpty()
            return parseManifest(body)
        }
    }

    /** 解析 OSS「更新.txt」文本格式。 */
    fun parseManifest(body: String): UpdateInfo {
        val lines = body.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) error("更新清单为空")

        val version = lines.first()
            .removeSurrounding("<", ">")
            .trim()
        if (version.isBlank()) error("更新清单里没有版本号")

        val urlLine = lines.firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
            ?: error("更新清单里没有安装包地址")

        val notes = lines
            .filter { it != lines.first() && it != urlLine }
            .joinToString("\n")

        return UpdateInfo(
            version = version,
            downloadUrl = urlLine,
            notes = notes,
            source = UpdateSource.OSS_BACKUP
        )
    }

    /** 比较版本号，remote 比 local 新时返回正数 */
    fun compareVersion(remote: String, local: String): Int {
        val r = parse(remote)
        val l = parse(local)
        val size = maxOf(r.size, l.size)
        for (i in 0 until size) {
            val a = r.getOrElse(i) { 0 }
            val b = l.getOrElse(i) { 0 }
            if (a != b) return a - b
        }
        return 0
    }

    fun isNewer(remote: String, local: String): Boolean = compareVersion(remote, local) > 0

    /**
     * 给地址加时间戳，绕过运营商/中间层的旧文件缓存。
     * OSS 的签名地址和 GitHub Release 产物直链不做参数改写，避免签名失效或跳转异常。
     */
    fun bypassCache(url: String): String {
        val lower = url.lowercase()
        if (lower.contains("ossaccesskeyid=") ||
            lower.contains("signature=") ||
            lower.contains("/releases/download/") ||
            lower.contains("objects.githubusercontent.com") ||
            lower.contains("release-assets.githubusercontent.com")
        ) return url
        val sep = if (url.contains('?')) '&' else '?'
        return url + sep + "t=" + System.currentTimeMillis()
    }

    private fun parse(version: String): List<Int> = version
        .split('.', '-', '_')
        .mapNotNull { part -> part.takeWhile { it.isDigit() }.toIntOrNull() }
}
