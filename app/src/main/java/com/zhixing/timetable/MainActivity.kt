package com.zhixing.timetable

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.core.content.ContextCompat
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

            // Android 13+ 发通知要运行时权限，第一次打开时申请一下；系统只弹一次，拒绝也不影响用
            val context = LocalContext.current
            val notificationPermission = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { }
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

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
                            onSetSectionTimes = viewModel::setSectionTimes,
                            onFontScaleChange = viewModel::setFontScale,
                            onReminderChange = viewModel::setReminderEnabled,
                            onTestNotification = viewModel::sendTestNotification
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
}
