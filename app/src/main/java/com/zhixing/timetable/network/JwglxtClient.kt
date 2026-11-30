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
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.jsoup.Jsoup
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

    private val client: OkHttpClient = OkHttpClient.Builder()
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

    /** 登录教务系统 */
    suspend fun login(username: String, password: String) = withContext(Dispatchers.IO) {
        val loginUrl = "$baseUrl/xtgl/login_slogin.html"
        val loginPage = get(loginUrl)
        val doc = Jsoup.parse(loginPage)
        if (doc.selectFirst("input#yhm") == null) {
            throw JwglException("教务系统返回的登录页面异常，请稍后再试")
        }

        val csrfToken = doc.selectFirst("input#csrftoken")?.attr("value")?.trim().orEmpty()
        val encryptFlag = doc.selectFirst("input#mmsfjm")?.attr("value")?.trim().orEmpty()

        val mmValue: String = if (encryptFlag == "0") {
            // 未开启加密时直接提交明文密码
            password
        } else {
            val keyJsonText = get("$baseUrl/xtgl/login_getPublicKey.html", loginUrl)
            val keyJson = try {
                JSONObject(keyJsonText)
            } catch (e: Exception) {
                throw JwglException("教务系统公钥获取失败，请稍后重试")
            }
            RsaCrypto.encryptToBase64(
                password,
                keyJson.optString("modulus"),
                keyJson.optString("exponent")
            )
        }

        val form = FormBody.Builder()
            .add("yhm", username)
            .add("mm", mmValue)
            .add("csrftoken", csrfToken)
            .add("language", "zh_CN")
            .build()

        client.newCall(baseRequest(loginUrl).post(form).build()).execute().use { resp ->
            if (!resp.isSuccessful) throw JwglException(JwglErrors.http(resp.code))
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
                throw JwglException(JwglErrors.credentialRejected())
            }
            if (body.contains("id=\"csrftoken\"") && body.contains("login_slogin")) {
                throw JwglException(tips?.takeIf { it.isNotBlank() } ?: "登录失败，请稍后重试")
            }
            if (!finalUrl.contains("index_initMenu") && !body.contains("教学管理信息服务平台")) {
                throw JwglException("登录未成功，请稍后重试")
            }
        }
    }

    /** 抓取个人课表 */
    suspend fun fetchTimetable(): TimetableFetchResult = withContext(Dispatchers.IO) {
        val indexUrl = "$baseUrl/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=$GNMKDM&layout=default"
        val indexHtml = get(indexUrl)
        ensureLoggedIn(indexHtml)

        val doc = Jsoup.parse(indexHtml)
        val selectedXnm = doc.selectFirst("select#xnm option[selected]")?.attr("value")?.trim().orEmpty()
        val selectedXqm = doc.selectFirst("select#xqm option[selected]")?.attr("value")?.trim().orEmpty()
        val xnm = selectedXnm.ifBlank { defaultAcademicYear() }
        val xqm = selectedXqm.ifBlank { defaultTerm() }
        val xqmText = doc.selectFirst("select#xqm option[selected]")?.text()?.trim()
            ?: if (xqm == "12") "2" else "1"
        val xnmText = doc.selectFirst("select#xnm option[selected]")?.text()?.trim().orEmpty()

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
        if (result.semesterName.isBlank() && xnmText.isNotBlank()) {
            result.copy(semesterName = "$xnmText 第${xqmText}学期")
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

    /** 判断是否被踢回登录页 */
    private fun ensureLoggedIn(html: String) {
        if (html.contains("login_slogin") && !html.contains("kbList") && !html.contains("kbtable")) {
            throw JwglException("登录状态已失效，请重新登录")
        }
    }

    /** 默认学年：8 月之后算新学年 */
    private fun defaultAcademicYear(): String {
        val today = LocalDate.now()
        return if (today.monthValue >= 8) today.year.toString() else (today.year - 1).toString()
    }

    /** 默认学期：秋季 3，春季 12 */
    private fun defaultTerm(): String {
        val today = LocalDate.now()
        return if (today.monthValue in 2..7) "12" else "3"
    }
}
