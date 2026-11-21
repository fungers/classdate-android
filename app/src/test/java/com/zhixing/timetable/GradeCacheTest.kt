package com.zhixing.timetable

import com.zhixing.timetable.data.GradeCache
import com.zhixing.timetable.network.GradeItem
import com.zhixing.timetable.network.GradeLevel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GradeCacheTest {
    @get:Rule val directory = TemporaryFolder()
    private fun grade(score: String) = GradeItem("测试课程", score, "2", "3", "2025", "12", "必修", "补考")

    @Test fun survivesNewInstanceAndKeepsAccountsIsolated() {
        val cache = GradeCache(directory.root)
        cache.save("account-a", listOf(grade("优秀")), 123L)
        cache.save("account-b", listOf(grade("不及格")), 456L)
        val reopened = GradeCache(directory.root)
        assertEquals(listOf(grade("优秀")), reopened.load("account-a")!!.items)
        assertEquals(123L, reopened.load("account-a")!!.savedAtMillis)
        assertEquals("不及格", reopened.load("account-b")!!.items.first().score)
        assertNull(reopened.load("unknown"))
    }

    @Test fun emptyGradesAreCachedAndNewQueryReplacesOldSnapshot() {
        val cache = GradeCache(directory.root)
        cache.save("account-a", listOf(grade("59")), 123L)
        cache.save("account-a", emptyList(), 456L)
        assertNotNull(cache.load("account-a"))
        assertTrue(cache.load("account-a")!!.items.isEmpty())
        assertEquals(456L, cache.load("account-a")!!.savedAtMillis)
    }

    @Test fun damagedSnapshotDoesNotBecomeValidEmptyGrades() {
        val cache = GradeCache(directory.root)
        cache.save("account-a", listOf(grade("优秀")), 123L)
        directory.root.listFiles()!!.single().writeText("broken")
        assertNull(cache.load("account-a"))
    }

    @Test fun removingAccountDoesNotRemoveOtherAccountGrades() {
        val cache = GradeCache(directory.root)
        cache.save("a", listOf(grade("80")), 123L)
        cache.save("b", listOf(grade("90")), 456L)
        cache.remove("a")
        assertNull(cache.load("a"))
        assertNotNull(cache.load("b"))
    }

    @Test fun scoreCategoriesMatchNumericBoundariesAndTextLabels() {
        listOf("90", "优秀", "优").forEach { assertEquals(GradeLevel.EXCELLENT, grade(it).level) }
        listOf("80", "89.9", "良好", "良").forEach { assertEquals(GradeLevel.GOOD, grade(it).level) }
        listOf("60", "79.9", "及格", "合格").forEach { assertEquals(GradeLevel.PASS, grade(it).level) }
        listOf("0", "59.9", "不及格", "不合格").forEach { assertEquals(GradeLevel.FAIL, grade(it).level) }
        assertEquals(GradeLevel.NEUTRAL, grade("未公布").level)
        assertEquals(GradeLevel.NEUTRAL, grade("免修").level)
    }
}
