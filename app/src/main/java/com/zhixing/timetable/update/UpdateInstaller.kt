package com.zhixing.timetable.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.zhixing.timetable.network.UpdateChecker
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
 *
 * 下载完会核对包里的 versionName 是否就是清单上的版本，
 * 避免命中旧缓存时把老包反复装回去（装了还是旧版本 → 又提示更新）。
 */
object UpdateInstaller {

    private const val FILE_PROVIDER_SUFFIX = ".fileprovider"

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /**
     * 下载更新包并转成可安装的 APK。
     * @param expectedVersion 清单上的版本号，用于校验下载到的是不是这个包
     */
    suspend fun download(
        context: Context,
        url: String,
        expectedVersion: String,
        onProgress: (Int) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "update").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }

        val packageFile = File(dir, "update_package.zip")
        val request = Request.Builder()
            .url(UpdateChecker.bypassCache(url))
            .header("User-Agent", "ZhiXingTimetable")
            .header("Cache-Control", "no-cache")
            .header("Pragma", "no-cache")
            .build()

        val expectedLength: Long
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("下载失败：HTTP ${response.code}")
            val body = response.body ?: error("下载失败：响应为空")
            val total = body.contentLength()
            expectedLength = total
            var read = 0L
            body.byteStream().use { input ->
                packageFile.outputStream().use { output ->
                    val buffer = ByteArray(8 * 1024)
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
            if (expectedLength > 0 && packageFile.length() != expectedLength) {
                packageFile.delete()
                error("下载不完整（${packageFile.length()}/$expectedLength 字节），请重试")
            }
        }

        if (packageFile.length() <= 0L) error("下载失败：文件为空")

        val apkFile = convertToApk(packageFile, expectedVersion)
        verifyVersion(context, apkFile, expectedVersion)
        apkFile
    }

    /** zip 转 apk：本身就是 APK 时改名，真 ZIP 则解出里面的 .apk */
    private fun convertToApk(packageFile: File, expectedVersion: String): File {
        val safeVersion = expectedVersion.replace(Regex("[^0-9A-Za-z._-]"), "_")
        val apkFile = File(packageFile.parentFile, "update-v$safeVersion.apk")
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

    /** 校验包内版本：必须和清单一致，并且比当前安装的版本新 */
    private fun verifyVersion(context: Context, apkFile: File, expectedVersion: String) {
        val archive = archiveInfo(context, apkFile)
            ?: error("安装包解析失败，文件可能已损坏，请重试")

        val actualName = archive.versionName?.removePrefix("v")?.trim().orEmpty()
        if (actualName.isNotEmpty() &&
            UpdateChecker.compareVersion(actualName, expectedVersion.removePrefix("v")) != 0
        ) {
            apkFile.delete()
            error("下载到的安装包是 v$actualName，不是清单上的 v$expectedVersion，可能取到了缓存旧包，请重新点击更新")
        }

        val current = currentVersionCode(context)
        if (archive.versionCode <= current) {
            apkFile.delete()
            error("安装包版本 (versionCode ${archive.versionCode}) 不比当前版本（$current）新，已停止安装")
        }
    }

    @Suppress("DEPRECATION")
    private fun archiveInfo(context: Context, apkFile: File): android.content.pm.PackageInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, 0)
        }

    @Suppress("DEPRECATION")
    private fun currentVersionCode(context: Context): Long {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
    }

    /**
     * 检查「安装未知应用」权限；没有就顺手跳到授权页并返回 false。
     * 下载前先调一次，免得下完 70MB 才发现没权限、还得回来重下。
     */
    fun ensureInstallPermission(context: Context): Boolean {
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
        return true
    }

    /**
     * 拉起系统安装界面。
     * 返回 false 表示没有「安装未知来源应用」权限，已跳到系统设置页。
     */
    fun install(context: Context, apkFile: File): Boolean {
        if (!ensureInstallPermission(context)) return false

        val uri = FileProvider.getUriForFile(
            context,
            context.packageName + FILE_PROVIDER_SUFFIX,
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            // 国产 ROM 只认 ClipData 里的授权，缺了会读不到文件而安装失败
            clipData = ClipData.newRawUri(apkFile.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return true
    }
}
