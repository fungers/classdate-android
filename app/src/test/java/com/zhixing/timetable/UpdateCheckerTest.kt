package com.zhixing.timetable

import com.zhixing.timetable.network.UpdateChecker
import com.zhixing.timetable.network.UpdateInfo
import com.zhixing.timetable.network.UpdateSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 验证远程更新主备切换（GitHub Releases 主通道 + OSS 备用源）及清单解析。 */
class UpdateCheckerTest {

    @Test
    fun parseManifestParsesVersionUrlAndNotesAsOssBackup() {
        val manifest = """
            <1.2.4>
            https://fhss.oss-cn-guangzhou.aliyuncs.com/frh/apk/zhixing.apk
            修复若干问题
            优化更新日志展示
        """.trimIndent()

        val info = UpdateChecker.parseManifest(manifest)
        assertEquals("1.2.4", info.version)
        assertEquals("https://fhss.oss-cn-guangzhou.aliyuncs.com/frh/apk/zhixing.apk", info.downloadUrl)
        assertEquals("修复若干问题\n优化更新日志展示", info.notes)
        assertEquals(UpdateSource.OSS_BACKUP, info.source)
    }

    @Test
    fun fetchWithFallbackPrefersGitHubPrimaryWhenAvailable() {
        var backupCalled = false
        val primary = UpdateInfo(
            version = "1.2.4",
            downloadUrl = "https://github.com/fungers/classdate-android/releases/download/v1.2.4/zhixing-timetable-v1.2.4.apk",
            notes = "云构建发版",
            source = UpdateSource.GITHUB_RELEASE,
            publishedAt = "2026-12-09 01:00"
        )

        val actual = UpdateChecker.fetchWithFallback(
            manifestUrl = "https://fhss.oss-cn-guangzhou.aliyuncs.com/frh/apk/update.txt",
            primaryFetcher = { primary },
            backupFetcher = {
                backupCalled = true
                error("should not be called")
            }
        )

        assertEquals(false, backupCalled)
        assertEquals(UpdateSource.GITHUB_RELEASE, actual.source)
        assertEquals("1.2.4", actual.version)
        assertNull(actual.fallbackReason)
    }

    @Test
    fun fetchWithFallbackFallsBackToOssWhenGitHubFails() {
        val actual = UpdateChecker.fetchWithFallback(
            manifestUrl = "https://fhss.oss-cn-guangzhou.aliyuncs.com/frh/apk/update.txt",
            primaryFetcher = { error("HTTP 403 rate limit") },
            backupFetcher = { url ->
                assertTrue(url.contains("aliyuncs.com"))
                UpdateInfo(
                    version = "1.2.3",
                    downloadUrl = "https://fhss.oss-cn-guangzhou.aliyuncs.com/frh/apk/v1.2.3.apk",
                    notes = "备用更新说明"
                )
            }
        )

        assertEquals(UpdateSource.OSS_BACKUP, actual.source)
        assertEquals("1.2.3", actual.version)
        assertEquals("HTTP 403 rate limit", actual.fallbackReason)
    }

    @Test
    fun fetchWithFallbackReportsBothErrorsWhenAllSourcesFail() {
        val error = runCatching {
            UpdateChecker.fetchWithFallback(
                manifestUrl = "https://fhss.oss-cn-guangzhou.aliyuncs.com/frh/apk/update.txt",
                primaryFetcher = { error("GitHub timeout") },
                backupFetcher = { error("OSS 404") }
            )
        }.exceptionOrNull()

        assertTrue(error != null)
        val msg = error!!.message.orEmpty()
        assertTrue(msg.contains("GitHub timeout"))
        assertTrue(msg.contains("OSS 404"))
    }

    @Test
    fun bypassCacheKeepsSignedOssAndGitHubReleaseUrlsIntact() {
        val signedOss = "https://fhss.oss-cn-guangzhou.aliyuncs.com/a.apk?OSSAccessKeyId=123&Signature=abc"
        val ghRelease = "https://github.com/fungers/classdate-android/releases/download/v1.2.3/app.apk"
        val ghObjects = "https://objects.githubusercontent.com/github-production-release-asset/123"
        val plainManifest = "https://fhss.oss-cn-guangzhou.aliyuncs.com/frh/apk/update.txt"

        assertEquals(signedOss, UpdateChecker.bypassCache(signedOss))
        assertEquals(ghRelease, UpdateChecker.bypassCache(ghRelease))
        assertEquals(ghObjects, UpdateChecker.bypassCache(ghObjects))
        assertTrue(UpdateChecker.bypassCache(plainManifest).startsWith("$plainManifest?t="))
    }
}
