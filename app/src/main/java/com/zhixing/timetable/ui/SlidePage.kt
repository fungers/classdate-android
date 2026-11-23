package com.zhixing.timetable.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController

/** 次级页面统一从右侧进入、向右退出；退出动画结束前保留页面。 */
@Composable
@OptIn(ExperimentalLayoutApi::class)
fun SlidePage(visible: Boolean, onClose: () -> Unit, content: @Composable () -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val imeVisible = WindowInsets.isImeVisible
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.fillMaxSize(),
        enter = slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(180)),
        exit = slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(200))
    ) {
        BackHandler(enabled = visible) {
            if (imeVisible) {
                keyboard?.hide()
                focus.clearFocus()
            } else onClose()
        }
        content()
    }
}

/** 添加账号时课表留在底下，取消或成功登录后以同一动画返回。 */
@Composable
fun AccountNavigation(
    isLoggedIn: Boolean,
    addingAccount: Boolean,
    onCancel: () -> Unit,
    home: @Composable () -> Unit,
    login: @Composable () -> Unit
) {
    Box(Modifier.fillMaxSize()) {
        if (isLoggedIn) {
            home()
            SlidePage(visible = addingAccount, onClose = onCancel, content = login)
        } else login()
    }
}
