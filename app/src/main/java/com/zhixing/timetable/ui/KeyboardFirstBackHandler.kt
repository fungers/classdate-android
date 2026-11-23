package com.zhixing.timetable.ui

import android.os.Build
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView

/** 用于关闭了内置返回处理的底部弹层：先收键盘，再走弹层自身退出动画。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KeyboardFirstBackHandler(onBack: () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val imeVisible = WindowInsets.isImeVisible
    val currentBack by rememberUpdatedState {
        if (imeVisible) {
            keyboard?.hide()
            focus.clearFocus()
        } else onBack()
    }
    BackHandler { currentBack() }
    val view = LocalView.current
    // Material3 的内置弹层以 OVERLAY 优先级抢在 IME 前处理侧滑。
    // 关闭内置回调后，在同一窗口接管并按最新键盘状态处理，兼容 Android 13+ 手势返回。
    DisposableEffect(view) {
        if (Build.VERSION.SDK_INT >= 33) {
            val dispatcher = view.findOnBackInvokedDispatcher()
            val callback = OnBackInvokedCallback { currentBack() }
            dispatcher?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
            onDispose { dispatcher?.unregisterOnBackInvokedCallback(callback) }
        } else onDispose { }
    }
}
