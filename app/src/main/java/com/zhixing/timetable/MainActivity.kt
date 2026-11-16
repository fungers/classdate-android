package com.zhixing.timetable

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zhixing.timetable.ui.LocalIsDarkTheme
import com.zhixing.timetable.ui.LoginScreen
import com.zhixing.timetable.ui.TimetableScreen
import com.zhixing.timetable.ui.ZhiXingTheme
import com.zhixing.timetable.vm.TimetableViewModel

/**
 * 唯一 Activity：登录页与课表页根据登录状态切换。
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val viewModel: TimetableViewModel = viewModel()
            val state by viewModel.state.collectAsState()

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
                    if (state.isLoggedIn && !state.addingAccount) {
                        TimetableScreen(
                            state = state,
                            onSelectWeek = viewModel::selectWeek,
                            onToday = viewModel::goToday,
                            onRefresh = { viewModel.refresh() },
                            onSwitchAccount = viewModel::switchAccount,
                            onAddAccount = viewModel::startAddAccount,
                            onSetSemesterStart = viewModel::setSemesterStart,
                            onClearCache = viewModel::clearCache,
                            onLogout = viewModel::logout,
                            onThemeChange = viewModel::setThemeMode,
                            onConsumeMessage = viewModel::consumeMessage,
                            onCheckUpdate = { viewModel.checkUpdate(manual = true) },
                            onStartUpdate = viewModel::startUpdate,
                            onDismissUpdate = viewModel::dismissUpdateDialog,
                            onShowSaturday = viewModel::setShowSaturday,
                            onShowSunday = viewModel::setShowSunday,
                            onShowOtherWeek = viewModel::setShowOtherWeek,
                            onLightGrid = viewModel::setLightGrid
                        )
                    } else {
                        LoginScreen(
                            state = state,
                            onLogin = viewModel::login,
                            onQuickLogin = viewModel::switchAccount,
                            onRemoveAccount = viewModel::removeAccount,
                            onClearError = viewModel::clearLoginError,
                            onCancel = if (state.isLoggedIn) viewModel::cancelAddAccount else null
                        )
                    }
                }
            }
        }
    }
}
