package com.zhixing.timetable.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.zhixing.timetable.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 桌面卡片 2x2：小方块，显示今天还剩几门 + 接下来两门课。
 * 字号同样按卡片实际宽度换算（[WidgetMetrics.forSmall]）。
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
                val snapshot = WidgetSupport.load(appContext)
                appWidgetIds.forEach { id ->
                    runCatching {
                        val views = buildSmall(appContext, appWidgetManager, id, snapshot)
                        appWidgetManager.updateAppWidget(id, views)
                    }
                }
            } catch (e: Exception) {
                // 忽略
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED -> TimetableWidgetProvider.refresh(context)
        }
    }

    companion object {

        private const val CLICK_REQUEST_CODE = 1002

        internal fun buildSmall(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int,
            snapshot: WidgetSnapshot
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_card_small)
            val m = WidgetMetrics.forSmall(manager, appWidgetId)

            // 2x2 保持 1.0.33 那版的手感（当时用户验收说「还可以」），不要跟着 4x2 一起动
            views.setTextViewTextSize(R.id.w_s_title, TypedValue.COMPLEX_UNIT_DIP, m.title)
            views.setTextViewTextSize(R.id.w_s_count, TypedValue.COMPLEX_UNIT_DIP, m.count)
            views.setTextViewTextSize(R.id.w_s_unit, TypedValue.COMPLEX_UNIT_DIP, m.time)
            views.setTextViewTextSize(R.id.w_s_subtitle, TypedValue.COMPLEX_UNIT_DIP, m.subtitle)
            views.setTextViewTextSize(R.id.w_s_name_1, TypedValue.COMPLEX_UNIT_DIP, m.name)
            views.setTextViewTextSize(R.id.w_s_name_2, TypedValue.COMPLEX_UNIT_DIP, m.name)
            views.setTextViewTextSize(R.id.w_s_time_1, TypedValue.COMPLEX_UNIT_DIP, m.time)
            views.setTextViewTextSize(R.id.w_s_time_2, TypedValue.COMPLEX_UNIT_DIP, m.time)
            views.setTextViewTextSize(R.id.w_s_empty, TypedValue.COMPLEX_UNIT_DIP, m.subtitle)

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

            TimetableWidgetProvider.bindClick(context, views, R.id.w_s_root, CLICK_REQUEST_CODE)
            return views
        }
    }
}
