package com.zhixing.timetable.sync

import android.content.Context
import com.zhixing.timetable.ZhiXingApp
import com.zhixing.timetable.network.GradeOverviewParser
import com.zhixing.timetable.network.JwglxtClient
import com.zhixing.timetable.notification.GradeChangeNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 每个时段（早/12点/18点）首次打开应用时自动同步成绩，与课表尝试记录独立，课表失败不会跳过成绩。 */
internal class DailyGradeSync(private val app: ZhiXingApp) {
    private val mutex = Mutex()
    fun isDue(): Boolean {
        val now = System.currentTimeMillis()
        val owner = app.prefs.username.trim()
        val slotKey = DailySyncPolicy.slotKey(now) ?: return false
        return app.prefs.hasCredentials() &&
            app.getSharedPreferences("grade_sync", Context.MODE_PRIVATE).getString(owner, "") != slotKey
    }
    /**
     * 执行分时段成绩同步。
     * @param existingClient 若该时段首次打开同步课表时已登录教务，可直接复用该会话避免重复登录；
     *                       调用方负责清理传入会话，内部不主动清它的 Cookie。
     */
    suspend fun updateIfDue(existingClient: JwglxtClient? = null): SyncOutcome? = mutex.withLock {
        withContext(Dispatchers.IO) {
            val owner = app.prefs.username.trim()
            val password = app.prefs.password
            if (owner.isBlank() || password.isBlank()) return@withContext null
            val now = System.currentTimeMillis()
            val slotKey = DailySyncPolicy.slotKey(now) ?: return@withContext null
            val prefs = app.getSharedPreferences("grade_sync", Context.MODE_PRIVATE)
            if (prefs.getString(owner, "") == slotKey) return@withContext null
            prefs.edit().putString(owner, slotKey).apply()
            val ownsClient = existingClient == null
            val client = existingClient ?: JwglxtClient()
            try {
                if (ownsClient) client.login(owner, password)
                val result = client.fetchGradeOverview()
                if (app.prefs.username.trim() != owner || app.prefs.password != password) return@withContext null
                val previous = app.gradeCache.load(owner)
                val items = if (result.coursesLoaded) result.items else
                    GradeOverviewParser.merge(result.items, previous?.items.orEmpty().filter { it.unpublished })
                val changes = GradeChanges.detect(previous?.items, items)
                app.gradeCache.save(owner, items, System.currentTimeMillis(), result.currentYear,
                    result.currentTerm, result.coursesLoaded)
                if (app.prefs.username.trim() == owner) runCatching { GradeChangeNotifier.show(app, owner, changes) }
                SyncOutcome(changes.size, baseline = previous == null)
            } finally { if (ownsClient) client.clearSession() }
        }
    }
}
