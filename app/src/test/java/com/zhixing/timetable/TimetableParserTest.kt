package com.zhixing.timetable

import com.zhixing.timetable.network.TimetableParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 用真实教务返回的 JSON（app/src/test/resources/kb_sample.json）验证课表解析。
 */
class TimetableParserTest {

    private fun sampleJson(): String {
        val stream = javaClass.classLoader!!.getResourceAsStream("kb_sample.json")
            ?: error("找不到 kb_sample.json")
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    @Test
    fun `解析真实课表 JSON`() {
        val result = TimetableParser.parseJson(sampleJson())

        // 学生信息
        assertEquals("冯仁海", result.studentName)
        assertEquals("25059040122", result.studentNo)
        assertEquals("25中本信管1班", result.className)
        assertEquals("2026-2027 第1学期", result.semesterName)

        // 课程数量：教务返回 21 条，全部有效
        assertEquals(21, result.courses.size)

        // 周一 1-3 节 大学英语Ⅲ
        val english = result.courses.first {
            it.name == "大学英语Ⅲ" && it.dayOfWeek == 1 && it.startSection == 1
        }
        assertEquals(3, english.endSection)
        assertEquals("张宏明", english.teacher)
        assertEquals("(罗文)2教105", english.room)
        assertEquals("第8周", english.weeksRaw)
    }

    @Test
    fun `解析星期与节次边界`() {
        val result = TimetableParser.parseJson(sampleJson())
        result.courses.forEach { course ->
            assertTrue("星期越界：${course.name}", course.dayOfWeek in 1..7)
            assertTrue("节次越界：${course.name}", course.startSection in 1..12)
            assertTrue("节次越界：${course.name}", course.endSection in 1..12)
            assertTrue("节次顺序错误：${course.name}", course.endSection >= course.startSection)
            assertTrue("周次为空：${course.name}", course.weeksRaw.isNotBlank())
        }
    }
}
