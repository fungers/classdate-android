package com.zhixing.timetable

import android.app.Application
import com.zhixing.timetable.data.AppDatabase
import com.zhixing.timetable.widget.TimetableWidgetProvider
import java.io.File

/**
 * 应用入口：集中持有配置、数据库与仓库单例。
 */
class ZhiXingApp : Application() {

    internal val dailySync by lazy { com.zhixing.timetable.sync.DailyTimetableSync(this) }

    val gradeCache by lazy { com.zhixing.timetable.data.GradeCache(File(noBackupFilesDir, "grades")) }

    val prefs: AppPrefs by lazy { AppPrefs(this) }

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }

    val repository: TimetableRepository by lazy {
        TimetableRepository(prefs, database.courseDao()) { owner, changes ->
            com.zhixing.timetable.notification.TimetableChangeNotifier.show(this, owner, changes)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs.migrateSyncTimestamp()
        com.zhixing.timetable.sync.DailySyncScheduler.schedule(this)
        cleanupUpdatePackagesAfterUpgrade()
        // 每次进程启动顺手重建桌面卡片：升级后不用等系统那半小时的定时刷新
        runCatching { TimetableWidgetProvider.refresh(this) }
    }

    /**
     * 安装完新版本后，把下载目录里残留的安装包删掉。
     * 用版本号变化来判断「刚更新完」，这样安装器读取期间不会被误删。
     */
    private fun cleanupUpdatePackagesAfterUpgrade() {
        val current = BuildConfig.VERSION_NAME
        val previous = prefs.lastVersionName
        if (previous != current) {
            File(filesDir, "update").deleteRecursively()
            File(cacheDir, "update").deleteRecursively()
            prefs.lastVersionName = current
        }
    }
}
