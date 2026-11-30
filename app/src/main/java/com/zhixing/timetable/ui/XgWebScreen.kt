package com.zhixing.timetable.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.zhixing.timetable.network.XgWebCookie
import java.util.concurrent.atomic.AtomicReference

/**
 * App 内嵌的学校网页。
 * 打开前会把学工客户端的会话 Cookie 同步给 WebView，已登录时通常不用再输一次账号。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun XgWebScreen(
    title: String,
    url: String,
    cookies: List<XgWebCookie>,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val webRef = remember { AtomicReference<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var pageTitle by remember(title) { mutableStateOf(title) }
    var fileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = fileCallback
        fileCallback = null
        callback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data))
    }

    BackHandler {
        val web = webRef.get()
        if (web != null && web.canGoBack()) web.goBack() else onClose()
    }
    DisposableEffect(Unit) {
        onDispose {
            webRef.getAndSet(null)?.destroy()
        }
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "关闭网页")
            }
            Text(
                pageTitle.ifBlank { title },
                Modifier.weight(1f).padding(end = 4.dp),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            IconButton(onClick = { webRef.get()?.reload() }) {
                Icon(Icons.Default.Refresh, contentDescription = "刷新网页")
            }
        }
        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth()
            )
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f).navigationBarsPadding(),
            factory = { viewContext ->
                WebView(viewContext).apply {
                    webRef.set(this)
                    val currentWeb = this
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true
                        allowContentAccess = true
                        allowFileAccess = false
                        loadWithOverviewMode = true
                        useWideViewPort = true
                        builtInZoomControls = true
                        displayZoomControls = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    }
                    CookieManager.getInstance().apply {
                        setAcceptCookie(true)
                        setAcceptThirdPartyCookies(currentWeb, true)
                        cookies.forEach { cookie ->
                            val parts = buildList {
                                add("${cookie.name}=${cookie.value}")
                                if (cookie.path.isNotBlank()) add("Path=${cookie.path}")
                                if (cookie.domain.isNotBlank()) add("Domain=${cookie.domain.removePrefix(".")}")
                                if (cookie.secure) add("Secure")
                            }
                            setCookie("https://xgxt.gxvnu.edu.cn", parts.joinToString("; "))
                        }
                        flush()
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val target = request.url
                            if (target.scheme == "http" || target.scheme == "https") return false
                            runCatching {
                                viewContext.startActivity(Intent(Intent.ACTION_VIEW, target))
                            }
                            return true
                        }

                        override fun onPageFinished(view: WebView, url: String) {
                            super.onPageFinished(view, url)
                            progress = 100
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) {
                            progress = newProgress
                        }

                        override fun onReceivedTitle(view: WebView, title: String?) {
                            title?.takeIf { it.isNotBlank() }?.let { pageTitle = it }
                        }

                        override fun onShowFileChooser(
                            view: WebView,
                            callback: ValueCallback<Array<Uri>>,
                            params: FileChooserParams
                        ): Boolean {
                            fileCallback?.onReceiveValue(null)
                            fileCallback = callback
                            val accept = params.acceptTypes.filter { it.isNotBlank() }
                            val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                                type = accept.firstOrNull() ?: "*/*"
                                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                                addCategory(Intent.CATEGORY_OPENABLE)
                            }
                            return runCatching {
                                filePicker.launch(Intent.createChooser(intent, "选择文件"))
                                true
                            }.getOrElse {
                                fileCallback = null
                                callback.onReceiveValue(null)
                                false
                            }
                        }
                    }
                    setDownloadListener { downloadUrl, _, _, _, _ ->
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl))) }
                    }
                    loadUrl(url)
                }
            }
        )
    }
}
