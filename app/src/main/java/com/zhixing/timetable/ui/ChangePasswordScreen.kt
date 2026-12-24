package com.zhixing.timetable.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhixing.timetable.network.JwglxtClient
import com.zhixing.timetable.network.PasswordPolicy
import com.zhixing.timetable.vm.PasswordChangePrompt
import com.zhixing.timetable.vm.TimetableUiState

/** 打开教务网页；若设备无可用浏览器则自动复制网址并提示。 */
internal fun openJwglWeb(context: Context) {
    val url = JwglxtClient.DEFAULT_BASE_URL
    val launched = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }.isSuccess
    if (!launched) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("教务网址", url))
        Toast.makeText(context, "已复制教务网址，请粘贴到浏览器打开", Toast.LENGTH_SHORT).show()
    }
}

/**
 * 应用内直连正方教务修改密码页面。
 * 适配浅色/深色主题、字号放大与横屏/平板居中排版。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangePasswordScreen(
    state: TimetableUiState,
    onBack: () -> Unit,
    onSubmit: (String, String, String) -> Unit,
    onClearError: () -> Unit
) {
    val prompt: PasswordChangePrompt = state.changePasswordPrompt
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val dark = LocalIsDarkTheme.current

    var studentId by rememberSaveable(prompt.studentId) { mutableStateOf(prompt.studentId) }
    var oldPassword by rememberSaveable(prompt.studentId, prompt.oldPassword) {
        mutableStateOf(prompt.oldPassword)
    }
    var prefilledOld by rememberSaveable(prompt.studentId, prompt.oldPassword) {
        mutableStateOf(prompt.oldPassword.isNotBlank())
    }
    var newPassword by rememberSaveable(prompt.studentId) { mutableStateOf("") }
    var confirmPassword by rememberSaveable(prompt.studentId) { mutableStateOf("") }
    var oldVisible by rememberSaveable { mutableStateOf(false) }
    var newVisible by rememberSaveable { mutableStateOf(false) }
    var confirmVisible by rememberSaveable { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    val validation = remember(newPassword, studentId, prompt.sfcyxmmkl, prompt.minLength, prompt.maxLength) {
        PasswordPolicy.validate(
            password = newPassword,
            sfcyxmmkl = prompt.sfcyxmmkl,
            minLength = prompt.minLength,
            maxLength = prompt.maxLength,
            username = studentId
        )
    }
    val mismatch = confirmPassword.isNotEmpty() && newPassword != confirmPassword
    val busy = state.changePasswordBusy
    val displayError = localError ?: state.changePasswordError

    val passGreen = if (dark) Color(0xFF6DD5A0) else Color(0xFF19A06C)
    val warnBg = if (dark) Color(0xFF2E2718) else Color(0xFFFFF6E8)
    val warnFg = if (dark) Color(0xFFE3C58E) else Color(0xFF8A5A16)
    val strengthColor = when {
        newPassword.isEmpty() -> colors.surfaceVariant
        validation.ok -> passGreen
        validation.score >= 3 -> Color(0xFFE3A038)
        else -> colors.error
    }

    fun clearErrors() {
        localError = null
        if (!state.changePasswordError.isNullOrBlank()) onClearError()
    }

    fun handleSubmit() {
        if (busy) return
        val sid = PasswordPolicy.normalizeStudentId(studentId)
        val oldPwd = PasswordPolicy.normalizePassword(oldPassword)
        val newPwd = PasswordPolicy.normalizePassword(newPassword)
        val confirmPwd = PasswordPolicy.normalizePassword(confirmPassword)
        studentId = sid
        oldPassword = oldPwd
        newPassword = newPwd
        confirmPassword = confirmPwd

        if (sid.length < 5) {
            localError = "请输入正确的教务学号"
            return
        }
        if (oldPwd.isEmpty()) {
            localError = "请输入当前使用的教务原密码"
            return
        }
        val check = PasswordPolicy.validate(
            password = newPwd,
            sfcyxmmkl = prompt.sfcyxmmkl,
            minLength = prompt.minLength,
            maxLength = prompt.maxLength,
            username = sid
        )
        if (!check.ok) {
            localError = check.message
            return
        }
        if (newPwd != confirmPwd) {
            localError = "两次输入的新密码不一致，请核对"
            return
        }
        localError = null
        onSubmit(sid, oldPwd, newPwd)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .imePadding()
    ) {
        TopAppBar(
            title = { Text("修改教务密码", fontSize = 18.sp, fontWeight = FontWeight.SemiBold) },
            navigationIcon = {
                IconButton(onClick = onBack, enabled = !busy) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
            modifier = Modifier.statusBarsPadding()
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .edgeBounce()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Text(
                    text = "直连学校教务修改密码，改完后自动更新本机凭证并同步课表",
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = colors.onSurfaceVariant
                )

                if (prompt.reason.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = warnBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(warnFg)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "教务系统提醒",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = warnFg
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = prompt.reason,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = colors.onSurface
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 20.dp)) {
                        OutlinedTextField(
                            value = studentId,
                            onValueChange = {
                                studentId = it
                                clearErrors()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = {
                                Text(
                                    if (prompt.studentName.isNotBlank()) "学号（${prompt.studentName}）"
                                    else "学号"
                                )
                            },
                            placeholder = { Text("请输入学号") },
                            singleLine = true,
                            enabled = !busy,
                            shape = RoundedCornerShape(12.dp),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next
                            )
                        )

                        Spacer(Modifier.height(14.dp))

                        OutlinedTextField(
                            value = oldPassword,
                            onValueChange = {
                                oldPassword = it
                                prefilledOld = false
                                clearErrors()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("原密码") },
                            placeholder = { Text("请输入当前教务原密码") },
                            supportingText = if (prefilledOld) {
                                { Text("已自动填入本机保存的原密码", fontSize = 11.sp) }
                            } else {
                                null
                            },
                            singleLine = true,
                            enabled = !busy,
                            shape = RoundedCornerShape(12.dp),
                            visualTransformation = if (oldVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Next
                            ),
                            trailingIcon = {
                                TextButton(onClick = { oldVisible = !oldVisible }) {
                                    Text(if (oldVisible) "隐藏" else "显示", fontSize = 12.sp, color = colors.primary)
                                }
                            }
                        )

                        Spacer(Modifier.height(14.dp))

                        OutlinedTextField(
                            value = newPassword,
                            onValueChange = {
                                newPassword = it
                                clearErrors()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = {
                                val badge = if (validation.label.isNotBlank()) "（强度：${validation.label}）" else ""
                                Text("新密码$badge")
                            },
                            placeholder = { Text("请输入 ${prompt.minLength}-${prompt.maxLength} 位新密码") },
                            singleLine = true,
                            enabled = !busy,
                            shape = RoundedCornerShape(12.dp),
                            visualTransformation = if (newVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Next
                            ),
                            trailingIcon = {
                                TextButton(onClick = { newVisible = !newVisible }) {
                                    Text(if (newVisible) "隐藏" else "显示", fontSize = 12.sp, color = colors.primary)
                                }
                            }
                        )

                        if (newPassword.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                for (step in 1..4) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(5.dp)
                                            .clip(RoundedCornerShape(99.dp))
                                            .background(
                                                if (validation.score >= step) strengthColor
                                                else colors.surfaceVariant
                                            )
                                    )
                                }
                            }
                        }

                        if (validation.rules.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    validation.rules.forEach { rule ->
                                        Row(verticalAlignment = Alignment.Top) {
                                            Text(
                                                text = if (rule.pass) "✓" else "○",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (rule.pass) passGreen else colors.onSurfaceVariant,
                                                modifier = Modifier.width(18.dp)
                                            )
                                            Text(
                                                text = rule.text,
                                                fontSize = 12.sp,
                                                lineHeight = 17.sp,
                                                color = if (rule.pass) passGreen else colors.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = {
                                confirmPassword = it
                                clearErrors()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("重复新密码") },
                            placeholder = { Text("请再次输入新密码") },
                            isError = mismatch,
                            supportingText = if (mismatch) {
                                { Text("两次输入的新密码不一致", fontSize = 11.sp, color = colors.error) }
                            } else {
                                null
                            },
                            singleLine = true,
                            enabled = !busy,
                            shape = RoundedCornerShape(12.dp),
                            visualTransformation = if (confirmVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            trailingIcon = {
                                TextButton(onClick = { confirmVisible = !confirmVisible }) {
                                    Text(if (confirmVisible) "隐藏" else "显示", fontSize = 12.sp, color = colors.primary)
                                }
                            }
                        )
                    }
                }

                if (!displayError.isNullOrBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(
                                text = displayError,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = colors.onErrorContainer
                            )
                            Spacer(Modifier.height(6.dp))
                            TextButton(
                                onClick = { openJwglWeb(context) },
                                modifier = Modifier.align(Alignment.Start)
                            ) {
                                Text("打开教务网页", fontSize = 12.5.sp)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))

                Button(
                    onClick = { handleSubmit() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                    enabled = !busy
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = colors.onPrimary,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(state.changePasswordStage.ifBlank { "正在提交修改…" }, fontSize = 15.sp)
                    } else {
                        Text("确认修改并同步课表", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                }

                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { openJwglWeb(context) },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Text("想在浏览器里改？打开教务网页", fontSize = 12.5.sp, color = colors.primary)
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = "· 密码修改请求直连学校教务系统，不经过第三方服务器\n· 改密成功后自动更新本机登录凭证并同步课表",
                    fontSize = 11.sp,
                    lineHeight = 18.sp,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}
