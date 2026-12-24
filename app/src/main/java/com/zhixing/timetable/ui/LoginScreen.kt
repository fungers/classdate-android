package com.zhixing.timetable.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Surface
import com.zhixing.timetable.SavedAccount
import com.zhixing.timetable.network.JwglErrorCode
import com.zhixing.timetable.vm.PasswordChangePrompt
import com.zhixing.timetable.vm.TimetableUiState

/**
 * 登录页：已保存的账号一键快捷登录教务系统，也支持新增其他账号。
 */
@Composable
fun LoginScreen(
    state: TimetableUiState,
    onLogin: (String, String) -> Unit,
    onQuickLogin: (SavedAccount) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onClearError: () -> Unit,
    onOpenChangePassword: (PasswordChangePrompt) -> Unit = {},
    onCancel: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val passwordUpdateMode = state.passwordUpdateMode
    var username by rememberSaveable(passwordUpdateMode, state.studentNo) {
        mutableStateOf(if (passwordUpdateMode) state.studentNo else "")
    }
    var password by rememberSaveable(passwordUpdateMode, state.studentNo) { mutableStateOf("") }
    var passwordVisible by rememberSaveable(passwordUpdateMode) { mutableStateOf(false) }
    var showForm by rememberSaveable(passwordUpdateMode) { mutableStateOf(passwordUpdateMode) }

    val colors = MaterialTheme.colorScheme
    val accounts = if (onCancel != null) emptyList() else state.savedAccounts
    val formVisible = accounts.isEmpty() || showForm
    val busy = state.isRefreshing

    val backgroundBrush = Brush.verticalGradient(
        listOf(
            colors.primary.copy(alpha = 0.10f),
            colors.background,
            colors.background
        )
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .background(backgroundBrush)
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .edgeBounce().verticalScroll(rememberScrollState())
                .padding(horizontal = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(64.dp))

            // 从课表页进来添加账号时，给一个回课表的出口
            if (onCancel != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                    TextButton(onClick = onCancel) {
                        Text("返回课表", fontSize = 12.sp, color = colors.primary)
                    }
                }
            }

            // 应用图标
            Box(
                modifier = Modifier
                    .size(66.dp)
                    .clip(CircleShape)
                    .background(colors.primary),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "智",
                    color = colors.onPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(18.dp))
            Text(
                text = when {
                    passwordUpdateMode -> "更新教务密码"
                    onCancel != null -> "添加账号"
                    else -> "智行课程表"
                },
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = colors.onBackground
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (passwordUpdateMode) {
                    "验证新密码后重新同步当前账号课表"
                } else {
                    "广西职业师范学院 · 教务课表同步"
                },
                fontSize = 12.sp,
                color = colors.onSurfaceVariant
            )

            Spacer(Modifier.height(30.dp))

            // 快捷账号登录
            if (accounts.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 14.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (onCancel != null) "切换账号" else "快捷登录",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "${accounts.size} 个账号",
                                fontSize = 11.sp,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "点击账号直接登录教务系统",
                            modifier = Modifier.padding(horizontal = 12.dp),
                            fontSize = 11.sp,
                            color = colors.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))

                        accounts.forEachIndexed { index, account ->
                            if (index > 0) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    color = colors.outlineVariant.copy(alpha = 0.4f)
                                )
                            }
                            AccountRow(
                                account = account,
                                logging = busy && state.loggingAccountId == account.studentId,
                                enabled = !busy,
                                onClick = { onQuickLogin(account) },
                                onRemove = { onRemoveAccount(account.studentId) }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                TextButton(onClick = { showForm = !showForm }) {
                    Text(
                        text = if (showForm) "收起账号密码登录" else "使用其他账号登录",
                        fontSize = 13.sp,
                        color = colors.primary
                    )
                }

                // 快捷登录失败时表单是收起的，错误得在首页也给出来
                if (!formVisible && !state.loginError.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    LoginErrorCard(
                        message = state.loginError,
                        code = state.loginErrorCode,
                        passwordPrompt = state.loginPasswordPrompt,
                        fallbackStudentId = username.trim(),
                        fallbackPassword = password,
                        onOpenChangePassword = onOpenChangePassword,
                        onOpenJwWeb = { openJwglWeb(context) }
                    )
                }
            }

            // 账号密码表单
            if (formVisible) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 22.dp)) {
                        Text(
                            text = when {
                                passwordUpdateMode -> "更新当前账号密码"
                                accounts.isEmpty() -> "登录教务系统"
                                else -> "添加并登录新账号"
                            },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (passwordUpdateMode) {
                                "验证成功后，新密码会覆盖本机保存的旧密码"
                            } else {
                                "使用教务系统的学号与密码登录"
                            },
                            fontSize = 11.sp,
                            color = colors.onSurfaceVariant
                        )

                        Spacer(Modifier.height(18.dp))

                        OutlinedTextField(
                            value = username,
                            onValueChange = {
                                username = it
                                onClearError()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("学号") },
                            placeholder = { Text("请输入学号") },
                            singleLine = true,
                            enabled = !busy && !passwordUpdateMode,
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next
                            )
                        )

                        Spacer(Modifier.height(12.dp))

                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                onClearError()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(if (passwordUpdateMode) "新密码" else "密码") },
                            placeholder = {
                                Text(if (passwordUpdateMode) "请输入修改后的新密码" else "请输入密码")
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            visualTransformation = if (passwordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            trailingIcon = {
                                TextButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Text(
                                        text = if (passwordVisible) "隐藏" else "显示",
                                        fontSize = 12.sp,
                                        color = colors.primary
                                    )
                                }
                            }
                        )

                        if (!state.loginError.isNullOrBlank()) {
                            Spacer(Modifier.height(12.dp))
                            LoginErrorCard(
                                message = state.loginError,
                                code = state.loginErrorCode,
                                passwordPrompt = state.loginPasswordPrompt,
                                fallbackStudentId = username.trim(),
                                fallbackPassword = password,
                                onOpenChangePassword = onOpenChangePassword,
                                onOpenJwWeb = { openJwglWeb(context) }
                            )
                        }

                        Spacer(Modifier.height(20.dp))

                        Button(
                            onClick = { onLogin(username.trim(), password) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                            enabled = !busy
                        ) {
                            if (busy && state.loggingAccountId == null) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = colors.onPrimary,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    if (passwordUpdateMode) "正在验证…" else "正在登录…",
                                    fontSize = 15.sp
                                )
                            } else {
                                Text(
                                    text = if (passwordUpdateMode) "验证并保存密码" else "登录并同步课表",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = if (passwordUpdateMode) {
                                "密码只更新到本机，验证时会直接提交给学校教务系统"
                            } else {
                                "账号密码仅保存在本机，不会上传到任何服务器"
                            },
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            fontSize = 10.5.sp,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(28.dp))
            Text(
                text = "数据来源：jw.gxvnu.edu.cn",
                fontSize = 10.sp,
                color = colors.onSurfaceVariant.copy(alpha = 0.7f)
            )
            Spacer(Modifier.height(40.dp))
        }
    }
}

/** 登录失败分色提示卡片：强制改密时突出显示真实原因与直达「去修改密码」按钮 */
@Composable
private fun LoginErrorCard(
    message: String,
    code: JwglErrorCode?,
    passwordPrompt: PasswordChangePrompt?,
    fallbackStudentId: String,
    fallbackPassword: String,
    onOpenChangePassword: (PasswordChangePrompt) -> Unit,
    onOpenJwWeb: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val dark = LocalIsDarkTheme.current
    val isPasswordChange = code == JwglErrorCode.PASSWORD_CHANGE_REQUIRED
    val isWebAction = code in setOf(
        JwglErrorCode.EVALUATION_REQUIRED,
        JwglErrorCode.ACCOUNT_ACTION_REQUIRED,
        JwglErrorCode.JWGL_BLOCKED
    )
    val isWarn = isPasswordChange || isWebAction ||
        code == JwglErrorCode.TIMEOUT || code == JwglErrorCode.NETWORK ||
        code == JwglErrorCode.HTTP || code == JwglErrorCode.SERVER_RESPONSE

    val containerColor = if (isWarn) {
        if (dark) androidx.compose.ui.graphics.Color(0xFF2E2718) else androidx.compose.ui.graphics.Color(0xFFFFF6E8)
    } else {
        colors.errorContainer
    }
    val accentColor = if (isWarn) {
        if (dark) androidx.compose.ui.graphics.Color(0xFFE3C58E) else androidx.compose.ui.graphics.Color(0xFF8A5A16)
    } else {
        colors.error
    }
    val title = when (code) {
        JwglErrorCode.PASSWORD_CHANGE_REQUIRED -> "教务密码需要更新"
        JwglErrorCode.EVALUATION_REQUIRED -> "需先完成教务评教"
        JwglErrorCode.ACCOUNT_ACTION_REQUIRED -> "需先处理教务提示"
        JwglErrorCode.JWGL_BLOCKED -> "教务访问受限"
        JwglErrorCode.BAD_CREDENTIAL -> "账号或密码有误"
        JwglErrorCode.HTTP, JwglErrorCode.SERVER_RESPONSE -> "教务服务返回异常"
        JwglErrorCode.TIMEOUT, JwglErrorCode.NETWORK -> "网络连接异常"
        else -> "登录提示"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = containerColor
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = title,
                    color = accentColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                color = colors.onSurface,
                fontSize = 12.5.sp,
                lineHeight = 18.sp
            )
            if (isPasswordChange || isWebAction) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isPasswordChange) {
                        Button(
                            onClick = {
                                val prompt = passwordPrompt ?: PasswordChangePrompt(
                                    studentId = fallbackStudentId,
                                    oldPassword = fallbackPassword,
                                    fromLogin = true
                                )
                                onOpenChangePassword(prompt)
                            },
                            shape = RoundedCornerShape(99.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.primary)
                        ) {
                            Text("去修改密码", fontSize = 12.sp)
                        }
                    }
                    TextButton(onClick = onOpenJwWeb) {
                        Text("打开教务网页", fontSize = 12.sp, color = accentColor)
                    }
                }
            }
        }
    }
}

/** 单个快捷账号卡片行 */
@Composable
private fun AccountRow(
    account: SavedAccount,
    logging: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val displayName = account.name.ifBlank { account.studentId }
    val initial = if (account.name.isNotBlank()) account.name.take(1) else account.studentId.takeLast(2)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(colors.primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            if (logging) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = colors.primary,
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    text = initial,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.primary
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Text(
                text = displayName,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildString {
                    append(account.studentId)
                    if (account.className.isNotBlank()) append(" · ").append(account.className)
                },
                fontSize = 11.sp,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        TextButton(onClick = onRemove, enabled = enabled) {
            Text("移除", fontSize = 12.sp, color = colors.onSurfaceVariant)
        }
    }
}
