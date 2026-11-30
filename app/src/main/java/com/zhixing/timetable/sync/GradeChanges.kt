package com.zhixing.timetable.sync

import com.zhixing.timetable.network.GradeItem

/** 首次查询建立基线；只提醒已发布成绩的新增或修改，不把未出分、消失记录当作更新。 */
object GradeChanges {
    private fun key(item: GradeItem) = listOf(item.year, item.term,
        item.courseId.ifBlank { item.name.trim() }, item.exam)

    fun detect(previous: List<GradeItem>?, current: List<GradeItem>): List<GradeItem> {
        if (previous == null) return emptyList()
        val old = previous.associateBy(::key)
        return current.filter { item ->
            val before = old[key(item)]
            !item.unpublished && (before == null || before.unpublished ||
                before.score.trim() != item.score.trim() || before.credits != item.credits ||
                before.gradePoint != item.gradePoint)
        }.distinctBy(::key)
    }
}
