package com.zhixing.timetable.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.zhixing.timetable.MainActivity
import com.zhixing.timetable.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 桌面卡片 4x2：白底大圆角，「今日周三，还有 N 门课要上」+ 今天剩下的课（两列两行，最多 4 块）。
 *
 * 字号一律用 dp 单位下发（setTextViewTextSize + COMPLEX_UNIT_DIP），
 * 这样用户把系统字体调大也不会把卡撑变形、把课名截断。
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
                val views = buildBig(appContext)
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
            R.id.w_block_1, R.id.w_block_2, R.id.w_block_3, R.id.w_block_4
        )
        private val NAME_IDS = intArrayOf(
            R.id.w_name_1, R.id.w_name_2, R.id.w_name_3, R.id.w_name_4
        )
        private val TIME_IDS = intArrayOf(
            R.id.w_time_1, R.id.w_time_2, R.id.w_time_3, R.id.w_time_4
        )
        private val ROW_IDS = intArrayOf(R.id.w_row_1, R.id.w_row_2)

        private const val CLICK_REQUEST_CODE = 1001

        /** 课表/设置一变就让两种尺寸的桌面卡片一起跟着更新 */
        fun refresh(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val bigIds = manager.getAppWidgetIds(
                        ComponentName(appContext, TimetableWidgetProvider::class.java)
                    )
                    if (bigIds.isNotEmpty()) {
                        val views = buildBig(appContext)
                        bigIds.forEach { manager.updateAppWidget(it, views) }
                    }
                    val smallIds = manager.getAppWidgetIds(
                        ComponentName(appContext, TimetableWidgetSmallProvider::class.java)
                    )
                    if (smallIds.isNotEmpty()) {
                        val views = TimetableWidgetSmallProvider.buildSmall(appContext)
                        smallIds.forEach { manager.updateAppWidget(it, views) }
                    }
                } catch (e: Exception) {
                    // 忽略：下一次系统定时刷新还会再来
                }
            }
        }

        /** 4x2 卡片 */
        private suspend fun buildBig(context: Context): RemoteViews {
            val snapshot = WidgetSupport.load(context)
            val views = RemoteViews(context.packageName, R.layout.widget_card)

            // 固定 dp 字号，不受系统字体缩放影响
            views.setTextViewTextSize(R.id.w_title_prefix, TypedValue.COMPLEX_UNIT_DIP, 17f)
            views.setTextViewTextSize(R.id.w_title_count, TypedValue.COMPLEX_UNIT_DIP, 20f)
            views.setTextViewTextSize(R.id.w_title_suffix, TypedValue.COMPLEX_UNIT_DIP, 17f)
            views.setTextViewTextSize(R.id.w_subtitle, TypedValue.COMPLEX_UNIT_DIP, 12f)
            NAME_IDS.forEach { views.setTextViewTextSize(it, TypedValue.COMPLEX_UNIT_DIP, 15f) }
            TIME_IDS.forEach { views.setTextViewTextSize(it, TypedValue.COMPLEX_UNIT_DIP, 11f) }

            views.setTextViewText(R.id.w_subtitle, snapshot.dateLabel)

            when {
                !snapshot.loggedIn -> {
                    views.setTextViewText(R.id.w_title_prefix, "今日${snapshot.weekday}，")
                    views.setTextViewText(R.id.w_title_count, "还没登录")
                    views.setTextViewText(R.id.w_title_suffix, "")
                    hideRows(views)
                }
                snapshot.notSynced -> {
                    views.setTextViewText(R.id.w_title_prefix, "今日${snapshot.weekday}，")
                    views.setTextViewText(R.id.w_title_count, "还没同步课表")
                    views.setTextViewText(R.id.w_title_suffix, "")
                    hideRows(views)
                }
                !snapshot.hasRemaining -> {
                    views.setTextViewText(R.id.w_title_prefix, "今日${snapshot.weekday}，")
                    views.setTextViewText(R.id.w_title_count, "今天的课都上完了")
                    views.setTextViewText(R.id.w_title_suffix, "")
                    hideRows(views)
                }
                else -> {
                    views.setTextViewText(R.id.w_title_prefix, "今日${snapshot.weekday}，还有")
                    views.setTextViewText(R.id.w_title_count, snapshot.remaining.size.toString())
                    views.setTextViewText(R.id.w_title_suffix, "门课要上")
                    bindBlocks(views, snapshot)
                }
            }

            bindClick(context, views, R.id.w_root, CLICK_REQUEST_CODE)
            return views
        }

        private fun bindBlocks(views: RemoteViews, snapshot: WidgetSnapshot) {
            val count = snapshot.remaining.size
            for (row in ROW_IDS.indices) {
                val rowHasCourse = row * 2 < count
                views.setViewVisibility(
                    ROW_IDS[row],
                    if (rowHasCourse) View.VISIBLE else View.GONE
                )
                for (col in 0..1) {
                    val index = row * 2 + col
                    val blockId = BLOCK_IDS[index]
                    if (index < count) {
                        val course = snapshot.remaining[index]
                        views.setViewVisibility(blockId, View.VISIBLE)
                        views.setTextViewText(NAME_IDS[index], course.name)
                        views.setTextViewText(
                            TIME_IDS[index],
                            WidgetSupport.timeRange(course, snapshot.sectionTimes)
                        )
                        views.setInt(
                            blockId,
                            "setBackgroundResource",
                            if (index % 2 == 0) R.drawable.bg_widget_block_blue
                            else R.drawable.bg_widget_block_pink
                        )
                    } else {
                        // 空槽位占位（INVISIBLE），这样剩下的块保持半宽，不会被拉满整行
                        views.setViewVisibility(
                            blockId,
                            if (rowHasCourse) View.INVISIBLE else View.GONE
                        )
                    }
                }
            }
        }

        private fun hideRows(views: RemoteViews) {
            ROW_IDS.forEach { views.setViewVisibility(it, View.GONE) }
            BLOCK_IDS.forEach { views.setViewVisibility(it, View.GONE) }
        }

        internal fun bindClick(context: Context, views: RemoteViews, rootId: Int, requestCode: Int) {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pending = PendingIntent.getActivity(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(rootId, pending)
        }
    }
}
