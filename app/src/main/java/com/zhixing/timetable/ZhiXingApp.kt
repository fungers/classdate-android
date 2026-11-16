package com.zhixing.timetable

import android.app.Application
import com.zhixing.timetable.data.AppDatabase
import java.io.File

/**
 * 应用入口：集中持有配置、数据库与仓库单例。
 */
class ZhiXingApp : Application() {

    val prefs: AppPrefs by lazy { AppPrefs(this) }

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }

    val repository: TimetableRepository by lazy {
        TimetableRepository(prefs, database.courseDao())
    }

    override fun onCreate() {
        super.onCreate()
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
