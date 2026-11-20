package com.zhixing.timetable.network

import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** 远程更新清单：版本号 + 安装包地址 +（可选）更新说明 */
data class UpdateInfo(
    val version: String,
    val downloadUrl: String,
    val notes: String
)

/**
 * 读取远程「更新.txt」清单。
 *
 * 文件格式（教务/OSS 静态文件）：
 * ```
 * <1.0.1>
 * https://xxx/智行课程表-v1.0.1.zip?签名参数
 * 这里是可选的更新说明
 * ```
 */
object UpdateChecker {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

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

            return UpdateInfo(version = version, downloadUrl = urlLine, notes = notes)
        }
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
     * OSS 的签名地址一旦改参数会签名失效，所以带签名参数时保持原样。
     */
    fun bypassCache(url: String): String {
        if (url.contains("OSSAccessKeyId=", ignoreCase = true) ||
            url.contains("Signature=", ignoreCase = true)
        ) return url
        val sep = if (url.contains('?')) '&' else '?'
        return url + sep + "t=" + System.currentTimeMillis()
    }

    private fun parse(version: String): List<Int> = version
        .split('.', '-', '_')
        .mapNotNull { part -> part.takeWhile { it.isDigit() }.toIntOrNull() }
}
