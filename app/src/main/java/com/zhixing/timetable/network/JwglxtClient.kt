package com.zhixing.timetable.network

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * 内存 Cookie 仓库：教务系统依赖 JSESSIONID 维护会话，
 * OkHttp 默认不保存 Cookie，这里自己维护一份。
 */
class MemoryCookieJar : CookieJar {

    private val cookieStore = mutableMapOf<String, Cookie>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { cookie ->
            cookieStore["${cookie.domain}|${cookie.path}|${cookie.name}"] = cookie
        }
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return cookieStore.values.filter { cookie ->
            cookie.matches(url) && cookie.expiresAt > now
        }
    }

    @Synchronized
    fun clear() {
        cookieStore.clear()
    }

    @Synchronized
    fun snapshot(): List<Cookie> {
        val now = System.currentTimeMillis()
        return cookieStore.values.filter { it.expiresAt > now }
    }
}

/**
 * 正方教务系统客户端。
 * 流程：GET 登录页取 csrftoken → GET 公钥 → RSA 加密密码 → POST 登录
 *      → GET 课表页取当前学年学期 → POST 课表接口拿 JSON。
 */
class JwglxtClient(private val baseUrl: String = DEFAULT_BASE_URL) {

    companion object {
        const val DEFAULT_BASE_URL = "https://jw.gxvnu.edu.cn/jwglxt"
        private const val GNMKDM = "N253508"
        private const val UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"
    }

    private val cookieJar = MemoryCookieJar()

    private val client: OkHttpClient = SharedHttp.client.newBuilder()
        .cookieJar(cookieJar)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun clearSession() {
        cookieJar.clear()
    }

    private fun baseRequest(url: String, referer: String? = null): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
        if (referer != null) builder.header("Referer", referer)
        return builder
    }

    private fun get(url: String, referer: String? = null): String {
        client.newCall(baseRequest(url, referer).build()).execute().use { resp ->
            if (!resp.isSuccessful) throw JwglException(JwglErrors.http(resp.code))
            val body = resp.body?.string().orEmpty().also(JwglErrors::checkBody)
            return body
        }
    }

    private fun originOf(url: String): String {
        val parsed = url.toHttpUrlOrNull() ?: return "https://jw.gxvnu.edu.cn"
        val defaultPort = if (parsed.isHttps) 443 else 80
        return if (parsed.port == defaultPort) {
            "${parsed.scheme}://${parsed.host}"
        } else {
            "${parsed.scheme}://${parsed.host}:${parsed.port}"
        }
    }

    private fun resolveActionUrl(action: String): String {
        val trimmed = action.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        val origin = originOf(baseUrl)
        return when {
            trimmed.startsWith("/") -> "$origin$trimmed"
            trimmed.isNotEmpty() -> "$baseUrl/${trimmed.removePrefix("/")}"
            else -> "$baseUrl/xtgl/mmgl_xgRsaMm.html"
        }
    }

    private fun canAccessTimetableIndex(): Boolean = runCatching {
        val indexUrl = "$baseUrl/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=$GNMKDM&layout=default"
        val html = get(indexUrl)
        JwglPageDetector.isTimetableIndex(html)
    }.getOrDefault(false)

    private fun loadNormalPasswordPolicy(): PasswordResetInfo {
        val url = "$baseUrl/xtgl/mmgl_xgMm.html?gnmkdm=index"
        return runCatching {
            val html = get(url, "$baseUrl/xtgl/index_initMenu.html")
            if (JwglPageDetector.isPasswordResetPage(html)) {
                JwglPageDetector.parsePasswordResetPage(html, url)
            } else {
                PasswordResetInfo(referer = url)
            }
        }.getOrElse { PasswordResetInfo(referer = url) }
    }

    /** 登录教务系统 */
    suspend fun login(username: String, password: String) = withContext(Dispatchers.IO) {
        val account = PasswordPolicy.normalizeStudentId(username).ifBlank { username.trim() }
        val pwd = PasswordPolicy.normalizePassword(password)
        val loginUrl = "$baseUrl/xtgl/login_slogin.html"
        val loginPage = get(loginUrl)
        if (!JwglPageDetector.isLoginPage(loginPage)) {
            throw JwglException("教务系统返回的登录页面异常，请稍后再试", JwglErrorCode.SERVER_RESPONSE)
        }
        val doc = Jsoup.parse(loginPage)
        val csrfToken = doc.selectFirst("input#csrftoken")?.attr("value")?.trim().orEmpty()
        val encryptFlag = doc.selectFirst("input#mmsfjm")?.attr("value")?.trim().orEmpty()

        val mmValue: String = if (encryptFlag == "0") {
            // 未开启加密时直接提交明文密码
            pwd
        } else {
            val keyJsonText = get("$baseUrl/xtgl/login_getPublicKey.html", loginUrl)
            val keyJson = try {
                JSONObject(keyJsonText)
            } catch (e: Exception) {
                throw JwglException("教务系统公钥获取失败，请稍后重试", JwglErrorCode.SERVER_RESPONSE)
            }
            RsaCrypto.encryptToBase64(
                pwd,
                keyJson.optString("modulus"),
                keyJson.optString("exponent")
            )
        }

        val formBuilder = FormBody.Builder()
        doc.select("input[type=hidden]").forEach { el ->
            val name = el.attr("name").trim()
            if (name.isNotEmpty() && name != "csrftoken" && name != "language" && name != "yhm" && name != "mm") {
                formBuilder.add(name, el.attr("value"))
            }
        }
        val form = formBuilder
            .add("yhm", account)
            .add("mm", mmValue)
            .add("csrftoken", csrfToken)
            .add("language", "zh_CN")
            .build()

        client.newCall(
            baseRequest("$loginUrl?time=${System.currentTimeMillis()}", loginUrl)
                .header("Origin", originOf(baseUrl))
                .post(form)
                .build()
        ).execute().use { resp ->
            if (!resp.isSuccessful) throw JwglException(JwglErrors.http(resp.code), JwglErrorCode.HTTP)
            val body = resp.body?.string().orEmpty().also(JwglErrors::checkBody)

            val finalUrl = resp.request.url.toString()
            val tips = Jsoup.parse(body).selectFirst("#tips")?.text()?.trim()
            val credentialRejected = listOf(
                "用户名或密码不正确",
                "用户名或密码错误",
                "账号或密码错误",
                "用户不存在或密码错误",
                "密码不正确",
                "密码错误"
            ).any(body::contains)
            if (credentialRejected) {
                throw JwglException(JwglErrors.credentialRejected(), JwglErrorCode.BAD_CREDENTIAL)
            }

            // 优先检测强制改密、学生评教、信息绑定等教务拦截页（避免 hidden yhm 被误判为登录页）
            val blockErr = JwglPageDetector.detectLoginBlock(finalUrl, body)
            if (blockErr != null) {
                if (!canAccessTimetableIndex()) {
                    throw blockErr
                }
                return@use
            }

            if (JwglPageDetector.isLoginPage(body)) {
                if (!tips.isNullOrBlank()) {
                    throw JwglException(tips, JwglErrorCode.BAD_CREDENTIAL)
                }
                throw JwglException(
                    "教务登录未完成：登录后被教务退回登录页，请先重试一次或打开教务网页确认账号状态",
                    JwglErrorCode.GENERAL
                )
            }

            if (!JwglPageDetector.isHomePage(body)) {
                val hint = JwglPageDetector.extractPageHint(body)
                if (hint.isNotBlank()) {
                    throw JwglException(
                        "教务系统返回提示：「$hint」，请根据提示处理或打开教务网页查看",
                        JwglErrorCode.GENERAL
                    )
                }
                throw JwglException(
                    "教务登录未完成：未能进入教务首页，请打开教务网页确认账号状态后重试",
                    JwglErrorCode.GENERAL
                )
            }
        }
    }

    /** 直连正方教务修改密码（兼容强制改密拦截与常规主动改密） */
    suspend fun changePassword(
        username: String,
        oldPassword: String,
        newPassword: String,
        onStage: (String) -> Unit = {}
    ): PasswordChangeResult = withContext(Dispatchers.IO) {
        val account = PasswordPolicy.normalizeStudentId(username).ifBlank { username.trim() }
        val oldPwd = PasswordPolicy.normalizePassword(oldPassword)
        val newPwd = PasswordPolicy.normalizePassword(newPassword)
        if (account.isBlank()) throw JwglException("请先填写学号")
        if (oldPwd.isBlank()) throw JwglException("请先填写原密码")
        if (newPwd.isBlank()) throw JwglException("请先填写新密码")

        clearSession()
        onStage("login")

        val pageInfo: PasswordResetInfo = try {
            login(account, oldPwd)
            loadNormalPasswordPolicy()
        } catch (e: JwglException) {
            when (e.code) {
                JwglErrorCode.PASSWORD_CHANGE_REQUIRED -> e.passwordReset ?: PasswordResetInfo()
                JwglErrorCode.BAD_CREDENTIAL -> throw JwglException("原密码不正确，请核对后重试", JwglErrorCode.BAD_CREDENTIAL)
                else -> throw e
            }
        }

        val check = PasswordPolicy.validate(
            password = newPwd,
            sfcyxmmkl = pageInfo.sfcyxmmkl,
            minLength = pageInfo.minLength,
            maxLength = pageInfo.maxLength,
            username = account
        )
        if (!check.ok) {
            throw JwglException(check.message, JwglErrorCode.CHANGE_PWD_INVALID)
        }

        onStage("submit")

        val (encOld, encNew) = if (pageInfo.mmsfjm == "0") {
            oldPwd to newPwd
        } else {
            val keyJsonText = get(
                "$baseUrl/xtgl/login_getPublicKey.html?time=${System.currentTimeMillis()}",
                pageInfo.referer
            )
            val keyJson = try {
                JSONObject(keyJsonText)
            } catch (_: Exception) {
                throw JwglException("教务系统公钥获取失败，请稍后重试", JwglErrorCode.SERVER_RESPONSE)
            }
            val modulus = keyJson.optString("modulus")
            val exponent = keyJson.optString("exponent")
            if (modulus.isBlank() || exponent.isBlank()) {
                throw JwglException("教务系统公钥格式异常，请稍后重试", JwglErrorCode.SERVER_RESPONSE)
            }
            RsaCrypto.encryptToBase64(oldPwd, modulus, exponent) to
                RsaCrypto.encryptToBase64(newPwd, modulus, exponent)
        }

        val origin = originOf(baseUrl)
        // 与浏览器 xgMmQz.js 一致：先校验原密码，再提交修改
        try {
            val checkForm = FormBody.Builder().add("kl", encOld).build()
            val checkBody = client.newCall(
                baseRequest("$baseUrl/xtgl/mmgl_cxCheckRsaYhMm.html", pageInfo.referer)
                    .header("Origin", origin)
                    .header("X-Requested-With", "XMLHttpRequest")
                    .post(checkForm)
                    .build()
            ).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }
            if (checkBody.trim().equals("false", ignoreCase = true)) {
                throw JwglException("原密码输入错误，请核对后重试", JwglErrorCode.BAD_CREDENTIAL)
            }
        } catch (e: JwglException) {
            if (e.code == JwglErrorCode.BAD_CREDENTIAL) throw e
        } catch (_: Exception) {
            // 校验接口偶发异常不阻断主提交，交给保存接口返回最终结果
        }

        val submitForm = FormBody.Builder()
            .add("ymm", encOld)
            .add("mm", encNew)
            .add("doType", "save")
            .build()
        val submitBody = client.newCall(
            baseRequest(resolveActionUrl(pageInfo.action), pageInfo.referer)
                .header("Origin", origin)
                .header("X-Requested-With", "XMLHttpRequest")
                .post(submitForm)
                .build()
        ).execute().use { resp ->
            if (!resp.isSuccessful) throw JwglException(JwglErrors.http(resp.code), JwglErrorCode.HTTP)
            resp.body?.string().orEmpty()
        }

        val (ok, message) = JwglPageDetector.parseChangePasswordResponse(submitBody)
        if (!ok) {
            throw JwglException(message, JwglErrorCode.CHANGE_PWD_FAILED)
        }

        runCatching { get("$baseUrl/logout") }
        clearSession()
        PasswordChangeResult(ok = true, message = message, studentName = pageInfo.studentName)
    }

    /** 抓取个人课表 */
    suspend fun fetchTimetable(): TimetableFetchResult = withContext(Dispatchers.IO) {
        val indexUrl = "$baseUrl/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=$GNMKDM&layout=default"
        val indexHtml = get(indexUrl)
        ensureLoggedIn(indexHtml)

        val doc = Jsoup.parse(indexHtml)
        // 页面默认选中的学期不一定是当前学期，逐个试，拿到有课的为止
        TimetableSemester.firstWithCourses(
            TimetableSemester.candidates(doc, LocalDate.now())
        ) { xnm, xqm -> requestTimetable(indexUrl, xnm, xqm, doc) }
            ?: throw JwglException("教务系统没有返回课表，请稍后再试")
    }

    /** 按指定的学年学期查一次课表 */
    private fun requestTimetable(
        indexUrl: String,
        xnm: String,
        xqm: String,
        doc: Document
    ): TimetableFetchResult {
        val form = FormBody.Builder()
            .add("xnm", xnm)
            .add("xqm", xqm)
            .build()

        val body = client.newCall(
            baseRequest("$baseUrl/kbcx/xskbcx_cxXsKb.html?gnmkdm=$GNMKDM", indexUrl)
                .header("X-Requested-With", "XMLHttpRequest")
                .post(form)
                .build()
        ).execute().use { resp ->
            if (!resp.isSuccessful) throw JwglException(JwglErrors.http(resp.code))
            resp.body?.string().orEmpty().also(JwglErrors::checkBody)
        }
        ensureLoggedIn(body)

        val result = if (body.trimStart().startsWith("{")) {
            TimetableParser.parseJson(body)
        } else {
            TimetableParser.parseHtml(body)
        }
        return if (result.semesterName.isBlank()) {
            result.copy(semesterName = TimetableSemester.label(doc, xnm, xqm))
        } else {
            result
        }
    }

    /** 读取当前登录学生的全部成绩，分页完整后再交给页面筛选。 */
    suspend fun fetchGrades(): List<GradeItem> = withContext(Dispatchers.IO) {
        val indexUrl = "$baseUrl/cjcx/cjcx_cxDgXscj.html?gnmkdm=N305005&layout=default"
        ensureLoggedIn(get(indexUrl))
        fetchPublishedGrades(indexUrl)
    }

    /** 成绩与当前学期课程一起缓存；课程接口失败时仍可展示已获取的正式成绩。 */
    suspend fun fetchGradeOverview(): GradeOverview = withContext(Dispatchers.IO) {
        val indexUrl = "$baseUrl/cjcx/cjcx_cxDgXscj.html?gnmkdm=N305005&layout=default"
        val html = get(indexUrl)
        ensureLoggedIn(html)
        val (year, term) = GradeOverviewParser.semester(html)
        val grades = fetchPublishedGrades(indexUrl)
        try {
            currentCoroutineContext().ensureActive()
            val timetableIndex = "$baseUrl/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=$GNMKDM&layout=default"
            ensureLoggedIn(get(timetableIndex))
            val form = FormBody.Builder().add("xnm", year).add("xqm", term).build()
            val body = client.newCall(
                baseRequest("$baseUrl/kbcx/xskbcx_cxXsKb.html?gnmkdm=$GNMKDM", timetableIndex)
                    .header("X-Requested-With", "XMLHttpRequest").post(form).build()
            ).execute().use { response ->
                if (!response.isSuccessful) throw JwglException(JwglErrors.http(response.code))
                response.body?.string().orEmpty().also(JwglErrors::checkBody)
            }
            ensureLoggedIn(body)
            GradeOverview(GradeOverviewParser.merge(grades, GradeOverviewParser.pendingCourses(body, year, term)), year, term, true)
        } catch (e: CancellationException) { throw e
        } catch (_: Exception) { GradeOverview(grades, year, term, false) }
    }

    private suspend fun fetchPublishedGrades(indexUrl: String): List<GradeItem> {
        val items = mutableListOf<GradeItem>()
        var page = 1
        while (true) {
            currentCoroutineContext().ensureActive()
            val form = FormBody.Builder()
                .add("xnm", "").add("xqm", "")
                .add("_search", "false")
                .add("queryModel.showCount", "100")
                .add("queryModel.currentPage", page.toString())
                .add("queryModel.sortName", "").add("queryModel.sortOrder", "asc")
                .add("time", "0").build()
            val body = client.newCall(
                baseRequest("$baseUrl/cjcx/cjcx_cxDgXscj.html?doType=query&gnmkdm=N305005", indexUrl)
                    .header("X-Requested-With", "XMLHttpRequest").post(form).build()
            ).execute().use { response ->
                if (!response.isSuccessful) throw JwglException(JwglErrors.http(response.code))
                response.body?.string().orEmpty().also(JwglErrors::checkBody)
            }
            ensureLoggedIn(body)
            val result = try { GradeParser.parse(body) } catch (e: JwglException) {
                throw e
            } catch (_: Exception) { throw JwglException("教务系统返回的成绩数据格式异常，请稍后再试") }
            items.addAll(result.items)
            if (items.size >= result.total) break
            if (result.items.isEmpty() || page >= 100) throw JwglException("成绩列表未加载完整，请重新查询")
            page++
        }
        return items.toList()
    }

    /** 判断是否被教务拦截或踢回登录页 */
    private fun ensureLoggedIn(html: String) {
        val blockErr = JwglPageDetector.detectLoginBlock("", html)
        if (blockErr != null) throw blockErr
        if (JwglPageDetector.isLoginPage(html) ||
            (html.contains("login_slogin") && !html.contains("kbList") && !html.contains("kbtable"))
        ) {
            throw JwglException("登录状态已失效，请重新登录", JwglErrorCode.SESSION_EXPIRED)
        }
    }
}
