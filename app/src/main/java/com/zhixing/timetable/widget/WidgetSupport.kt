package com.zhixing.timetable.widget

import android.content.Context
import com.zhixing.timetable.AppPrefs
import com.zhixing.timetable.data.AppDatabase
import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.util.SectionTime
import com.zhixing.timetable.util.WeekUtils
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 桌面卡片和 App 之间共享的数据口径。
 * 卡片只关心「今天还剩几门、分别是什么」，具体排版交给各个 provider。
 */
data class WidgetSnapshot(
    val weekday: String,
    val dateLabel: String,
    val week: Int,
    val loggedIn: Boolean,
    val courseCount: Int,
    val totalCourses: Int,
    val remaining: List<CourseEntity>,
    val sectionTimes: List<SectionTime>
) {
    /** 今天还有课要上 */
    val hasRemaining: Boolean get() = remaining.isNotEmpty()

    /** 一门课都没有（本地从没同步过） */
    val notSynced: Boolean get() = loggedIn && totalCourses == 0

    /** 今天本来有课，但都上完了 */
    val finishedToday: Boolean get() = loggedIn && !notSynced && courseCount > 0 && remaining.isEmpty()
}

object WidgetSupport {

    suspend fun load(context: Context): WidgetSnapshot {
        val prefs = AppPrefs(context)
        val today = LocalDate.now()
        val weekday = WeekUtils.weekdayFull(today.dayOfWeek.value)
        val ownerId = prefs.username.trim()
        val sectionTimes = prefs.sectionTimes

        val startMs = prefs.semesterStart
        val startDate = if (startMs > 0L) {
            Instant.ofEpochMilli(startMs).atZone(ZoneId.systemDefault()).toLocalDate()
        } else {
            null
        }
        val week = startDate?.let { WeekUtils.weekOf(it, today).coerceAtLeast(1) } ?: 1
        val dateLabel = "${today.monthValue}.${today.dayOfMonth} / 第${week}周"

        if (ownerId.isBlank()) {
            return WidgetSnapshot(weekday, dateLabel, week, false, 0, 0, emptyList(), sectionTimes)
        }

        val courses = try {
            AppDatabase.getInstance(context).courseDao().getByOwner(ownerId)
        } catch (e: Exception) {
            emptyList()
        }
        val todayCourses = courses.filter {
            it.dayOfWeek == today.dayOfWeek.value &&
                WeekUtils.csvToWeeks(it.weeks).contains(week)
        }
        val remaining = todayCourses
            .sortedBy { it.startSection }
            .filter { course ->
                val end = sectionTimes.getOrNull(course.endSection - 1)?.end
                val endTime = end?.let { parseTime(it) }
                endTime != null && endTime.isAfter(LocalTime.now())
            }

        return WidgetSnapshot(
            weekday = weekday,
            dateLabel = dateLabel,
            week = week,
            loggedIn = true,
            courseCount = todayCourses.size,
            totalCourses = courses.size,
            remaining = remaining,
            sectionTimes = sectionTimes
        )
    }

    fun parseTime(text: String): LocalTime? = try {
        val parts = text.trim().split(":")
        LocalTime.of(parts[0].toInt(), parts.getOrElse(1) { "0" }.toInt())
    } catch (e: Exception) {
        null
    }

    fun timeRange(course: CourseEntity, sectionTimes: List<SectionTime>): String {
        val start = sectionTimes.getOrNull(course.startSection - 1)?.start ?: ""
        val end = sectionTimes.getOrNull(course.endSection - 1)?.end ?: ""
        return if (start.isNotEmpty() && end.isNotEmpty()) "$start - $end" else "第${course.startSection}节"
    }

    /** 「(罗文)2教105」这种带校区括号的教室，小卡片里只留地点本身 */
    fun compactRoom(room: String): String = room
        .replace(Regex("^[(（][^)）]*[)）]"), "")
        .trim()
        .ifBlank { room }
}

/** 两套卡片用不同的 layout，避免互相影响 */
object WidgetLayouts {
    const val BIG = 0   // 4x2
    const val SMALL = 1 // 2x2
}
