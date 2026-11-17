package com.zhixing.timetable.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.zhixing.timetable.AppPrefs
import com.zhixing.timetable.MainActivity
import com.zhixing.timetable.R
import com.zhixing.timetable.data.AppDatabase
import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.util.SectionTime
import com.zhixing.timetable.util.WeekUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 桌面卡片：白底大圆角，标题「今日周二，还有 N 门课要上」，下面是今天剩下的课（两列小块）。
 * 数据直接读本地 Room 缓存 + 开学日期设置，课程变动时由 App 主动刷新一次。
 */
class TimetableWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val views = build(appContext)
                appWidgetIds.forEach { appWidgetManager.updateAppWidget(it, views) }
            } catch (e: Exception) {
                // 出错也不让系统卡在等待状态
            } finally {
                pending.finish()
            }
        }
    }

    companion object {

        private val BLOCK_IDS = intArrayOf(
            R.id.w_block_1, R.id.w_block_2, R.id.w_block_3,
            R.id.w_block_4, R.id.w_block_5, R.id.w_block_6
        )
        private val NAME_IDS = intArrayOf(
            R.id.w_name_1, R.id.w_name_2, R.id.w_name_3,
            R.id.w_name_4, R.id.w_name_5, R.id.w_name_6
        )
        private val TIME_IDS = intArrayOf(
            R.id.w_time_1, R.id.w_time_2, R.id.w_time_3,
            R.id.w_time_4, R.id.w_time_5, R.id.w_time_6
        )
        private val ROW_IDS = intArrayOf(R.id.w_row_1, R.id.w_row_2, R.id.w_row_3)

        /** 课表/设置一变就让桌面卡片跟着更新 */
        fun refresh(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, TimetableWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val views = build(appContext)
                    ids.forEach { manager.updateAppWidget(it, views) }
                } catch (e: Exception) {
                    // 忽略：下一次系统定时刷新还会再来
                }
            }
        }

        /** 今天剩下的课，按开始节次排序 */
        private fun remainingToday(
            courses: List<CourseEntity>,
            sectionTimes: List<SectionTime>,
            week: Int,
            now: LocalTime
        ): List<CourseEntity> {
            val today = LocalDate.now().dayOfWeek.value
            return courses
                .filter { it.dayOfWeek == today && WeekUtils.csvToWeeks(it.weeks).contains(week) }
                .sortedBy { it.startSection }
                .filter { course ->
                    val end = sectionTimes.getOrNull(course.endSection - 1)?.end
                    val endTime = end?.let { parseTime(it) }
                    endTime != null && endTime.isAfter(now)
                }
        }

        private fun parseTime(text: String): LocalTime? = try {
            val parts = text.trim().split(":")
            LocalTime.of(parts[0].toInt(), parts.getOrElse(1) { "0" }.toInt())
        } catch (e: Exception) {
            null
        }

        private fun timeRange(course: CourseEntity, sectionTimes: List<SectionTime>): String {
            val start = sectionTimes.getOrNull(course.startSection - 1)?.start ?: ""
            val end = sectionTimes.getOrNull(course.endSection - 1)?.end ?: ""
            return if (start.isNotEmpty() && end.isNotEmpty()) "$start - $end" else "第${course.startSection}节"
        }

        private suspend fun build(context: Context): RemoteViews {
            val prefs = AppPrefs(context)
            val views = RemoteViews(context.packageName, R.layout.widget_card)

            val today = LocalDate.now()
            val weekday = WeekUtils.weekdayFull(today.dayOfWeek.value)
            val ownerId = prefs.username.trim()
            val startMs = prefs.semesterStart
            val startDate = if (startMs > 0L) {
                Instant.ofEpochMilli(startMs).atZone(ZoneId.systemDefault()).toLocalDate()
            } else {
                null
            }
            val week = startDate?.let { WeekUtils.weekOf(it, today).coerceAtLeast(1) } ?: 1
            val sectionTimes = prefs.sectionTimes

            val subtitleText = "${today.monthValue}.${today.dayOfMonth} / 第${week}周"
            views.setTextViewText(R.id.w_subtitle, subtitleText)

            // 未登录：给一句引导，别显示空块
            if (ownerId.isBlank()) {
                views.setTextViewText(R.id.w_title_prefix, "今日$weekday，")
                views.setTextViewText(R.id.w_title_count, "还没登录")
                views.setTextViewText(R.id.w_title_suffix, "")
                hideAllRows(views)
                bindClick(context, views)
                return views
            }

            val courses = try {
                AppDatabase.getInstance(context).courseDao().getByOwner(ownerId)
            } catch (e: Exception) {
                emptyList()
            }
            val now = LocalTime.now()
            val remaining = remainingToday(courses, sectionTimes, week, now)
            val todayTotal = courses.count {
                it.dayOfWeek == today.dayOfWeek.value &&
                    WeekUtils.csvToWeeks(it.weeks).contains(week)
            }

            when {
                todayTotal == 0 && courses.isEmpty() -> {
                    views.setTextViewText(R.id.w_title_prefix, "今日$weekday，")
                    views.setTextViewText(R.id.w_title_count, "还没同步课表")
                    views.setTextViewText(R.id.w_title_suffix, "")
                }
                remaining.isEmpty() -> {
                    views.setTextViewText(R.id.w_title_prefix, "今日$weekday，")
                    views.setTextViewText(R.id.w_title_count, "今天的课都上完了")
                    views.setTextViewText(R.id.w_title_suffix, "")
                }
                else -> {
                    views.setTextViewText(R.id.w_title_prefix, "今日$weekday，还有")
                    views.setTextViewText(R.id.w_title_count, remaining.size.toString())
                    views.setTextViewText(R.id.w_title_suffix, "门课要上")
                }
            }

            // 最多铺 6 块（三行两列）
            hideAllRows(views)
            remaining.take(BLOCK_IDS.size).forEachIndexed { index, course ->
                val blockId = BLOCK_IDS[index]
                views.setViewVisibility(blockId, View.VISIBLE)
                views.setViewVisibility(
                    ROW_IDS[index / 2],
                    View.VISIBLE
                )
                views.setTextViewText(NAME_IDS[index], course.name)
                views.setTextViewText(TIME_IDS[index], timeRange(course, sectionTimes))
                views.setInt(
                    blockId,
                    "setBackgroundResource",
                    if (index % 2 == 0) R.drawable.bg_widget_block_blue
                    else R.drawable.bg_widget_block_pink
                )
            }

            bindClick(context, views)
            return views
        }

        private fun hideAllRows(views: RemoteViews) {
            ROW_IDS.forEach { views.setViewVisibility(it, View.GONE) }
            BLOCK_IDS.forEach { views.setViewVisibility(it, View.GONE) }
        }

        private fun bindClick(context: Context, views: RemoteViews) {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pending = PendingIntent.getActivity(
                context,
                1001,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.w_root, pending)
        }
    }
}
