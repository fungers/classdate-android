package com.zhixing.timetable

import com.zhixing.timetable.data.CourseDao
import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.network.JwglException
import com.zhixing.timetable.network.JwglxtClient
import com.zhixing.timetable.network.TimetableFetchResult
import com.zhixing.timetable.util.WeekUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.ZoneId

/** 同步过程中的可读异常 */
class SyncException(message: String) : Exception(message)

/**
 * 课表仓库：负责「登录 → 抓课表 → 写数据库 → 记住账号」这一整套流程，
 * 并把各种异常翻译成用户看得懂的提示。
 */
class TimetableRepository(
    private val prefs: AppPrefs,
    private val dao: CourseDao
) {

    private val client = JwglxtClient()

    fun observeCourses(ownerId: String): Flow<List<CourseEntity>> = dao.observeByOwner(ownerId)

    /** 老版本按整表缓存，首次运行时把无归属的记录划给当前账号 */
    suspend fun adoptLegacyRows() = withContext(Dispatchers.IO) {
        val current = prefs.username.trim()
        if (current.isNotEmpty()) dao.adoptLegacyRows(current)
    }

    fun hasCredentials(): Boolean = prefs.hasCredentials()

    fun savedUsername(): String = prefs.username

    fun savedPassword(): String = prefs.password

    /**
     * 登录并同步课表。成功返回抓取结果，失败抛出 [SyncException]。
     */
    suspend fun sync(username: String, password: String): TimetableFetchResult {
        if (username.isBlank()) throw SyncException("请输入学号")
        if (password.isBlank()) throw SyncException("请输入密码")

        val result = try {
            withContext(Dispatchers.IO) {
                client.clearSession()
                client.login(username.trim(), password)
                client.fetchTimetable()
            }
        } catch (e: JwglException) {
            throw SyncException(e.message ?: "教务系统返回异常")
        } catch (e: UnknownHostException) {
            throw SyncException("网络不可用，无法连接教务系统")
        } catch (e: SocketTimeoutException) {
            throw SyncException("连接教务系统超时，请稍后重试")
        } catch (e: IOException) {
            throw SyncException("网络异常，请检查网络后重试")
        } catch (e: Exception) {
            throw SyncException("同步失败：${e.message ?: "未知错误"}")
        }

        if (result.courses.isEmpty()) {
            throw SyncException("教务系统没有返回课程，可能本学期还未排课")
        }

        withContext(Dispatchers.IO) {
            saveCourses(result, username.trim())
            rememberAccount(username.trim(), password, result)
        }
        return result
    }

    /** 把抓到的课程写入数据库（只替换该账号的那一份） */
    private suspend fun saveCourses(result: TimetableFetchResult, ownerId: String) {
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
        dao.clearByOwner(ownerId)
        dao.insertAll(entities)
    }

    /** 记住账号、学生信息、学期名，并在首次同步时估算开学日期 */
    private fun rememberAccount(username: String, password: String, result: TimetableFetchResult) {
        prefs.username = username
        prefs.password = password
        if (result.studentName.isNotBlank()) prefs.studentName = result.studentName
        if (result.className.isNotBlank()) prefs.className = result.className
        if (result.semesterName.isNotBlank()) prefs.semesterName = result.semesterName
        prefs.lastSync = System.currentTimeMillis()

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
            prefs.semesterStart = WeekUtils.estimateSemesterStart(result.semesterName)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        }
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

    /** 仅清理会话（用于重新登录） */
    fun resetSession() {
        client.clearSession()
    }
}
