package com.zhixing.timetable.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.zhixing.timetable.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 桌面卡片 2x2：小方块，显示今天还剩几门 + 接下来两门课。
 * 字号同样固定用 dp，避免系统字体放大撑破布局。
 */
class TimetableWidgetSmallProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val views = buildSmall(appContext)
                appWidgetIds.forEach { appWidgetManager.updateAppWidget(it, views) }
            } catch (e: Exception) {
                // 忽略
            } finally {
                pending.finish()
            }
        }
    }

    companion object {

        private const val CLICK_REQUEST_CODE = 1002

        internal suspend fun buildSmall(context: Context): RemoteViews {
            val snapshot = WidgetSupport.load(context)
            val views = RemoteViews(context.packageName, R.layout.widget_card_small)

            views.setTextViewTextSize(R.id.w_s_title, TypedValue.COMPLEX_UNIT_DIP, 13f)
            views.setTextViewTextSize(R.id.w_s_count, TypedValue.COMPLEX_UNIT_DIP, 20f)
            views.setTextViewTextSize(R.id.w_s_unit, TypedValue.COMPLEX_UNIT_DIP, 11f)
            views.setTextViewTextSize(R.id.w_s_subtitle, TypedValue.COMPLEX_UNIT_DIP, 11f)
            views.setTextViewTextSize(R.id.w_s_name_1, TypedValue.COMPLEX_UNIT_DIP, 13f)
            views.setTextViewTextSize(R.id.w_s_name_2, TypedValue.COMPLEX_UNIT_DIP, 13f)
            views.setTextViewTextSize(R.id.w_s_time_1, TypedValue.COMPLEX_UNIT_DIP, 10f)
            views.setTextViewTextSize(R.id.w_s_time_2, TypedValue.COMPLEX_UNIT_DIP, 10f)
            views.setTextViewTextSize(R.id.w_s_empty, TypedValue.COMPLEX_UNIT_DIP, 12f)

            views.setTextViewText(R.id.w_s_title, "今日${snapshot.weekday}")
            views.setTextViewText(R.id.w_s_subtitle, snapshot.dateLabel)
            views.setViewVisibility(R.id.w_s_badge, View.GONE)

            val hint = when {
                !snapshot.loggedIn -> "还没登录"
                snapshot.notSynced -> "还没同步课表"
                snapshot.finishedToday -> "今天的课都上完了"
                snapshot.courseCount == 0 -> "今天没课"
                else -> ""
            }

            if (hint.isNotEmpty()) {
                views.setViewVisibility(R.id.w_s_count, View.GONE)
                views.setViewVisibility(R.id.w_s_unit, View.GONE)
                views.setTextViewText(R.id.w_s_empty, hint)
                views.setViewVisibility(R.id.w_s_empty, View.VISIBLE)
                views.setViewVisibility(R.id.w_s_row_1, View.GONE)
                views.setViewVisibility(R.id.w_s_row_2, View.GONE)
            } else {
                views.setTextViewText(R.id.w_s_count, snapshot.remaining.size.toString())
                views.setViewVisibility(R.id.w_s_count, View.VISIBLE)
                views.setViewVisibility(R.id.w_s_unit, View.VISIBLE)
                views.setViewVisibility(R.id.w_s_empty, View.GONE)

                val two = snapshot.remaining.take(2)
                if (two.isEmpty()) {
                    views.setViewVisibility(R.id.w_s_row_1, View.GONE)
                } else {
                    views.setViewVisibility(R.id.w_s_row_1, View.VISIBLE)
                    views.setTextViewText(R.id.w_s_name_1, two[0].name)
                    views.setTextViewText(
                        R.id.w_s_time_1,
                        WidgetSupport.timeRange(two[0], snapshot.sectionTimes)
                    )
                }
                if (two.size < 2) {
                    views.setViewVisibility(R.id.w_s_row_2, View.GONE)
                } else {
                    views.setViewVisibility(R.id.w_s_row_2, View.VISIBLE)
                    views.setTextViewText(R.id.w_s_name_2, two[1].name)
                    views.setTextViewText(
                        R.id.w_s_time_2,
                        WidgetSupport.timeRange(two[1], snapshot.sectionTimes)
                    )
                }
            }

            TimetableWidgetProvider.bindClick(
                context,
                views,
                R.id.w_s_root,
                CLICK_REQUEST_CODE
            )
            return views
        }
    }
}
