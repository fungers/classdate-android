package com.zhixing.timetable

import com.zhixing.timetable.util.WeekUtils
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * 周次解析与周数计算测试。
 */
class WeekUtilsTest {

    @Test
    fun `解析连续周次`() {
        assertEquals((1..16).toList(), WeekUtils.parseWeeks("1-16周"))
    }

    @Test
    fun `解析单周`() {
        assertEquals(listOf(8), WeekUtils.parseWeeks("第8周"))
    }

    @Test
    fun `解析不连续周次`() {
        assertEquals((1..5).toList() + (7..16).toList(), WeekUtils.parseWeeks("1-5周,7-16周"))
    }

    @Test
    fun `解析单周周次`() {
        assertEquals(listOf(1, 3), WeekUtils.parseWeeks("1-3周(单)"))
    }

    @Test
    fun `解析双周周次`() {
        assertEquals(listOf(4, 6), WeekUtils.parseWeeks("4-6周(双)"))
    }

    @Test
    fun `解析单双周混合`() {
        // 来自真实课表：民族体育
        assertEquals(
            listOf(1, 3, 4, 5, 6) + (8..18).toList(),
            WeekUtils.parseWeeks("1-3周(单),4-6周,8-18周")
        )
    }

    @Test
    fun `解析零散周次`() {
        assertEquals(listOf(1, 18), WeekUtils.parseWeeks("1周,18周"))
    }

    @Test
    fun `计算当前周数`() {
        val start = LocalDate.of(2026, 8, 31) // 第一周周一
        assertEquals(1, WeekUtils.weekOf(start, LocalDate.of(2026, 8, 31)))
        assertEquals(2, WeekUtils.weekOf(start, LocalDate.of(2026, 9, 7)))
        assertEquals(12, WeekUtils.weekOf(start, LocalDate.of(2026, 11, 16)))
    }

    @Test
    fun `估算开学日期为周一`() {
        val start = WeekUtils.estimateSemesterStart("2026-2027 第1学期")
        assertEquals(java.time.DayOfWeek.MONDAY, start.dayOfWeek)
        assertEquals(2026, start.year)
    }
}
