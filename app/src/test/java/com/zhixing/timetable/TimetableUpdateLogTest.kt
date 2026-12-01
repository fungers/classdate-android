package com.zhixing.timetable

import com.zhixing.timetable.sync.TimetableChanges
import com.zhixing.timetable.sync.TimetableUpdateItem
import com.zhixing.timetable.sync.TimetableUpdateLog
import com.zhixing.timetable.sync.TimetableUpdateRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimetableUpdateLogTest {

    private fun lesson(
        name: String,
        week: Int = 5,
        day: Int = 1,
        start: Int = 1,
        end: Int = 2,
        room: String = "2教105"
    ) = TimetableChanges.Lesson(name, "张老师", week, day, start, end, room, "")

    private fun moved(name: String = "大学英语Ⅲ") = TimetableChanges.Change(
        TimetableChanges.Kind.MOVED,
        lesson(name),
        lesson(name, day = 2, start = 3, end = 4)
    )

    private fun roomChange(name: String = "高等数学") = TimetableChanges.Change(
        TimetableChanges.Kind.ROOM,
        lesson(name, day = 3),
        lesson(name, day = 3, room = "2教201")
    )

    private fun removed(name: String = "体育") = TimetableChanges.Change(
        TimetableChanges.Kind.REMOVED,
        lesson(name, day = 4, start = 3, end = 4),
        null
    )

    private fun added(name: String = "选修课") = TimetableChanges.Change(
        TimetableChanges.Kind.ADDED,
        null,
        lesson(name, day = 5)
    )

    @Test
    fun `没有变更时不生成记录`() {
        assertNull(TimetableUpdateLog.makeRecord(1000L, "2026-2027 第1学期", emptyList()))
    }

    @Test
    fun `一次同步里的多条变更全部保留`() {
        val record = TimetableUpdateLog.makeRecord(
            at = 1000L,
            semester = " 2026-2027 第1学期 ",
            changes = listOf(moved(), roomChange(), removed(), added())
        )!!

        assertEquals(4, record.items.size)
        assertEquals("2026-2027 第1学期", record.semester)
        assertEquals(listOf("MOVED", "ROOM", "REMOVED", "ADDED"), record.items.map { it.kind })
        assertTrue(record.items[0].text.startsWith("调课"))
        assertTrue(record.items[1].text.startsWith("教室变更"))
        assertTrue(record.items[2].text.startsWith("停课或移除"))
        assertTrue(record.items[3].text.startsWith("新增课次"))
    }

    @Test
    fun `单次记录最多保留上限条数`() {
        val changes = (0 until TimetableUpdateLog.MAX_ITEMS_PER_RECORD + 5).map { moved("课程$it") }
        val record = TimetableUpdateLog.makeRecord(1000L, "", changes)!!
        assertEquals(TimetableUpdateLog.MAX_ITEMS_PER_RECORD, record.items.size)
    }

    @Test
    fun `新记录在前且只保留最近若干次`() {
        var records = emptyList<TimetableUpdateRecord>()
        repeat(TimetableUpdateLog.MAX_RECORDS + 5) { index ->
            records = TimetableUpdateLog.append(
                records,
                TimetableUpdateRecord(
                    at = 1000L + index,
                    semester = "",
                    items = listOf(TimetableUpdateItem("MOVED", "第${index}条"))
                )
            )
        }

        assertEquals(TimetableUpdateLog.MAX_RECORDS, records.size)
        assertEquals(1000L + TimetableUpdateLog.MAX_RECORDS + 4, records.first().at)
        assertEquals(1000L + 5, records.last().at)
    }

    @Test
    fun `编码解码保持内容不变`() {
        val records = listOf(
            TimetableUpdateRecord(
                at = 2000L,
                semester = "2026-2027 第2学期",
                items = listOf(
                    TimetableUpdateItem("MOVED", "调课 · 大学英语Ⅲ：第5周周一 1—2节 → 第5周周二 3—4节，2教105"),
                    TimetableUpdateItem("ADDED", "新增课次 · 选修课：第6周周五 1—2节，2教201")
                )
            ),
            TimetableUpdateRecord(
                at = 1000L,
                semester = "",
                items = listOf(TimetableUpdateItem("REMOVED", "停课或移除 · 体育：第6周周四 3—4节，操场"))
            )
        )

        val decoded = TimetableUpdateLog.decode(TimetableUpdateLog.encode(records))
        assertEquals(records, decoded)
    }

    @Test
    fun `解码按时间倒序并忽略坏数据`() {
        val raw = """
            [
              {"at":1000,"semester":"","items":[{"kind":"MOVED","text":"旧的"}]},
              {"at":2000,"semester":"","items":[{"kind":"MOVED","text":"新的"}]},
              {"at":0,"semester":"","items":[{"kind":"MOVED","text":"无效"}]},
              {"at":3000,"semester":"","items":[]}
            ]
        """.trimIndent()

        val decoded = TimetableUpdateLog.decode(raw)
        assertEquals(2, decoded.size)
        assertEquals(2000L, decoded.first().at)
        assertEquals("新的", decoded.first().items.single().text)
        assertTrue(TimetableUpdateLog.decode(null).isEmpty())
        assertTrue(TimetableUpdateLog.decode("not json").isEmpty())
    }
}
