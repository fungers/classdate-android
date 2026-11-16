package com.zhixing.timetable.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

/**
 * 更新包下载与安装。
 *
 * 远端给的是 `.zip` 文件：
 * - 大多数情况下它就是「改了后缀的 APK」（zip 里有 AndroidManifest.xml），改名为 .apk 即可安装；
 * - 如果里面真的套了一个 .apk，则解压后安装该文件。
 */
object UpdateInstaller {

    private const val FILE_PROVIDER_SUFFIX = ".fileprovider"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** 下载更新包并转成可安装的 APK，返回 APK 文件 */
    suspend fun download(
        context: Context,
        url: String,
        onProgress: (Int) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "update").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }

        val packageFile = File(dir, "update_package.zip")
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "ZhiXingTimetable")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("下载失败：HTTP ${response.code}")
            val body = response.body ?: error("下载失败：响应为空")
            val total = body.contentLength()

            body.byteStream().use { input ->
                packageFile.outputStream().use { output ->
                    val buffer = ByteArray(8 * 1024)
                    var read = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count <= 0) break
                        output.write(buffer, 0, count)
                        read += count
                        if (total > 0) {
                            onProgress(((read * 100) / total).toInt().coerceIn(0, 100))
                        }
                    }
                }
            }
        }

        if (packageFile.length() <= 0L) error("下载失败：文件为空")
        convertToApk(packageFile)
    }

    /** zip 转 apk：本身就是 APK 时改名，真 ZIP 则解出里面的 .apk */
    private fun convertToApk(packageFile: File): File {
        val apkFile = File(packageFile.parentFile, "update.apk")
        if (apkFile.exists()) apkFile.delete()

        ZipFile(packageFile).use { zip ->
            val entries = zip.entries().toList()
            if (entries.isEmpty()) error("更新包为空")

            val isApk = entries.any { it.name == "AndroidManifest.xml" }
            if (isApk) {
                if (!packageFile.renameTo(apkFile)) {
                    packageFile.copyTo(apkFile, overwrite = true)
                    packageFile.delete()
                }
                return apkFile
            }

            val innerApk = entries.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                ?: error("更新包里没有找到 APK")
            zip.getInputStream(innerApk).use { input ->
                apkFile.outputStream().use { output -> input.copyTo(output) }
            }
        }
        packageFile.delete()
        return apkFile
    }

    /**
     * 拉起系统安装界面。
     * 返回 false 表示没有「安装未知来源应用」权限，已跳到系统设置页。
     */
    fun install(context: Context, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return false
        }

        val uri = FileProvider.getUriForFile(
            context,
            context.packageName + FILE_PROVIDER_SUFFIX,
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }
}
