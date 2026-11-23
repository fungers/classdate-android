package com.zhixing.timetable.notification

/** 补救只跟随有效课程时刻，不在无课时轮询，也不会提前弹出。 */
internal object ReminderRecoveryPolicy {
    const val BACKUP_DELAY_MS = 60_000L

    fun nextAttempt(now: Long, triggers: List<Long>): Long? =
        triggers.filter { it > now }.minOrNull()?.plus(BACKUP_DELAY_MS)

    fun selectSession(candidates: List<ReminderSession>, now: Long): ReminderSession? =
        selectByTime(candidates.filter { !it.isEvent }, now)
            ?: selectByTime(candidates.filter { it.isEvent }, now)

    private fun selectByTime(candidates: List<ReminderSession>, now: Long): ReminderSession? =
        candidates.filter { now >= it.startMillis && now < it.endSafe }.maxByOrNull { it.startMillis }
            ?: candidates.filter { now < it.startMillis && it.activeAt(now) }.minByOrNull { it.startMillis }
            ?: candidates.filter { now >= it.endSafe && it.activeAt(now) }.maxByOrNull { it.endSafe }
}
