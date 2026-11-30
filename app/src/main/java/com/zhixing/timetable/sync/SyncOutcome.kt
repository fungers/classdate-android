package com.zhixing.timetable.sync

data class SyncOutcome(val changes: Int = 0, val baseline: Boolean = false, val failed: Boolean = false) {
    fun description(): String = when {
        failed -> "更新失败，保留本地记录"
        baseline -> "更新完成，已建立首次记录"
        changes > 0 -> "更新完成，有${changes}项变化"
        else -> "更新完成，无变化"
    }
}

fun dailySyncSummary(timetable: SyncOutcome?, grades: SyncOutcome?): String =
    "课表：${timetable?.description() ?: "本次未执行，今日已同步或已尝试"}\n" +
        "成绩：${grades?.description() ?: "本次未执行，今日已尝试"}"
