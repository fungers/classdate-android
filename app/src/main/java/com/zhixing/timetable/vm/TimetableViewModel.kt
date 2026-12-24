package com.zhixing.timetable.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zhixing.timetable.BuildConfig
import com.zhixing.timetable.SavedAccount
import com.zhixing.timetable.SyncException
import com.zhixing.timetable.ZhiXingApp
import com.zhixing.timetable.data.CourseEntity
import com.zhixing.timetable.network.JwglErrorCode
import com.zhixing.timetable.network.TimetableFetchResult
import com.zhixing.timetable.network.UpdateChecker
import com.zhixing.timetable.notification.ClassReminder
import com.zhixing.timetable.notification.ClassReminderScheduler
import com.zhixing.timetable.util.SectionTime
import com.zhixing.timetable.util.SectionTimes
import com.zhixing.timetable.util.ServerWindow
import com.zhixing.timetable.network.UpdateInfo
import com.zhixing.timetable.sync.TimetableUpdateRecord
import com.zhixing.timetable.update.UpdateInstaller
import com.zhixing.timetable.util.WeekUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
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
    val ownerId: String = "",
    val name: String,
    val teacher: String,
    val room: String,
    val campus: String,
    val dayOfWeek: Int,
    val startSection: Int,
    val endSection: Int,
    val weeksRaw: String,
    val weeks: List<Int>,
    /** true = 手动添加的课，详情里可以删 */
    val isLocal: Boolean = false,
    val customStartTime: String = "",
    val customEndTime: String = "",
    val isEvent: Boolean = false
)

/** 点空白格添加课程时提交的内容 */
data class NewCourseInput(
    val editingId: Long? = null,
    val editingOwnerId: String = "",
    val name: String,
    val room: String,
    val teacher: String,
    val dayOfWeek: Int,
    val startSection: Int,
    val endSection: Int,
    val weeksRaw: String,
    val customStartTime: String = "",
    val customEndTime: String = "",
    val isEvent: Boolean = false
)

/** 跳转至修改教务密码页面时的上下文信息 */
data class PasswordChangePrompt(
    val studentId: String = "",
    val studentName: String = "",
    val oldPassword: String = "",
    val reason: String = "",
    val sfcyxmmkl: String = "1",
    val minLength: Int = 8,
    val maxLength: Int = 16,
    val fromLogin: Boolean = false
)

/** 同步课表时被教务拦截的弹窗状态 */
data class SyncBlockDialogState(
    val title: String,
    val message: String,
    val code: JwglErrorCode,
    val passwordPrompt: PasswordChangePrompt? = null
)

/** 课表页面的整体状态 */
data class TimetableUiState(
    val courses: List<CourseItem> = emptyList(),
    /** 当前账号的课表变更记录，新的在前；一次同步里的多条变更都保留 */
    val updateRecords: List<TimetableUpdateRecord> = emptyList(),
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
    val loginErrorCode: JwglErrorCode? = null,
    val loginPasswordPrompt: PasswordChangePrompt? = null,
    val syncBlockDialog: SyncBlockDialogState? = null,
    // 应用内直连教务修改密码
    val changePasswordVisible: Boolean = false,
    val changePasswordPrompt: PasswordChangePrompt = PasswordChangePrompt(),
    val changePasswordBusy: Boolean = false,
    val changePasswordStage: String = "",
    val changePasswordError: String? = null,
    // 多账号
    val savedAccounts: List<SavedAccount> = emptyList(),
    /** 当前展示课表的账号学号 */
    val currentAccountId: String = "",
    /** 正在添加新账号（显示登录页表单） */
    val addingAccount: Boolean = false,
    /** 正在更新当前账号的教务密码 */
    val passwordUpdateMode: Boolean = false,
    /** 正在登录的学号，用于在快捷账号卡片上显示进度 */
    val loggingAccountId: String? = null,
    // 远程更新
    val autoCheckUpdate: Boolean = false,
    val updateChecking: Boolean = false,
    val updateInfo: UpdateInfo? = null,
    val updateDialogVisible: Boolean = false,
    val updateDownloading: Boolean = false,
    val updateProgress: Int = 0,
    // 课表外观与显示范围
    val showSaturday: Boolean = true,
    val showSunday: Boolean = true,
    /** 其他周的课程也用浅色卡片显示 */
    val showOtherWeek: Boolean = false,
    /** 各节课的起止时间 */
    val sectionTimes: List<SectionTime> = SectionTimes.DEFAULT,
    /** 字体大小倍数（1.0 标准 / 1.1 大 / 1.25 特大） */
    val fontScale: Float = 1.1f,
    /** 上课前提醒开关 */
    val reminderEnabled: Boolean = true,
    /** 上课前提前提醒分钟数（10 / 15 / 20 / 30） */
    val reminderLeadMinutes: Int = 20,
    /** 流体云文案风格：0 倒计时 / 1 上下课时间 */
    val reminderStyle: Int = 0,
    /** 当前已保存的学工系统账号（用于设置页展示状态） */
    val xgxtUsername: String = ""
) {

    /** 当前需要画出来的星期列（1..7，按设置隐藏周六/周日） */
    val visibleDays: List<Int>
        get() = (1..7).filter { day ->
            when (day) {
                6 -> showSaturday
                7 -> showSunday
                else -> true
            }
        }
}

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

    /** 当前同步任务，切换账号时取消，避免旧账号的结果回写界面 */
    private var syncJob: Job? = null

    /** 当前账号的课表来源（Room 按 ownerId 分开查） */
    private val accountId = MutableStateFlow(prefs.username.trim())

    /** 最近一次的课程实体列表，改作息/开关提醒时用来重排闹钟 */
    private var latestCourses: List<CourseEntity> = emptyList()

    /** 更新检查/下载任务 */
    private var updateJob: Job? = null

    init {
        val startMs = prefs.semesterStart
        val startDate = millisToDate(startMs)
        val currentWeek = if (startDate != null) WeekUtils.weekOf(startDate) else 1

        _state.value = TimetableUiState(
            updateRecords = app.updateLog.load(prefs.username.trim()),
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
            savedAccounts = prefs.accounts(),
            currentAccountId = prefs.username.trim(),
            showSaturday = prefs.showSaturday,
            showSunday = prefs.showSunday,
            showOtherWeek = prefs.showOtherWeek,
            sectionTimes = prefs.sectionTimes,
            fontScale = prefs.fontScale,
            reminderEnabled = prefs.reminderEnabled,
            reminderLeadMinutes = prefs.reminderLeadMinutes,
            reminderStyle = prefs.reminderStyle,
            autoCheckUpdate = prefs.autoCheckUpdate,
            xgxtUsername = prefs.xgxtUsername
        )

        // 数据库变化实时刷新界面（只看当前账号那一份）
        viewModelScope.launch {
            accountId.flatMapLatest { id -> repo.observeCourses(id) }.collect { list ->
                latestCourses = list
                // 课表一变就重排上课提醒（切账号、刷新、改作息都会走到这）
                // 先显示本地课表，提醒排程不阻塞首屏。
                val owner = accountId.value
                viewModelScope.launch(Dispatchers.IO) {
                    synchronized(ClassReminderScheduler) {
                        if (prefs.username.trim() == owner && latestCourses === list) {
                            ClassReminderScheduler.reschedule(app, prefs, list)
                        }
                    }
                }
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

        // 老版本的整表缓存归属到当前账号
        viewModelScope.launch { repo.adoptLegacyRows() }

        // 后台同步完成只更新资料，不把用户正在查看的周次跳回本周。
        viewModelScope.launch {
            repo.syncUpdates.collect { owner ->
                if (owner == accountId.value && owner == prefs.username.trim()) {
                    _state.update { it.copy(lastSyncMillis = prefs.lastSync,
                        studentName = prefs.studentName, className = prefs.className,
                        semesterName = prefs.semesterName, semesterStartMillis = prefs.semesterStart,
                        updateRecords = app.updateLog.load(owner)) }
                }
            }
        }

        // 仅在用户开启「自动检测更新」时，启动才静默检查更新（默认关闭）
        if (prefs.hasCredentials() && prefs.autoCheckUpdate) {
            checkUpdate(manual = false)
        }
    }

    /* ------------------------------------------------------------ 远程更新 */

    /** 开关启动自动检测更新；关闭后不自动弹更新提示，但侧边栏与设置仍可手动检查 */
    fun setAutoCheckUpdate(enabled: Boolean) {
        prefs.autoCheckUpdate = enabled
        _state.update {
            it.copy(
                autoCheckUpdate = enabled,
                message = if (enabled) "自动检测更新已打开" else "自动检测更新已关闭"
            )
        }
    }

    /** 检查远程更新；manual=true 时无论结果如何都给提示 */
    fun checkUpdate(manual: Boolean = true) {
        if (_state.value.updateChecking || _state.value.updateDownloading) return
        // 自动检查：默认关闭，且今天已关过一次弹窗时不再打扰（手动点「检查更新」照常查）
        if (!shouldCheckUpdate(manual, prefs.autoCheckUpdate, prefs.updatePromptDate, todayKey())) return
        updateJob?.cancel()
        updateJob = viewModelScope.launch {
            _state.update { it.copy(updateChecking = true) }
            try {
                val info = withContext(Dispatchers.IO) {
                    UpdateChecker.fetchWithFallback(BuildConfig.UPDATE_MANIFEST_URL)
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

    /** 由「关于」页面等外部入口直接打开指定版本的更新确认弹窗 */
    fun promptUpdate(info: UpdateInfo) {
        if (_state.value.updateDownloading) {
            _state.update { it.copy(updateDialogVisible = true) }
            return
        }
        _state.update {
            it.copy(
                updateInfo = info,
                updateDialogVisible = true
            )
        }
    }

    /** 先要安装权限 → 下载更新包 → 改名 APK → 拉起系统安装器 */
    fun startUpdate() {
        val info = _state.value.updateInfo ?: return
        runUpdateDownload(errorPrefix = "下载更新失败") { info }
    }

    /** 改走 OSS 备用更新源拉取清单并下载安装 */
    fun startBackupUpdate() {
        if (BuildConfig.UPDATE_MANIFEST_URL.isBlank()) {
            _state.update { it.copy(message = "未配置备用更新源") }
            return
        }
        runUpdateDownload(errorPrefix = "备用更新失败") {
            val backup = UpdateChecker.fetch(BuildConfig.UPDATE_MANIFEST_URL)
            if (!UpdateChecker.isNewer(backup.version, BuildConfig.VERSION_NAME)) {
                error("备用更新源暂未同步到新版本（当前为 v${backup.version}）")
            }
            _state.update { it.copy(updateInfo = backup) }
            backup
        }
    }

    private fun runUpdateDownload(errorPrefix: String, resolveInfo: suspend () -> UpdateInfo) {
        if (_state.value.updateDownloading) return
        // 没「安装未知应用」权限就先跳授权页，权限拿到了再回来点，别先下大包
        if (!UpdateInstaller.ensureInstallPermission(getApplication())) {
            _state.update {
                it.copy(
                    message = "先允许本应用「安装未知应用」，回来再点更新就开始下载"
                )
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(updateDownloading = true, updateProgress = 0) }
            try {
                val target = withContext(Dispatchers.IO) { resolveInfo() }
                val apk = UpdateInstaller.download(
                    getApplication(),
                    target.downloadUrl,
                    target.version
                ) { percent ->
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
                        message = "$errorPrefix：${e.message ?: "网络异常"}"
                    )
                }
            }
        }
    }

    fun dismissUpdateDialog() {
        // 今天已经提示过了，同一天别再弹
        prefs.updatePromptDate = todayKey()
        _state.update { it.copy(updateDialogVisible = false) }
    }

    private fun todayKey(): String =
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    /** 登录并同步课表 */
    fun login(username: String, password: String) {
        if (syncing) return
        val updatingPassword = _state.value.passwordUpdateMode
        // 教务凌晨关服务器，登录同样受限，省得拿着账号密码反复试
        if (ServerWindow.isClosed()) {
            _state.update { it.copy(loginError = ServerWindow.CLOSED_MESSAGE) }
            return
        }
        syncing = true
        syncJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isRefreshing = true,
                    loginError = null,
                    loginErrorCode = null,
                    loginPasswordPrompt = null,
                    message = null,
                    loggingAccountId = username
                )
            }
            try {
                val result = repo.sync(username, password)
                applySyncResult(result)
                accountId.value = username.trim()
                _state.update {
                    it.copy(
                        isLoggedIn = true,
                        addingAccount = false,
                        passwordUpdateMode = false,
                        isRefreshing = false,
                        loggingAccountId = null,
                        loginErrorCode = null,
                        loginPasswordPrompt = null,
                        currentAccountId = username.trim(),
                        savedAccounts = prefs.accounts(),
                        message = if (updatingPassword) {
                            "教务密码已更新，课表已同步"
                        } else {
                            "课表已同步，共 ${result.courses.size} 节课"
                        }
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: SyncException) {
                val prompt = if (e.code == JwglErrorCode.PASSWORD_CHANGE_REQUIRED) {
                    val info = e.passwordReset
                    PasswordChangePrompt(
                        studentId = info?.username?.takeIf { it.isNotBlank() } ?: username.trim(),
                        studentName = info?.studentName.orEmpty(),
                        oldPassword = password,
                        reason = info?.reason.orEmpty(),
                        sfcyxmmkl = info?.sfcyxmmkl ?: "1",
                        minLength = info?.minLength ?: 8,
                        maxLength = info?.maxLength ?: 16,
                        fromLogin = true
                    )
                } else {
                    null
                }
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        loggingAccountId = null,
                        loginError = e.message,
                        loginErrorCode = e.code,
                        loginPasswordPrompt = prompt
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isRefreshing = false,
                        loggingAccountId = null,
                        loginError = "登录失败：${e.message ?: "未知错误"}",
                        loginErrorCode = null,
                        loginPasswordPrompt = null
                    )
                }
            } finally {
                syncing = false
            }
        }
    }

    /**
     * 首页切换账号：先把该账号的缓存课表显示出来（瞬时），再后台静默刷新。
     * 账号本身是教务系统账号，已经登录过一次，切换时不用重新输入密码。
     */
    fun switchAccount(account: SavedAccount) {
        if (account.studentId == _state.value.currentAccountId) return
        // 取消上一个账号还在跑的同步，避免旧结果回写到新账号界面
        syncJob?.cancel()
        syncing = false

        prefs.switchAccount(account)
        accountId.value = account.studentId
        _state.update {
            it.copy(
                isLoggedIn = true,
                addingAccount = false,
                passwordUpdateMode = false,
                studentName = account.name,
                studentNo = account.studentId,
                className = account.className,
                currentAccountId = account.studentId,
                savedAccounts = prefs.accounts(),
                updateRecords = app.updateLog.load(account.studentId),
                selectedWeek = it.currentWeek.coerceIn(1, it.maxWeek),
                loginError = null,
                loginErrorCode = null,
                loginPasswordPrompt = null,
                syncBlockDialog = null,
                changePasswordVisible = false,
                message = "已切换到 ${account.name.ifBlank { account.studentId }}"
            )
        }
        // 没有缓存的账号要等首次同步，失败时得让用户看到提示
        viewModelScope.launch {
            val cached = repo.hasCache(account.studentId)
            refresh(silent = cached)
        }
    }

    /** 打开登录页添加第二个账号（不退出当前账号） */
    fun startAddAccount() {
        _state.update {
            it.copy(
                addingAccount = true,
                passwordUpdateMode = false,
                loginError = null,
                loginErrorCode = null,
                loginPasswordPrompt = null
            )
        }
    }

    /** 验证并更新当前账号的教务密码，成功后继续同步课表 */
    fun startPasswordUpdate() {
        if (!_state.value.isLoggedIn || _state.value.currentAccountId.isBlank()) {
            _state.update { it.copy(message = "请先登录教务账号") }
            return
        }
        _state.update {
            it.copy(
                addingAccount = true,
                passwordUpdateMode = true,
                loginError = null,
                loginErrorCode = null,
                loginPasswordPrompt = null
            )
        }
    }

    fun cancelAddAccount() {
        _state.update {
            it.copy(
                addingAccount = false,
                passwordUpdateMode = false,
                loginError = null,
                loginErrorCode = null,
                loginPasswordPrompt = null
            )
        }
    }

    fun dismissSyncBlockDialog() {
        _state.update { it.copy(syncBlockDialog = null) }
    }

    /** 打开应用内「修改教务密码」页面，自动补全学号、姓名与本机保存的原密码 */
    fun openChangePassword(prompt: PasswordChangePrompt? = null) {
        val current = _state.value
        val studentId = prompt?.studentId?.takeIf { it.isNotBlank() }
            ?: current.studentNo.ifBlank { current.currentAccountId }
        val studentName = prompt?.studentName?.takeIf { it.isNotBlank() }
            ?: if (studentId.isNotBlank() && studentId == current.studentNo) current.studentName else ""
        val oldPassword = prompt?.oldPassword?.takeIf { it.isNotBlank() }
            ?: repo.savedPasswordFor(studentId)
        val merged = (prompt ?: PasswordChangePrompt()).copy(
            studentId = studentId,
            studentName = studentName,
            oldPassword = oldPassword
        )
        _state.update {
            it.copy(
                syncBlockDialog = null,
                changePasswordVisible = true,
                changePasswordPrompt = merged,
                changePasswordBusy = false,
                changePasswordStage = "",
                changePasswordError = null
            )
        }
    }

    fun closeChangePassword() {
        if (_state.value.changePasswordBusy) return
        _state.update {
            it.copy(
                changePasswordVisible = false,
                changePasswordError = null,
                changePasswordStage = "",
                changePasswordPrompt = PasswordChangePrompt()
            )
        }
    }

    fun clearChangePasswordError() {
        _state.update { it.copy(changePasswordError = null) }
    }

    /** 提交直连教务改密并自动重新同步课表 */
    fun submitChangePassword(studentId: String, oldPassword: String, newPassword: String) {
        if (_state.value.changePasswordBusy || syncing) return
        if (ServerWindow.isClosed()) {
            _state.update { it.copy(changePasswordError = ServerWindow.CLOSED_MESSAGE) }
            return
        }
        val account = studentId.trim()
        syncing = true
        syncJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    changePasswordBusy = true,
                    changePasswordStage = "正在验证教务账号…",
                    changePasswordError = null
                )
            }
            try {
                val outcome = repo.changePasswordAndSync(account, oldPassword, newPassword) { stage ->
                    val label = when (stage) {
                        "login" -> "正在验证教务账号…"
                        "submit" -> "正在提交新密码…"
                        "sync" -> "密码已更新，正在同步课表…"
                        else -> "正在处理…"
                    }
                    _state.update { it.copy(changePasswordStage = label) }
                }
                if (outcome.synced && outcome.fetchResult != null) {
                    applySyncResult(outcome.fetchResult)
                    accountId.value = account
                    _state.update {
                        it.copy(
                            isLoggedIn = true,
                            addingAccount = false,
                            passwordUpdateMode = false,
                            changePasswordVisible = false,
                            changePasswordBusy = false,
                            changePasswordStage = "",
                            changePasswordError = null,
                            changePasswordPrompt = PasswordChangePrompt(),
                            loginError = null,
                            loginErrorCode = null,
                            loginPasswordPrompt = null,
                            currentAccountId = account,
                            savedAccounts = prefs.accounts(),
                            message = outcome.message
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            changePasswordVisible = false,
                            changePasswordBusy = false,
                            changePasswordStage = "",
                            changePasswordError = null,
                            changePasswordPrompt = PasswordChangePrompt(),
                            savedAccounts = prefs.accounts(),
                            message = outcome.message
                        )
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: SyncException) {
                _state.update {
                    it.copy(
                        changePasswordBusy = false,
                        changePasswordStage = "",
                        changePasswordError = e.message
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        changePasswordBusy = false,
                        changePasswordStage = "",
                        changePasswordError = e.message ?: "修改密码失败，请稍后再试"
                    )
                }
            } finally {
                syncing = false
            }
        }
    }

    /** 移除本机保存的账号（不影响当前登录态） */
    fun removeAccount(studentId: String) {
        val target = studentId.trim()
        prefs.removeAccount(target)
        val isCurrent = target == _state.value.currentAccountId
        viewModelScope.launch(Dispatchers.IO) {
            app.gradeCache.remove(target)
            app.updateLog.remove(target)
            if (!isCurrent) {
                repo.clearCache(target)
                prefs.clearAccountMeta(target)
                app.getSharedPreferences("grade_sync", android.content.Context.MODE_PRIVATE)
                    .edit().remove(target).apply()
                app.getSharedPreferences("daily_sync_summary", android.content.Context.MODE_PRIVATE)
                    .edit().remove(target).apply()
            }
        }
        _state.update { it.copy(savedAccounts = prefs.accounts()) }
    }

    /** 刷新：用当前账号重新拉取课表 */
    fun refresh(silent: Boolean = false) {
        if (syncing || !prefs.hasCredentials()) return
        // 凌晨 0-6 点教务关服务器，别让用户在那儿等超时，直接说明情况
        if (ServerWindow.isClosed()) {
            _state.update { it.copy(isRefreshing = false, message = ServerWindow.CLOSED_MESSAGE) }
            return
        }
        syncing = true
        syncJob = viewModelScope.launch {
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
                if (silent) {
                    _state.update { it.copy(isRefreshing = false) }
                } else {
                    val dialog = when (e.code) {
                        JwglErrorCode.PASSWORD_CHANGE_REQUIRED -> {
                            val info = e.passwordReset
                            val sid = info?.username?.takeIf { it.isNotBlank() } ?: prefs.username.trim()
                            val content = if (!info?.reason.isNullOrBlank()) {
                                "${info!!.reason}\n\n你可以直接在应用内修改教务密码，改完后会自动同步最新课表。"
                            } else {
                                "${e.message}\n\n你可以直接在应用内修改教务密码，改完后会自动同步最新课表。"
                            }
                            SyncBlockDialogState(
                                title = "教务密码需要更新",
                                message = content,
                                code = e.code,
                                passwordPrompt = PasswordChangePrompt(
                                    studentId = sid,
                                    studentName = info?.studentName?.takeIf { it.isNotBlank() } ?: prefs.studentName,
                                    oldPassword = repo.savedPasswordFor(sid),
                                    reason = info?.reason.orEmpty(),
                                    sfcyxmmkl = info?.sfcyxmmkl ?: "1",
                                    minLength = info?.minLength ?: 8,
                                    maxLength = info?.maxLength ?: 16,
                                    fromLogin = false
                                )
                            )
                        }
                        JwglErrorCode.EVALUATION_REQUIRED -> SyncBlockDialogState(
                            title = "需先完成教务评教",
                            message = e.message ?: "请先打开教务网页完成评教并提交后再试",
                            code = e.code
                        )
                        JwglErrorCode.ACCOUNT_ACTION_REQUIRED -> SyncBlockDialogState(
                            title = "需先处理教务提示",
                            message = e.message ?: "请先打开教务网页按提示处理后再试",
                            code = e.code
                        )
                        JwglErrorCode.JWGL_BLOCKED -> SyncBlockDialogState(
                            title = "教务访问受限",
                            message = e.message ?: "请先打开教务网页确认账号状态后再试",
                            code = e.code
                        )
                        else -> null
                    }
                    _state.update {
                        it.copy(
                            isRefreshing = false,
                            syncBlockDialog = dialog ?: it.syncBlockDialog,
                            message = if (dialog == null) e.message else null
                        )
                    }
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
                currentAccountId = prefs.username.trim(),
                currentWeek = currentWeek,
                selectedWeek = currentWeek.coerceIn(1, maxOf(1, state.maxWeek)),
                lastSyncMillis = prefs.lastSync,
                updateRecords = app.updateLog.load(prefs.username.trim())
            )
        }
    }

    fun selectWeek(week: Int) {
        _state.update { it.copy(selectedWeek = week.coerceIn(1, it.maxWeek)) }
    }

    fun goToday() {
        _state.update { it.copy(selectedWeek = it.currentWeek.coerceIn(1, it.maxWeek)) }
    }

    /** 设置开学第一周周一的日期，并同步重排上课提醒 */
    fun setSemesterStart(date: LocalDate) {
        val monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val millis = monday.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        prefs.semesterStart = millis
        val currentWeek = WeekUtils.weekOf(monday).coerceAtLeast(1)
        rescheduleRemindersAsync()
        _state.update {
            it.copy(
                semesterStartMillis = millis,
                currentWeek = currentWeek,
                selectedWeek = currentWeek,
                message = "开学日期已更新"
            )
        }
    }

    private fun rescheduleRemindersAsync() {
        val owner = prefs.username.trim()
        val snapshot = latestCourses
        viewModelScope.launch(Dispatchers.IO) {
            synchronized(ClassReminderScheduler) {
                if (prefs.username.trim() == owner) {
                    ClassReminderScheduler.reschedule(app, prefs, snapshot)
                }
            }
        }
    }

    fun setThemeMode(mode: Int) {
        prefs.themeMode = mode
        _state.update { it.copy(themeMode = mode) }
    }

    fun setShowSaturday(enabled: Boolean) {
        prefs.showSaturday = enabled
        _state.update { it.copy(showSaturday = enabled) }
    }

    fun setShowSunday(enabled: Boolean) {
        prefs.showSunday = enabled
        _state.update { it.copy(showSunday = enabled) }
    }

    /** 打开后其他周的课程以浅色卡片叠在课表里，关闭则只看所选周 */
    fun setShowOtherWeek(enabled: Boolean) {
        prefs.showOtherWeek = enabled
        _state.update { it.copy(showOtherWeek = enabled) }
    }

    /** 保存用户改过的上课时间 */
    fun setSectionTimes(times: List<SectionTime>) {
        val valid = times.filter { SectionTimes.isValid(it.start) && SectionTimes.isValid(it.end) }
        if (valid.isEmpty()) {
            _state.update { it.copy(message = "时间格式不对，要写成 08:00 这样") }
            return
        }
        prefs.sectionTimes = valid
        // 作息时间改了，上课提醒的时间点也跟着变
        rescheduleRemindersAsync()
        _state.update { it.copy(sectionTimes = valid, message = "上课时间已更新") }
    }

    /** 调整整体字体大小 */
    fun setFontScale(scale: Float) {
        prefs.fontScale = scale
        _state.update { it.copy(fontScale = scale) }
    }

    /** 上课提醒开关：关掉就把排好的闹钟全部撤掉 */
    fun setReminderEnabled(enabled: Boolean) {
        prefs.reminderEnabled = enabled
        rescheduleRemindersAsync()
        _state.update {
            it.copy(
                reminderEnabled = enabled,
                message = if (enabled) "上课提醒已打开" else "上课提醒已关闭"
            )
        }
    }

    /** 设置上课前提前提醒分钟数（10 / 15 / 20 / 30），立即重排闹钟 */
    fun setReminderLeadMinutes(minutes: Int) {
        prefs.reminderLeadMinutes = minutes
        val applied = prefs.reminderLeadMinutes
        rescheduleRemindersAsync()
        _state.update {
            it.copy(
                reminderLeadMinutes = applied,
                message = "已改为课前 $applied 分钟提醒"
            )
        }
    }

    /** 切换流体云文案风格（倒计时 / 上下课时间），立即刷新当前活跃会话 */
    fun setReminderStyle(style: Int) {
        prefs.reminderStyle = style
        val applied = prefs.reminderStyle
        viewModelScope.launch(Dispatchers.IO) {
            synchronized(ClassReminderScheduler) {
                val session = com.zhixing.timetable.notification.LiveSessionStore(app).load()
                val now = System.currentTimeMillis()
                if (prefs.reminderEnabled && session != null && session.activeAt(now)) {
                    ClassReminder.postSession(app, session, now, silent = true)
                }
            }
        }
        _state.update {
            it.copy(
                reminderStyle = applied,
                message = if (applied == com.zhixing.timetable.AppPrefs.REMINDER_STYLE_ABSOLUTE) {
                    "流体云已切换为上下课时间"
                } else {
                    "流体云已切换为倒计时"
                }
            )
        }
    }

    /** 设置页刷新学工账号显示状态或清除学工账号 */
    fun refreshXgxtAccount() {
        _state.update { it.copy(xgxtUsername = prefs.xgxtUsername) }
    }

    fun clearXgxtAccount() {
        val oldUser = prefs.xgxtUsername.trim()
        prefs.clearXgxtCredentials()
        app.xgxtClient.clearSession()
        if (oldUser.isNotBlank()) {
            viewModelScope.launch(Dispatchers.IO) { app.xgxtCache.remove(oldUser) }
        }
        _state.update { it.copy(xgxtUsername = "", message = "已清除学工系统账号") }
    }

    /** 设置页的「测试通知」：马上弹一条，确认通知权限和胶囊样式都正常 */
    fun sendTestNotification() {
        if (!ClassReminder.canPostNotifications(app)) {
            _state.update {
                it.copy(message = "通知权限没开，先去系统设置里允许「智行课程表」发通知")
            }
            return
        }
        ClassReminder.showTestNotification(app)
        _state.update { it.copy(message = "测试通知已发出，看看状态栏和通知栏") }
    }

    /** 清空当前账号的本地课表缓存 */
    fun clearCache() {
        viewModelScope.launch {
            repo.clearCache(prefs.username.trim())
            _state.update { it.copy(message = "课表缓存已清空") }
        }
    }

    /** 退出登录 */
    fun logout() {
        syncJob?.cancel()
        syncing = false
        repo.logout()
        accountId.value = ""
        _state.update {
            it.copy(
                isLoggedIn = false,
                addingAccount = false,
                passwordUpdateMode = false,
                currentAccountId = "",
                courses = emptyList(),
                updateRecords = emptyList(),
                studentName = "",
                studentNo = "",
                className = "",
                semesterName = "",
                loginError = null,
                loginErrorCode = null,
                loginPasswordPrompt = null,
                syncBlockDialog = null,
                changePasswordVisible = false,
                changePasswordPrompt = PasswordChangePrompt(),
                message = null,
                loggingAccountId = null,
                savedAccounts = prefs.accounts()
            )
        }
    }

    /** 点空白格手动加课。周次写法和教务一样，支持「1-16周」「1-8周(单)」「1,3,5周」 */
    fun addCourse(input: NewCourseInput, onSaved: (Boolean) -> Unit) {
        fun reject(message: String) {
            _state.update { it.copy(message = message) }
            onSaved(false)
        }
        val owner = prefs.username.trim()
        val name = input.name.trim()
        if (input.editingId != null && input.editingOwnerId != owner) {
            reject("账号已切换，请重新打开后编辑")
            return
        }
        when {
            owner.isBlank() -> {
                reject("先登录教务账号，再添加课程")
                return
            }
            name.isBlank() -> {
                reject("名称得填一下")
                return
            }
            input.dayOfWeek !in 1..7 ||
                input.startSection !in 1..WeekUtils.TOTAL_SECTIONS ||
                input.endSection !in input.startSection..WeekUtils.TOTAL_SECTIONS -> {
                reject("节次不对，检查一下开始和结束节")
                return
            }
        }
        if (!com.zhixing.timetable.util.CourseTimeRules.validCustomRange(input.customStartTime, input.customEndTime)) {
            reject("请检查起止时间，结束时间应晚于开始时间")
            return
        }
        val weeks = WeekUtils.parseWeeks(input.weeksRaw)
        if (weeks.isEmpty()) {
            reject("周次没看懂，写成 1-16周 这样，单周就写 1-15周(单)")
            return
        }
        val weeksRaw = input.weeksRaw.trim().ifBlank { WeekUtils.weeksToCsv(weeks) + "周" }
        // 同一时段已经有课的话，格子里只显示一门，提前跟用户说清楚
        val clash = latestCourses.any {
            it.id != input.editingId && it.dayOfWeek == input.dayOfWeek &&
                it.startSection <= input.endSection && input.startSection <= it.endSection &&
                WeekUtils.csvToWeeks(it.weeks).any { week -> week in weeks }
        }
        viewModelScope.launch {
            val entity = CourseEntity(
                    id = input.editingId ?: 0L,
                    ownerId = owner,
                    name = name,
                    teacher = input.teacher.trim(),
                    room = input.room.trim(),
                    campus = "",
                    dayOfWeek = input.dayOfWeek,
                    startSection = input.startSection,
                    endSection = input.endSection,
                    weeksRaw = weeksRaw,
                    weeks = WeekUtils.weeksToCsv(weeks),
                    colorKey = "$name|${input.teacher.trim()}",
                    isLocal = true,
                    customStartTime = input.customStartTime,
                    customEndTime = input.customEndTime,
                    isEvent = input.isEvent
                )
            try {
                if (input.editingId == null) repo.addLocalCourse(entity)
                else if (!repo.updateLocalCourse(entity)) {
                    reject("这条手动记录已不存在，请刷新后重试")
                    return@launch
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                reject("保存失败，请重试")
                return@launch
            }
            _state.update {
                it.copy(
                    message = (if (input.editingId == null) "已添加：" else "已修改：") + name + if (clash) "（这个时段已有别的课，格子里只显示一门）" else ""
                )
            }
            onSaved(true)
        }
    }

    /** 删掉手动加的课（详情弹层里点删除） */
    fun deleteCourse(courseId: Long) {
        val owner = prefs.username.trim()
        viewModelScope.launch {
            repo.deleteLocalCourse(courseId, owner)
            _state.update { it.copy(message = "手动添加的内容已删除") }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun clearLoginError() {
        _state.update {
            it.copy(loginError = null, loginErrorCode = null, loginPasswordPrompt = null)
        }
    }

    private fun CourseEntity.toItem(): CourseItem = CourseItem(
        id = id,
        ownerId = ownerId,
        name = name,
        teacher = teacher,
        room = room,
        campus = campus,
        dayOfWeek = dayOfWeek,
        startSection = startSection,
        endSection = endSection,
        weeksRaw = weeksRaw,
        weeks = WeekUtils.csvToWeeks(weeks),
        isLocal = isLocal,
        customStartTime = customStartTime,
        customEndTime = customEndTime,
        isEvent = isEvent
    )

    private fun millisToDate(millis: Long): LocalDate? {
        if (millis <= 0L) return null
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    }

    companion object {
        /** 手动检查始终允许；自动检查仅在用户打开开关且当日未关过更新弹窗时执行。 */
        internal fun shouldCheckUpdate(
            manual: Boolean,
            autoEnabled: Boolean,
            lastPromptDate: String?,
            today: String
        ): Boolean = manual || (autoEnabled && lastPromptDate != today)
    }
}
