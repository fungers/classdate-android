package com.zhixing.timetable

import com.zhixing.timetable.data.CourseDao
import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.network.JwglErrorCode
import com.zhixing.timetable.network.JwglErrors
import com.zhixing.timetable.network.JwglException
import com.zhixing.timetable.network.JwglxtClient
import com.zhixing.timetable.network.PasswordPolicy
import com.zhixing.timetable.network.PasswordResetInfo
import com.zhixing.timetable.network.TimetableFetchResult
import com.zhixing.timetable.util.WeekUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.zhixing.timetable.sync.DailySyncPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.ZoneId

/** 同步过程中的可读异常 */
class SyncException(
    message: String,
    val code: JwglErrorCode = JwglErrorCode.GENERAL,
    val passwordReset: PasswordResetInfo? = null
) : Exception(message)

/** 应用内直连教务改密并自动同步课表的结果 */
data class PasswordChangeSyncOutcome(
    val changed: Boolean,
    val synced: Boolean,
    val message: String,
    val fetchResult: TimetableFetchResult? = null,
    val syncError: String? = null
)

/**
 * 课表仓库：负责「登录 → 抓课表 → 写数据库 → 记住账号」这一整套流程，
 * 并把各种异常翻译成用户看得懂的提示。
 */
class TimetableRepository(
    private val prefs: AppPrefs,
    private val dao: CourseDao,
    private val updateLog: com.zhixing.timetable.sync.TimetableUpdateStore,
    private val onTimetableChanged: (String, List<com.zhixing.timetable.sync.TimetableChanges.Change>) -> Unit = { _, _ -> }
) {

    private val client = JwglxtClient()
    private val syncMutex = Mutex()
    private val updates = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val syncUpdates = updates.asSharedFlow()

    /** 与手动同步串行；锁内重新检查日期和账号，避免前台/后台重复登录。 */
    suspend fun syncAutomatically(
        allowStale: Boolean = false,
        onCompleted: (com.zhixing.timetable.sync.SyncOutcome) -> Unit = {},
        afterTimetable: (suspend (JwglxtClient) -> Unit)? = null
    ): String? = syncMutex.withLock {
        val owner = prefs.username.trim()
        val password = prefs.password
        if (owner.isBlank() || password.isBlank()) return@withLock null
        val now = System.currentTimeMillis()
        val dailyDue = DailySyncPolicy.isDue(now, prefs.dailySyncAttempt(owner), prefs.lastSyncFor(owner))
        val due = dailyDue || (allowStale && DailySyncPolicy.isDueOnOpen(now,
            prefs.dailySyncAttempt(owner), prefs.lastSyncFor(owner), prefs.lastAutoSyncAttempt(owner)))
        if (!due) return@withLock null
        val slotKey = DailySyncPolicy.slotKey(now)
        withContext(Dispatchers.IO) {
            if (dailyDue && slotKey != null) prefs.markDailySyncAttempt(owner, slotKey)
            prefs.markAutoSyncAttempt(owner, now)
        }
        syncLocked(owner, password, currentOnly = true, onCompleted = onCompleted, afterTimetable = afterTimetable)
        owner
    }

    fun observeCourses(ownerId: String): Flow<List<CourseEntity>> = dao.observeByOwner(ownerId)

    /** 老版本按整表缓存，首次运行时把无归属的记录划给当前账号 */
    suspend fun adoptLegacyRows() = withContext(Dispatchers.IO) {
        val current = prefs.username.trim()
        if (current.isNotEmpty()) dao.adoptLegacyRows(current)
    }

    fun hasCredentials(): Boolean = prefs.hasCredentials()

    fun savedPasswordFor(studentId: String): String {
        val id = studentId.trim()
        if (id.isEmpty()) return ""
        if (prefs.username.trim() == id && prefs.password.isNotBlank()) return prefs.password
        return prefs.findAccount(id)?.password.orEmpty()
    }

    /** 直连教务修改密码，成功后立即更新本机密码并自动重新同步课表。 */
    suspend fun changePasswordAndSync(
        username: String,
        oldPassword: String,
        newPassword: String,
        onStage: (String) -> Unit = {}
    ): PasswordChangeSyncOutcome = syncMutex.withLock {
        val account = PasswordPolicy.normalizeStudentId(username).ifBlank { username.trim() }
        val oldPwd = PasswordPolicy.normalizePassword(oldPassword)
        val newPwd = PasswordPolicy.normalizePassword(newPassword)
        if (account.isBlank()) throw SyncException("请输入学号")
        if (oldPwd.isBlank()) throw SyncException("请输入原密码")
        if (newPwd.isBlank()) throw SyncException("请输入新密码")

        try {
            withContext(Dispatchers.IO) {
                try {
                    client.changePassword(account, oldPwd, newPwd, onStage)
                } finally {
                    client.clearSession()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw JwglErrors.toSyncException(e)
        }

        // 改密成功后立刻持久化新密码，避免后续同步失败丢失新凭证
        withContext(Dispatchers.Main.immediate) {
            if (prefs.username.trim() == account) {
                prefs.password = newPwd
            }
            prefs.findAccount(account)?.let { saved ->
                prefs.saveAccount(saved.copy(password = newPwd, lastUsed = System.currentTimeMillis()))
            }
        }

        onStage("sync")
        try {
            val fetched = syncLocked(account, newPwd)
            PasswordChangeSyncOutcome(
                changed = true,
                synced = true,
                message = "密码已更新，课表已同步",
                fetchResult = fetched
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val reason = JwglErrors.message(e)
            PasswordChangeSyncOutcome(
                changed = true,
                synced = false,
                message = "教务密码已修改成功并更新本机密码，但自动同步课表未完成：$reason",
                syncError = reason
            )
        }
    }

    /**
     * 登录并同步课表。成功返回抓取结果，失败抛出 [SyncException]。
     */
    suspend fun sync(username: String, password: String): TimetableFetchResult = syncMutex.withLock {
        syncLocked(username, password)
    }

    private suspend fun syncLocked(
        username: String,
        password: String,
        currentOnly: Boolean = false,
        onCompleted: (com.zhixing.timetable.sync.SyncOutcome) -> Unit = {},
        afterTimetable: (suspend (JwglxtClient) -> Unit)? = null
    ): TimetableFetchResult {
        if (username.isBlank()) throw SyncException("请输入学号")
        if (password.isBlank()) throw SyncException("请输入密码")

        if (currentOnly && (prefs.username.trim() != username.trim() || prefs.password != password)) {
            throw CancellationException("自动更新期间账号已切换或退出")
        }
        val result = try {
            withContext(Dispatchers.IO) {
                client.clearSession()
                try {
                    client.login(username.trim(), password)
                    val fetched = client.fetchTimetable()
                    if (afterTimetable != null) {
                        runCatching { afterTimetable(client) }
                            .onFailure { if (it is CancellationException) throw it }
                    }
                    fetched
                } finally { client.clearSession() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw JwglErrors.toSyncException(e)
        }

        if (result.courses.isEmpty()) {
            throw SyncException("教务系统没有返回课程，可能本学期还未排课")
        }

        fun requireCurrent() {
            if (currentOnly && (prefs.username.trim() != username.trim() || prefs.password != password)) {
                throw CancellationException("自动更新期间账号已切换或退出")
            }
        }
        requireCurrent()
        val hadBaseline = prefs.timetableBaselineSemester(username.trim()).isNotBlank()
        val changes = withContext(Dispatchers.IO) { saveCourses(result, username.trim()) }
        withContext(Dispatchers.Main.immediate) {
            requireCurrent()
            rememberAccount(username.trim(), password, result)
            updates.tryEmit(username.trim())
            // 通知权限或系统通知异常不影响已成功的课表同步。
            runCatching { onTimetableChanged(username.trim(), changes) }
        }
        onCompleted(com.zhixing.timetable.sync.SyncOutcome(changes.size, baseline = !hadBaseline))
        return result
    }

    /** 把抓到的课程写入数据库（只替换该账号的那一份） */
    private suspend fun saveCourses(result: TimetableFetchResult, ownerId: String): List<com.zhixing.timetable.sync.TimetableChanges.Change> {
        val entities = result.courses.map { raw ->
            val weeks = WeekUtils.parseWeeks(raw.weeksRaw)
            CourseEntity(
                ownerId = ownerId,
                name = raw.name,
                teacher = raw.teacher,
                room = raw.room,
                campus = raw.campus,
                dayOfWeek = raw.dayOfWeek,
                startSection = raw.startSection,
                endSection = raw.endSection,
                weeksRaw = raw.weeksRaw,
                weeks = WeekUtils.weeksToCsv(weeks),
                colorKey = "${raw.name}|${raw.teacher}"
            )
        }
        val semester = result.semesterName.trim()
        val sameSemester = semester.isNotEmpty() && prefs.timetableBaselineSemester(ownerId).trim() == semester
        val previous = dao.replaceAndGetPrevious(ownerId, entities)
        prefs.recordTimetableBaseline(ownerId, semester)
        val changes = if (sameSemester) {
            com.zhixing.timetable.sync.TimetableChanges.detect(previous, entities, ownerId)
        } else {
            emptyList()
        }
        // 记录本机可见的变更历史；写历史失败不能影响已经成功的课表同步。
        if (changes.isNotEmpty()) {
            runCatching { updateLog.append(ownerId, semester, System.currentTimeMillis(), changes) }
        }
        return changes
    }

    /** 记住账号、学生信息、学期名，并在首次同步或切换学期时按校历校准开学日期 */
    private fun rememberAccount(username: String, password: String, result: TimetableFetchResult) {
        val previousSemester = prefs.semesterName.trim()
        val newSemester = result.semesterName.trim()
        prefs.username = username
        prefs.password = password
        if (result.studentName.isNotBlank()) prefs.studentName = result.studentName
        if (result.className.isNotBlank()) prefs.className = result.className
        if (newSemester.isNotBlank()) prefs.semesterName = newSemester
        prefs.recordSync(username, System.currentTimeMillis())

        // 多账号：同步成功即写入账号列表，最近登录的排前面
        prefs.saveAccount(
            SavedAccount(
                studentId = username,
                password = password,
                name = result.studentName.ifBlank { prefs.findAccount(username)?.name.orEmpty() },
                className = result.className.ifBlank { prefs.findAccount(username)?.className.orEmpty() },
                lastUsed = System.currentTimeMillis()
            )
        )

        if (prefs.semesterStart == 0L) {
            prefs.semesterStart = WeekUtils.estimateSemesterStart(newSemester)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        } else if (newSemester.isNotBlank() && previousSemester.isNotBlank() && newSemester != previousSemester) {
            // 跨学期同步时，优先按内置校历自动切到新学期开学第一周周一
            com.zhixing.timetable.util.SchoolCalendars.termForSemesterName(newSemester)?.start?.let { start ->
                prefs.semesterStart = start.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }
        }
    }

    /** 手动添加一门课：只写本地，不进教务；同步时不会被覆盖 */
    suspend fun addLocalCourse(entity: CourseEntity): Long = withContext(Dispatchers.IO) {
        dao.insert(entity)
    }

    suspend fun updateLocalCourse(entity: CourseEntity): Boolean = withContext(Dispatchers.IO) {
        dao.updateLocal(entity) == 1
    }

    /** 删除手动添加的课（教务同步来的课不允许在这里删） */
    suspend fun deleteLocalCourse(id: Long, ownerId: String) = withContext(Dispatchers.IO) {
        dao.deleteLocal(id, ownerId)
    }

    /** 某个账号是否有本地缓存 */
    suspend fun hasCache(ownerId: String): Boolean = withContext(Dispatchers.IO) {
        dao.countByOwner(ownerId) > 0
    }

    /** 清空某个账号的课表缓存（传空则清全部） */
    suspend fun clearCache(ownerId: String) = withContext(Dispatchers.IO) {
        if (ownerId.isBlank()) dao.clearAll() else dao.clearByOwner(ownerId)
    }

    /** 退出登录：清会话与账号，保留本地缓存 */
    fun logout() {
        client.clearSession()
        prefs.clearCredentials()
    }
}
