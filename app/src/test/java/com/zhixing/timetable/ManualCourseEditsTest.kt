package com.zhixing.timetable

import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.data.ManualCourseEdits
import org.junit.Assert.*
import org.junit.Test

class ManualCourseEditsTest {
    private val original = CourseEntity(id=12, ownerId="owner-a", name="数学", teacher="老师",
        room="1教", campus="原校区", dayOfWeek=1, startSection=1, endSection=2,
        weeksRaw="1-16周", weeks="1,2,3", colorKey="数学|老师", isLocal=true)

    @Test fun editsKeepSameRecordAndApplyAllEditableFields() {
        val edited = original.copy(name="英语", teacher="新老师", room="2教", dayOfWeek=3,
            startSection=5, endSection=6, weeksRaw="9周", weeks="9", colorKey="英语|新老师",
            customStartTime="14:10", customEndTime="15:00")
        val result = ManualCourseEdits.apply(original, edited)!!
        assertEquals(edited, result)
        assertEquals(12L, result.id)
    }
    @Test fun remoteCourseCannotBeEdited() {
        assertNull(ManualCourseEdits.apply(original.copy(isLocal=false), original))
    }
    @Test fun differentOwnerCannotBeEdited() {
        assertNull(ManualCourseEdits.apply(original, original.copy(ownerId="owner-b")))
        assertNull(ManualCourseEdits.apply(original.copy(ownerId=""), original.copy(ownerId="")))
    }
    @Test fun editCannotCreateNewOrDifferentRecord() {
        assertNull(ManualCourseEdits.apply(original, original.copy(id=0)))
        assertNull(ManualCourseEdits.apply(original, original.copy(id=13)))
        assertNull(ManualCourseEdits.apply(original.copy(id=0), original.copy(id=0)))
    }
    @Test fun sourceMetadataAndLocalFlagAreProtected() {
        assertEquals("原校区", ManualCourseEdits.apply(original, original.copy(campus=""))!!.campus)
        assertNull(ManualCourseEdits.apply(original, original.copy(isLocal=false)))
    }
    @Test fun eventAndCourseTypeCanChangeWithoutChangingIdentity() {
        val event = ManualCourseEdits.apply(original, original.copy(isEvent=true,
            customStartTime="18:00", customEndTime="19:00"))!!
        assertTrue(event.isEvent)
        val course = ManualCourseEdits.apply(event, event.copy(isEvent=false,
            customStartTime="", customEndTime=""))!!
        assertFalse(course.isEvent)
        assertEquals(original.id, course.id)
        assertEquals("", course.customStartTime)
    }
}
