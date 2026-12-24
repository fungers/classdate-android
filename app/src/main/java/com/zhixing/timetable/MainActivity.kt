package com.zhixing.timetable

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.zhixing.timetable.ui.AccountNavigation
import com.zhixing.timetable.ui.ChangePasswordScreen
import com.zhixing.timetable.ui.LocalIsDarkTheme
import com.zhixing.timetable.ui.LoginScreen
import com.zhixing.timetable.ui.SlidePage
import com.zhixing.timetable.ui.TimetableScreen
import com.zhixing.timetable.ui.ZhiXingTheme
import com.zhixing.timetable.vm.TimetableViewModel

/**
 * 唯一 Activity：登录页与课表页根据登录状态切换。
 */
class MainActivity : ComponentActivity() {

    override fun onStart() {
        super.onStart()
        (application as ZhiXingApp).dailySync.onOpen()
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { com.zhixing.timetable.notification.ReminderRecovery.reload(applicationContext) }
                .onFailure { com.zhixing.timetable.notification.ReminderDiagnostics.record("foreground_reload_failed", it) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val viewModel: TimetableViewModel = viewModel()
            val state by viewModel.state.collectAsState()

            // 通知权限不在启动时索要：等用户在设置里打开「上课提醒」再申请

            ZhiXingTheme(themeMode = state.themeMode) {
                // 让状态栏/导航栏图标跟随 App 主题（深色时用浅色图标）
                val dark = LocalIsDarkTheme.current
                val view = LocalView.current
                SideEffect {
                    val window = (view.context as? Activity)?.window ?: return@SideEffect
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    // 按用户设置放大字号：只改 sp 的换算，不动 dp 布局
                    val base = LocalDensity.current
                    CompositionLocalProvider(
                        LocalDensity provides Density(
                            density = base.density,
                            fontScale = base.fontScale * state.fontScale
                        )
                    ) {
                    Box(Modifier.fillMaxSize()) {
                    AccountNavigation(
                        isLoggedIn = state.isLoggedIn,
                        addingAccount = state.addingAccount,
                        onCancel = viewModel::cancelAddAccount,
                        home = {
                        TimetableScreen(
                            state = state,
                            onSelectWeek = viewModel::selectWeek,
                            onToday = viewModel::goToday,
                            onRefresh = { viewModel.refresh() },
                            onSwitchAccount = viewModel::switchAccount,
                            onAddAccount = viewModel::startAddAccount,
                            onUpdatePassword = viewModel::startPasswordUpdate,
                            onOpenChangePassword = viewModel::openChangePassword,
                            onDismissSyncBlockDialog = viewModel::dismissSyncBlockDialog,
                            onSetSemesterStart = viewModel::setSemesterStart,
                            onClearCache = viewModel::clearCache,
                            onLogout = viewModel::logout,
                            onThemeChange = viewModel::setThemeMode,
                            onConsumeMessage = viewModel::consumeMessage,
                            onCheckUpdate = { viewModel.checkUpdate(manual = true) },
                            onAutoCheckUpdateChange = viewModel::setAutoCheckUpdate,
                            onStartUpdate = viewModel::startUpdate,
                            onStartBackupUpdate = viewModel::startBackupUpdate,
                            onPromptUpdate = viewModel::promptUpdate,
                            onDismissUpdate = viewModel::dismissUpdateDialog,
                            onShowSaturday = viewModel::setShowSaturday,
                            onShowSunday = viewModel::setShowSunday,
                            onShowOtherWeek = viewModel::setShowOtherWeek,
                            onSetSectionTimes = viewModel::setSectionTimes,
                            onFontScaleChange = viewModel::setFontScale,
                            onReminderChange = viewModel::setReminderEnabled,
                            onReminderLeadChange = viewModel::setReminderLeadMinutes,
                            onReminderStyleChange = viewModel::setReminderStyle,
                            onXgxtAccountChanged = viewModel::refreshXgxtAccount,
                            onClearXgxtAccount = viewModel::clearXgxtAccount,
                            onTestNotification = viewModel::sendTestNotification,
                            onAddCourse = viewModel::addCourse,
                            onDeleteCourse = viewModel::deleteCourse
                        )
                    },
                    login = {
                        LoginScreen(
                            state = state,
                            onLogin = viewModel::login,
                            onQuickLogin = viewModel::switchAccount,
                            onRemoveAccount = viewModel::removeAccount,
                            onClearError = viewModel::clearLoginError,
                            onOpenChangePassword = viewModel::openChangePassword,
                            onCancel = if (state.isLoggedIn) viewModel::cancelAddAccount else null
                        )
                    })

                    SlidePage(
                        visible = state.changePasswordVisible,
                        onClose = viewModel::closeChangePassword
                    ) {
                        ChangePasswordScreen(
                            state = state,
                            onBack = viewModel::closeChangePassword,
                            onSubmit = viewModel::submitChangePassword,
                            onClearError = viewModel::clearChangePasswordError
                        )
                    }
                    }
                    }
                }
            }
        }
    }
}
