package com.zhixing.timetable.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zhixing.timetable.BuildConfig
import com.zhixing.timetable.SavedAccount
import com.zhixing.timetable.SyncException
import com.zhixing.timetable.ZhiXingApp
import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.network.TimetableFetchResult
import com.zhixing.timetable.network.UpdateChecker
import com.zhixing.timetable.network.UpdateInfo
import com.zhixing.timetable.update.UpdateInstaller
import com.zhixing.timetable.util.WeekUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** 界面展示用的课程数据 */
data class CourseItem(
    val id: Long,
    val name: String,
    val teacher: String,
    val room: String,
    val campus: String,
    val dayOfWeek: Int,
    val startSection: Int,
    val endSection: Int,
    val weeksRaw: String,
    val weeks: List<Int>
)

/** 课表页面的整体状态 */
data class TimetableUiState(
    val courses: List<CourseItem> = emptyList(),
    val isLoggedIn: Boolean = false,
    val isRefreshing: Boolean = false,
    val selectedWeek: Int = 1,
    val currentWeek: Int = 1,
    val maxWeek: Int = 18,
    val semesterStartMillis: Long = 0L,
    val semesterName: String = "",
    val studentName: String = "",
    val studentNo: String = "",
    val className: String = "",
    val lastSyncMillis: Long = 0L,
    val themeMode: Int = 0,
    val message: String? = null,
    val loginError: String? = null,
    // 多账号
    val savedAccounts: List<SavedAccount> = emptyList(),
    /** 正在登录的学号，用于在快捷账号卡片上显示进度 */
    val loggingAccountId: String? = null,
    // 远程更新
    val updateChecking: Boolean = false,
    val updateInfo: UpdateInfo? = null,
    val updateDialogVisible: Boolean = false,
    val updateDownloading: Boolean = false,
    val updateProgress: Int = 0
)

/**
 * 课表 ViewModel：登录、刷新、周切换、设置等全部操作都经过这里。
 */
class TimetableViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ZhiXingApp
    private val repo = app.repository
    private val prefs = app.prefs

    private val _state = MutableStateFlow(TimetableUiState())
    val state: StateFlow<TimetableUiState> = _state.asStateFlow()

    /** 防止重复同步 */
    private var syncing = false

    /** 更新检查/下载任务 */
    private var updateJob: Job? = null

    init {
        val startMs = prefs.semesterStart
        val startDate = millisToDate(startMs)
        val currentWeek = if (startDate != null) WeekUtils.weekOf(startDate) else 1

        _state.value = TimetableUiState(
            isLoggedIn = prefs.hasCredentials(),
            semesterStartMillis = startMs,
            semesterName = prefs.semesterName,
            studentName = prefs.studentName,
            studentNo = prefs.username,
            className = prefs.className,
            currentWeek = currentWeek,
            selectedWeek = currentWeek.coerceAtLeast(1),
            lastSyncMillis = prefs.lastSync,
            themeMode = prefs.themeMode,
            savedAccounts = prefs.accounts()
        )

        // 数据库变化实时刷新界面
        viewModelScope.launch {
            repo.observeCourses().collect { list ->
                val items = list.map { it.toItem() }
                _state.update { state ->
                    val maxWeek = maxOf(
                        19,
                        items.flatMap { it.weeks }.maxOrNull() ?: 0,
                        state.currentWeek + 2
                    )
                    state.copy(
                        courses = items,
                        maxWeek = maxWeek,
                        selectedWeek = state.selectedWeek.coerceIn(1, maxWeek)
                    )
                }
            }
        }

        // 已保存账号且长时间未同步时，静默刷新一次
        val stale = prefs.lastSync == 0L ||
            System.currentTimeMillis() - prefs.lastSync > 6 * 60 * 60 * 1000L
        if (prefs.hasCredentials() && stale) {
            refresh(silent = true)
        }

        // 每次启动静默检查一次更新（有新版本才弹窗）
        if (prefs.hasCredentials()) {
            checkUpdate(manual = false)
        }
    }

    /* ------------------------------------------------------------ 远程更新 */

    /** 检查远程更新；manual=true 时无论结果如何都给提示 */
    fun checkUpdate(manual: Boolean = true) {
        if (_state.value.updateChecking || _state.value.updateDownloading) return
        updateJob?.cancel()
        updateJob = viewModelScope.launch {
            _state.update { it.copy(updateChecking = true) }
            try {
                val info = withContext(Dispatchers.IO) {
                    UpdateChecker.fetch(BuildConfig.UPDATE_MANIFEST_URL)
                }
                if (UpdateChecker.isNewer(info.version, BuildConfig.VERSION_NAME)) {
                    _state.update {
                        it.copy(
                            updateChecking = false,
                            updateInfo = info,
                            updateDialogVisible = true
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            updateChecking = false,
                            message = if (manual) "已是最新版本 v${BuildConfig.VERSION_NAME}" else null
                        )
                    }
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        updateChecking = false,
                        message = if (manual) "检查更新失败：${e.message ?: "网络异常"}" else null
                    )
                }
            }
        }
    }

    /** 下载更新包 → 改名 APK → 拉起系统安装器 */
    fun startUpdate() {
        val info = _state.value.updateInfo ?: return
        if (_state.value.updateDownloading) return
        viewModelScope.launch {
            _state.update { it.copy(updateDownloading = true, updateProgress = 0) }
            try {
                val apk = UpdateInstaller.download(getApplication(), info.downloadUrl) { percent ->
                    _state.update { it.copy(updateProgress = percent) }
                }
                val launched = UpdateInstaller.install(getApplication(), apk)
                _state.update {
                    it.copy(
                        updateDownloading = false,
                        updateDialogVisible = false,
                        message = if (launched) {
                            "安装包已就绪，请在系统弹窗里确认安装"
                        } else {
                            "请先允许「安装未知应用」，然后回到 App 重新点击更新"
                        }
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        updateDownloading = false,
                        message = "下载更新失败：${e.message ?: "网络异常"}"
                    )
                }
            }
        }
    }

    fun dismissUpdateDialog() {
        _state.update { it.copy(updateDialogVisible = false) }
    }

    /** 登录并同步课表 */
    fun login(username: String, password: String) {
        if (syncing) return
        syncing = true
        viewModelScope.launch {
            _state.update {
                it.copy(
                    isRefreshing = true,
                    loginError = null,
                    message = null,
                    loggingAccountId = username
                )
            }
            try {
                val result = repo.sync(username, password)
                applySyncResult(result)
                _state.update {
                    it.copy(
                        isLoggedIn = true,
                        isRefreshing = false,
                        loggingAccountId = null,
                        savedAccounts = prefs.accounts(),
                        message = "课表已同步，共 ${result.courses.size} 节课"
                    )
                }
            } catch (e: SyncException) {
                _state.update {
                    it.copy(isRefreshing = false, loggingAccountId = null, loginError = e.message)
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        loggingAccountId = null,
                        loginError = "登录失败：${e.message ?: "未知错误"}"
                    )
                }
            } finally {
                syncing = false
            }
        }
    }

    /** 首页快捷登录：直接用已保存的账号登录教务系统 */
    fun quickLogin(account: SavedAccount) {
        if (syncing) return
        prefs.switchAccount(account)
        _state.update {
            it.copy(
                studentName = account.name,
                studentNo = account.studentId,
                className = account.className,
                savedAccounts = prefs.accounts()
            )
        }
        login(account.studentId, account.password)
    }

    /** 移除本机保存的账号（不影响当前登录态） */
    fun removeAccount(studentId: String) {
        prefs.removeAccount(studentId)
        _state.update { it.copy(savedAccounts = prefs.accounts()) }
    }

    /** 下拉刷新：用已保存的账号重新拉取课表 */
    fun refresh(silent: Boolean = false) {
        if (syncing || !prefs.hasCredentials()) return
        syncing = true
        viewModelScope.launch {
            _state.update { it.copy(isRefreshing = true) }
            try {
                val result = repo.sync(prefs.username, prefs.password)
                applySyncResult(result)
                _state.update {
                    it.copy(
                        isLoggedIn = true,
                        isRefreshing = false,
                        message = if (silent) null else "课表已更新"
                    )
                }
            } catch (e: SyncException) {
                _state.update {
                    it.copy(isRefreshing = false, message = if (silent) null else e.message)
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        message = if (silent) null else "同步失败：${e.message ?: "未知错误"}"
                    )
                }
            } finally {
                syncing = false
            }
        }
    }

    /** 同步成功后同步界面状态 */
    private fun applySyncResult(result: TimetableFetchResult) {
        val startDate = millisToDate(prefs.semesterStart)
        val currentWeek = if (startDate != null) WeekUtils.weekOf(startDate) else 1
        _state.update { state ->
            state.copy(
                isLoggedIn = true,
                semesterStartMillis = prefs.semesterStart,
                semesterName = prefs.semesterName,
                studentName = prefs.studentName,
                studentNo = prefs.username,
                className = prefs.className,
                currentWeek = currentWeek,
                selectedWeek = currentWeek.coerceIn(1, maxOf(1, state.maxWeek)),
                lastSyncMillis = prefs.lastSync
            )
        }
    }

    fun selectWeek(week: Int) {
        _state.update { it.copy(selectedWeek = week.coerceIn(1, it.maxWeek)) }
    }

    fun goToday() {
        _state.update { it.copy(selectedWeek = it.currentWeek.coerceIn(1, it.maxWeek)) }
    }

    /** 设置开学第一周周一的日期 */
    fun setSemesterStart(date: LocalDate) {
        val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val millis = monday.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        prefs.semesterStart = millis
        val currentWeek = WeekUtils.weekOf(monday).coerceAtLeast(1)
        _state.update {
            it.copy(
                semesterStartMillis = millis,
                currentWeek = currentWeek,
                selectedWeek = currentWeek,
                message = "开学日期已更新"
            )
        }
    }

    fun setThemeMode(mode: Int) {
        prefs.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    /** 清空本地课表缓存 */
    fun clearCache() {
        viewModelScope.launch {
            repo.clearCache()
            _state.update { it.copy(message = "课表缓存已清空") }
        }
    }

    /** 退出登录 */
    fun logout() {
        repo.logout()
        _state.update {
            it.copy(
                isLoggedIn = false,
                studentName = "",
                studentNo = "",
                className = "",
                semesterName = "",
                loginError = null,
                message = null,
                loggingAccountId = null,
                savedAccounts = prefs.accounts()
            )
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun clearLoginError() {
        _state.update { it.copy(loginError = null) }
    }

    private fun CourseEntity.toItem(): CourseItem = CourseItem(
        id = id,
        name = name,
        teacher = teacher,
        room = room,
        campus = campus,
        dayOfWeek = dayOfWeek,
        startSection = startSection,
        endSection = endSection,
        weeksRaw = weeksRaw,
        weeks = WeekUtils.csvToWeeks(weeks)
    )

    private fun millisToDate(millis: Long): LocalDate? {
        if (millis <= 0L) return null
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    }
}
