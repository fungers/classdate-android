package com.zhixing.timetable

import com.zhixing.timetable.notification.ClassReminder
import com.zhixing.timetable.vm.TimetableViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 回归验证：单一流体云通知槽位清理逻辑 & 默认关闭的自动检测更新策略。 */
class LiveNotificationAndUpdatePolicyTest {

    @Test
    fun liveAndTestNotificationIdsAreDistinctAndNonZero() {
        assertTrue(ClassReminder.LIVE_NOTIFICATION_ID > 0)
        assertTrue(ClassReminder.TEST_NOTIFICATION_ID > 0)
        assertNotEquals(ClassReminder.LIVE_NOTIFICATION_ID, ClassReminder.TEST_NOTIFICATION_ID)
    }

    @Test
    fun staleLiveNotificationIdsKeepsActiveSlotAndTestNotification() {
        val active = listOf(
            2005907, // 上一节遗留的旧 ID 通知（「已下课」）
            2005908, // 下一节旧 ID 通知
            ClassReminder.LIVE_NOTIFICATION_ID,
            ClassReminder.TEST_NOTIFICATION_ID,
            2005907  // 重复项去重
        )
        val stale = ClassReminder.staleLiveNotificationIds(active, keepId = ClassReminder.LIVE_NOTIFICATION_ID)
        assertEquals(listOf(2005907, 2005908), stale)
    }

    @Test
    fun staleLiveNotificationIdsClearsLiveSlotWhenStoppingSession() {
        val active = listOf(
            ClassReminder.LIVE_NOTIFICATION_ID,
            ClassReminder.TEST_NOTIFICATION_ID,
            2005907
        )
        val stale = ClassReminder.staleLiveNotificationIds(active, keepId = null)
        assertEquals(listOf(ClassReminder.LIVE_NOTIFICATION_ID, 2005907), stale)
    }

    @Test
    fun autoUpdateDisabledBlocksAutoCheckButAllowsManualCheck() {
        assertFalse(
            TimetableViewModel.shouldCheckUpdate(
                manual = false,
                autoEnabled = false,
                lastPromptDate = null,
                today = "2026-12-03"
            )
        )
        assertTrue(
            TimetableViewModel.shouldCheckUpdate(
                manual = true,
                autoEnabled = false,
                lastPromptDate = "2026-12-03",
                today = "2026-12-03"
            )
        )
    }

    @Test
    fun autoUpdateEnabledRespectsSameDayDismiss() {
        assertTrue(
            TimetableViewModel.shouldCheckUpdate(
                manual = false,
                autoEnabled = true,
                lastPromptDate = "2026-12-02",
                today = "2026-12-03"
            )
        )
        assertFalse(
            TimetableViewModel.shouldCheckUpdate(
                manual = false,
                autoEnabled = true,
                lastPromptDate = "2026-12-03",
                today = "2026-12-03"
            )
        )
    }
}
