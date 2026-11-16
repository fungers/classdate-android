package com.zhixing.timetable

import android.app.Application
import com.zhixing.timetable.data.AppDatabase

/**
 * 应用入口：集中持有配置、数据库与仓库单例。
 */
class ZhiXingApp : Application() {

    val prefs: AppPrefs by lazy { AppPrefs(this) }

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }

    val repository: TimetableRepository by lazy {
        TimetableRepository(prefs, database.courseDao())
    }
}
