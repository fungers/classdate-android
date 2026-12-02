package com.zhixing.timetable

import android.app.Application
import com.zhixing.timetable.data.AppDatabase
import java.io.File

/**
 * 应用入口：集中持有配置、数据库与仓库单例。
 */
class ZhiXingApp : Application() {

    internal val dailyGradeSync by lazy { com.zhixing.timetable.sync.DailyGradeSync(this) }

    internal val dailySync by lazy { com.zhixing.timetable.sync.DailyTimetableSync(this) }

    val gradeCache by lazy { com.zhixing.timetable.data.GradeCache(File(noBackupFilesDir, "grades")) }

    val xgxtCache by lazy { com.zhixing.timetable.data.XgxtCache(File(noBackupFilesDir, "xgxt")) }

    val xgxtClient by lazy { com.zhixing.timetable.network.XgxtClient() }

    val prefs: AppPrefs by lazy { AppPrefs(this) }

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }

    val updateLog by lazy { com.zhixing.timetable.sync.TimetableUpdateStore(this) }

    val repository: TimetableRepository by lazy {
        TimetableRepository(prefs, database.courseDao(), updateLog) { owner, changes ->
            com.zhixing.timetable.notification.TimetableChangeNotifier.show(this, owner, changes)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs.migrateSyncTimestamp()
        com.zhixing.timetable.sync.DailySyncScheduler.schedule(this)
        cleanupUpdatePackagesAfterUpgrade()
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
