package com.zhixing.timetable

import com.zhixing.timetable.network.GradeParser
import com.zhixing.timetable.network.JwglException
import org.junit.Assert.*
import org.junit.Test

class GradeParserTest {
    @Test fun parsesServerPaginationAndNumericOrTextScores() {
        val page = GradeParser.parse("""{"totalCount":120,"items":[
            {"kcmc":"测试课程","cj":59,"xf":"2.0","jd":"0","xnm":"2025","xqm":"12"},
            {"kcmc":"体育","cj":"优秀","xf":1,"jd":"4.5","xnm":"2026","xqm":"3"}
        ]}""")
        assertEquals(120, page.total)
        assertEquals("59", page.items[0].score)
        assertTrue(page.items[0].failed)
        assertEquals("2025-2026", page.items[0].yearLabel)
        assertEquals("第二学期", page.items[0].termLabel)
        assertFalse(page.items[1].failed)
    }

    @Test fun keepsRetakeRecordsAndHandlesUnpublishedAndNullFields() {
        val page = GradeParser.parse("""{"totalCount":3,"items":[
            {"kcmc":"数学","cj":"不及格","ksxz":"正常考试"},
            {"kcmc":"数学","cj":"及格","ksxz":"补考"},
            {"kcmc":"英语","cj":null,"xf":null,"jd":null}
        ]}""")
        assertEquals(3, page.items.size)
        assertTrue(page.items[0].failed)
        assertFalse(page.items[1].failed)
        assertEquals("补考", page.items[1].exam)
        assertEquals("未公布", page.items[2].score)
        assertEquals("", page.items[2].gradePoint)
    }

    @Test fun emptyPublishedGradesAreValid() {
        assertTrue(GradeParser.parse("""{"totalCount":0,"items":[]}""").items.isEmpty())
    }

    @Test(expected = JwglException::class)
    fun errorResponseIsNotAnEmptyGradeList() {
        GradeParser.parse("""{"message":"请重新登录"}""")
    }
}
