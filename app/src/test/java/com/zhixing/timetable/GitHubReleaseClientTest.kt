package com.zhixing.timetable

import com.zhixing.timetable.network.GitHubRelease
import com.zhixing.timetable.network.GitHubReleaseClient
import com.zhixing.timetable.network.ReleaseComparison
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** 验证 GitHub Release 版本比较、JSON 解析与展示格式化逻辑。 */
class GitHubReleaseClientTest {

    @Test
    fun normalizeVersionStripsWhitespaceAndVPrefix() {
        assertEquals("1.2.2", GitHubReleaseClient.normalizeVersion("v1.2.2"))
        assertEquals("1.2.2", GitHubReleaseClient.normalizeVersion(" V1.2.2 "))
        assertEquals("1.2.2", GitHubReleaseClient.normalizeVersion("1.2.2"))
        assertEquals("", GitHubReleaseClient.normalizeVersion("  "))
    }

    @Test
    fun compareVersionsAndCompareWithCurrentHandlePrefixesAndMultiDigitSegments() {
        assertTrue(GitHubReleaseClient.compareVersions("v1.2.2", "1.2.1") > 0)
        assertTrue(GitHubReleaseClient.compareVersions("v1.2.10", "v1.2.2") > 0)
        assertTrue(GitHubReleaseClient.compareVersions("v1.3", "1.2.9") > 0)
        assertEquals(0, GitHubReleaseClient.compareVersions("v1.2.0", "1.2"))
        assertTrue(GitHubReleaseClient.compareVersions("v1.2.0", "1.2.1") < 0)

        assertEquals(
            ReleaseComparison.NEWER,
            GitHubReleaseClient.compareWithCurrent("v1.2.2", "1.2.1")
        )
        assertEquals(
            ReleaseComparison.CURRENT,
            GitHubReleaseClient.compareWithCurrent("v1.2.2", "1.2.2")
        )
        assertEquals(
            ReleaseComparison.OLDER,
            GitHubReleaseClient.compareWithCurrent("v1.2.1", "1.2.2")
        )
    }

    @Test
    fun parseReleasesJsonSkipsDraftsAndHandlesNullFieldsSafely() {
        val raw = """
            [
              {
                "tag_name": "v1.2.3-draft",
                "name": "草稿版本",
                "draft": true,
                "prerelease": false,
                "published_at": "2026-12-04T08:00:00Z",
                "body": "不应出现",
                "html_url": "https://github.com/fungers/classdate-android/releases/tag/v1.2.3-draft"
              },
              {
                "tag_name": "",
                "name": "无 tag",
                "draft": false
              },
              {
                "tag_name": "v1.2.2",
                "name": null,
                "draft": false,
                "prerelease": false,
                "published_at": null,
                "created_at": "2026-12-04T08:30:00Z",
                "body": null,
                "html_url": null
              },
              {
                "tag_name": "v1.2.1",
                "name": "Release 1.2.1",
                "draft": false,
                "prerelease": false,
                "published_at": "2026-12-03T09:00:00Z",
                "body": "修复双流体云残留",
                "html_url": "https://github.com/fungers/classdate-android/releases/tag/v1.2.1"
              }
            ]
        """.trimIndent()

        val parsed = GitHubReleaseClient.parseReleasesJson(raw)
        assertEquals(2, parsed.size)

        val first = parsed[0]
        assertEquals("v1.2.2", first.tagName)
        assertEquals("v1.2.2", first.name)
        assertEquals("1.2.2", first.version)
        assertEquals("2026-12-04T08:30:00Z", first.publishedAt)
        assertEquals("", first.body)
        assertEquals(GitHubReleaseClient.RELEASES_PAGE_URL, first.htmlUrl)

        val second = parsed[1]
        assertEquals("v1.2.1", second.tagName)
        assertEquals("Release 1.2.1", second.name)
        assertEquals("修复双流体云残留", second.body)
        assertEquals(
            "https://github.com/fungers/classdate-android/releases/tag/v1.2.1",
            second.htmlUrl
        )
    }

    @Test
    fun selectLatestReleasePrefersStableThenFallsBackToPrerelease() {
        val pre = GitHubRelease(
            tagName = "v1.3.0-beta1",
            name = "Beta",
            version = "1.3.0",
            publishedAt = "2026-12-04T08:00:00Z",
            body = "",
            htmlUrl = GitHubReleaseClient.RELEASES_PAGE_URL,
            isPrerelease = true
        )
        val stable = GitHubRelease(
            tagName = "v1.2.2",
            name = "1.2.2",
            version = "1.2.2",
            publishedAt = "2026-12-04T07:00:00Z",
            body = "",
            htmlUrl = GitHubReleaseClient.RELEASES_PAGE_URL,
            isPrerelease = false
        )

        assertEquals(stable, GitHubReleaseClient.selectLatestRelease(listOf(pre, stable)))
        assertEquals(pre, GitHubReleaseClient.selectLatestRelease(listOf(pre)))
        assertNull(GitHubReleaseClient.selectLatestRelease(emptyList()))
    }

    @Test
    fun formatPublishedAtAndNotesHandleEdgeCases() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        assertEquals(
            "2026-12-04 16:30",
            GitHubReleaseClient.formatPublishedAt("2026-12-04T08:30:00Z", shanghai)
        )
        assertEquals("未知时间", GitHubReleaseClient.formatPublishedAt("   ", shanghai))
        assertEquals("2026-12-04", GitHubReleaseClient.formatPublishedAt("2026-12-04", shanghai))

        assertEquals("暂无更新说明", GitHubReleaseClient.formatNotes("   \r\n  "))
        assertEquals(
            "第一行\n\n第二行",
            GitHubReleaseClient.formatNotes("  第一行\r\n\r\n\r\n\r\n第二行  ")
        )
    }
}
