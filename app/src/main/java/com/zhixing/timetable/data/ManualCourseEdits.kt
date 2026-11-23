package com.zhixing.timetable.data

/** 只编辑同一账号的手动记录，保持记录身份及来源元数据。 */
internal object ManualCourseEdits {
    fun apply(original: CourseEntity, edited: CourseEntity): CourseEntity? {
        if (!original.isLocal || !edited.isLocal || original.id <= 0L ||
            original.id != edited.id || original.ownerId.isBlank() ||
            original.ownerId != edited.ownerId) return null
        return edited.copy(id = original.id, ownerId = original.ownerId,
            campus = original.campus, isLocal = true)
    }
}
