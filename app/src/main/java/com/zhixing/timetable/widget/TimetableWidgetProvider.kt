package com.zhixing.timetable.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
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
 * 字号不再写死，而是按「这个卡片实例的实际宽度」等比算出来（[WidgetMetrics]），
 * 所以不管是系统字体缩放、ColorOS 的显示缩放、还是卡片被拉宽拉窄，字都不会溢出或截断。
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
                val snapshot = WidgetSupport.load(appContext)
                appWidgetIds.forEach { id ->
                    runCatching {
                        val views = buildBig(appContext, appWidgetManager, id, snapshot)
                        appWidgetManager.updateAppWidget(id, views)
                    }
                }
            } catch (e: Exception) {
                // 出错也不让系统卡在等待状态
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // 装完新版、改完时间/时区、开机后都主动重建一次，
        // 免得桌面还挂着更新前的旧 RemoteViews（用户看到的「改完没变化」就是这么来的）
        when (intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED -> refresh(context)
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

        /** 课表/设置一变、或系统通知包更新时，让两种尺寸的卡片一起重建 */
        fun refresh(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val snapshot = WidgetSupport.load(appContext)
                    manager.getAppWidgetIds(
                        ComponentName(appContext, TimetableWidgetProvider::class.java)
                    ).forEach { id ->
                        runCatching {
                            val views = buildBig(appContext, manager, id, snapshot)
                            manager.updateAppWidget(id, views)
                        }
                    }
                    manager.getAppWidgetIds(
                        ComponentName(appContext, TimetableWidgetSmallProvider::class.java)
                    ).forEach { id ->
                        runCatching {
                            val views = TimetableWidgetSmallProvider.buildSmall(appContext, manager, id, snapshot)
                            manager.updateAppWidget(id, views)
                        }
                    }
                } catch (e: Exception) {
                    // 忽略：下一次系统定时刷新还会再来
                }
            }
        }

        /** 4x2 卡片 */
        internal fun buildBig(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int,
            snapshot: WidgetSnapshot
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_card)
            val m = WidgetMetrics.forBig(manager, appWidgetId)
            val d = context.resources.displayMetrics.density

            applySize(views, R.id.w_title_prefix, m.title, d)
            applySize(views, R.id.w_title_count, m.count, d)
            applySize(views, R.id.w_title_suffix, m.title, d)
            applySize(views, R.id.w_subtitle, m.subtitle, d)
            NAME_IDS.forEach { applySize(views, it, m.name, d) }
            TIME_IDS.forEach { applySize(views, it, m.time, d) }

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

        /**
         * 用「绝对像素」下发字号：dp → px 由我们自己算，不经过系统的字体缩放 / 显示大小缩放。
         *
         * 这一点很关键：ColorOS 桌面把卡片放在自己的进程里渲染，`sp` 会跟着系统字体放大，
         * 连带把卡片撑爆。直接给 px 就彻底绕开缩放了。
         */
        internal fun applySize(views: RemoteViews, viewId: Int, dp: Float, density: Float) {
            views.setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_PX, dp * density)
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

/**
 * 按卡片实例的可用宽度换算字号。
 *
 * 为什么不写死 dp：ColorOS / 各家桌面给卡片的实际宽度差别很大（3 列到 5 列都可能），
 * 写死一个字号总会在某个尺寸下溢出或显得过大。按宽度取百分比，任何宽度都协调。
 */
internal class WidgetMetrics(
    val title: Float,
    val count: Float,
    val subtitle: Float,
    val name: Float,
    val time: Float
) {
    companion object {

        private fun widthDp(manager: AppWidgetManager, appWidgetId: Int): Int {
            val options: Bundle = manager.getAppWidgetOptions(appWidgetId)
            val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
            return if (width > 0) width else 0
        }

        /**
         * 4x2 长条：基准 13/16/9.5/11.5/9dp，宽度只允许 ±15% 微调。
         * 上一版压得太小（用户反馈「字小了一点」），这里回调半档，配合铺满布局。
         */
        fun forBig(manager: AppWidgetManager, appWidgetId: Int): WidgetMetrics {
            val w = widthDp(manager, appWidgetId).takeIf { it > 0 } ?: 276
            val k = (w / 276f).coerceIn(0.9f, 1.15f)
            return WidgetMetrics(
                title = 17f * k,
                count = 22f * k,
                subtitle = 10f * k,
                name = 12.5f * k,
                time = 9f * k
            )
        }

        /**
         * 2x2 小方块：回到 1.0.31 用户验收通过的固定值（13 / 20 / 11 / 11 / 13 / 10dp），
         * 不再按宽度换算 —— 之前那套 clamp 在 ColorOS 上算出来的值偏大，排版会挤。
         */
        fun forSmall(manager: AppWidgetManager, appWidgetId: Int): WidgetMetrics {
            return WidgetMetrics(
                title = 13f,
                count = 20f,
                subtitle = 11f,
                name = 13f,
                time = 10f
            )
        }

        private fun clamp(value: Float, min: Float, max: Float): Float =
            value.coerceIn(min, max)
    }
}
