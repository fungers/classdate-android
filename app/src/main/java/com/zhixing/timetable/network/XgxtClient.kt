package com.zhixing.timetable.network

import java.util.Base64
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher

/** 学工系统（CIP）的登录/解析异常，message 直接给用户看 */
class XgxtException(message: String) : Exception(message)

/* ------------------------------------------------------------------ 数据模型 */

/** 个人信息：学工系统里能查到的本人资料 */
data class XgPersonInfo(
    val name: String = "",
    val studentNo: String = "",
    val squadName: String = "",
    val mobile: String = "",
    val gender: String = "",
    val identityCardMasked: String = ""
)

/** 综测批次（一个学年一个） */
/** 学工会话 Cookie，仅用于把已登录状态同步给 App 内 WebView。 */
data class XgWebCookie(
    val name: String,
    val value: String,
    val domain: String = "",
    val path: String = "/",
    val secure: Boolean = true
)

data class XgBatch(
    val batchId: String,
    val schoolYear: String,
    val published: Boolean
)

/** 一条综合素质测评成绩 */
data class XgScore(
    val schoolYear: String = "",
    val totalScore: String = "",
    val avgScorePoint: String = "",
    val avgScorePointRank: String = "",
    val dailyScore: String = "",
    val secondClassScore: String = "",
    val squadRank: String = "",
    val professionRank: String = ""
)

/** 一条流程申请记录（请假、班级活动、评优……） */
data class XgFlow(
    val flowId: String = "",
    val title: String = "",
    val status: Int = 0,
    val processName: String = "",
    val createTime: String = "",
    val endTime: String = "",
    val flowNo: String = ""
) {
    /** 与学校流程筛选一致：0草稿、1办理中、2结束、3终止、4撤销。 */
    val statusText: String
        get() = when (status) {
            0 -> "草稿"
            1 -> "办理中"
            2 -> "已完成"
            3 -> "已终止"
            4 -> "已撤销"
            else -> "未知状态"
        }
}

data class XgFlowPage(
    val total: Int = 0,
    val rows: List<XgFlow> = emptyList()
)

/** 一条奖助学金/评优任务 */
data class XgAidTask(
    val taskId: String = "",
    val name: String = "",
    val info: String = "",
    val flowStatus: Int = -1,
    val flowId: String = "",
    val taskStatus: Int = 0
) {
    val statusText: String
        get() = when {
            flowStatus == 1 -> "审批中"
            flowStatus == 2 -> "已通过"
            flowStatus == 3 || flowStatus == 4 -> "未通过"
            else -> when (taskStatus) {
                1 -> "未开始"
                2 -> "进行中"
                3 -> "已结束"
                else -> "未申请"
            }
        }
}

/** 一条通知公告 */
data class XgNotice(
    val informationId: String = "",
    val title: String = "",
    val publishTime: String = "",
    val orgName: String = "",
    val author: String = "",
    val isNew: Boolean = false
)

/**
 * 学工系统客户端。
 *
 * 登录链路和教务完全不同：
 * 1. GET /login 从 <meta name="_csrf"> 取 CSRF token（同时种下 SESSION cookie）
 * 2. 密码要先 SHA-1 转成 40 位十六进制字符串，再做 RSA(PKCS#1 v1.5) 加密，
 *    提交的是密文的 Base64（页面里是 encryptLong(hex_sha1(pwd))，hex→bytes→base64 等价于直接 base64）。
 * 3. POST /loginCheck（表单），body: mobileCodeValue / username / password / remember-me，
 *    请求头必须带 X-CSRF-TOKEN，成功返回 {"code":0,"data":{"targetUrl":"sys/portal"}}
 *
 * 业务接口都是 POST + JSON body，返回 {"code":0,"data":...}。
 */
class XgxtClient(private val baseUrl: String = DEFAULT_BASE_URL) {

    companion object {
        const val DEFAULT_BASE_URL = "https://xgxt.gxvnu.edu.cn/"

        /** 登录页 login.encrypt.common.js 里的 RSA 公钥（X.509 SubjectPublicKeyInfo） */
        private const val LOGIN_PUBLIC_KEY =
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAuZZ0ukOUWlfaZ9cRi7UApr/bHb1mPTxq6UR/mwkC6J5TSg26EvW1nfSIEToYLlkIhzgTSr4VRGJl0mKOPd2Wd0LzMWcOeLbBitwckP+nMgG7X44xgwBA8Ww+8IYKPWTUMHMAAUcwkG9t6SYL4AUHB7rKt0z8c/uQmcdzf8mkgbCFaoBGAcX+ORBhxvbgoxSSzyA9e7LFLcTiZtVOij2+aKLclUdvCL/neNuSJBrmgvuvxl9o43klBKzvozyIcXBUz7sFEiiX0o3US8xtDRtwXj2ZFqwVlBTOhO4n5xKlJWWH7nK+m+IT3G2dWMdjtlba0sMkoK9Xkn132m92GX/jOQIDAQAB"

        private const val UA =
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36"

        /** 门户「通知公告」用的三个栏目 id：宣传通知 / 学校新闻 / 部门动态 */
        private const val NOTICE_TYPE_IDS =
            "16656505604231349306515585231254,16656526682221349306520767663544,16656526986291349306517873091769"

        /** 流程列表的 viewCode，服务端靠它决定取哪张表 */
        private const val FLOW_VIEW_CODE = "sys.bpm.flow.personal.list"

        /** 综测成绩列表的 viewCode */
        const val SCORE_VIEW_CODE = "gxzysf.quality.assess.total.qualityScorePersonList"

        /** 奖助任务的 viewCode */
        private const val AID_VIEW_CODE = "aid.project.task.taskStudentList"
    }

    private val cookieJar = MemoryCookieJar()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    @Volatile private var csrfToken: String = ""
    private var sessionCredentials: Pair<String, String>? = null
    private val loginLock = Any()
    @Volatile private var sessionVersion = 0


    private val http: OkHttpClient = SharedHttp.client.newBuilder()
        .cookieJar(cookieJar)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    fun hasSessionFor(username: String): Boolean =
        username.isNotBlank() && sessionCredentials?.first == username.trim() && csrfToken.isNotBlank()

    suspend fun ensureSession(username: String, password: String) {
        if (!hasSessionFor(username)) login(username.trim(), password)
    }

    fun clearSession() {
        cookieJar.clear()
        csrfToken = ""
        sessionCredentials = null
    }

    /** 导出当前学工会话 Cookie，供内置 WebView 复用登录状态。 */
    fun webCookies(): List<XgWebCookie> = cookieJar.snapshot()
        .map { XgWebCookie(it.name, it.value, it.domain, it.path, it.secure) }

    private fun url(path: String): String =
        if (path.startsWith("http")) path else baseUrl + path.removePrefix("/")

    private fun baseBuilder(path: String, referer: String = "sys/portal"): Request.Builder =
        Request.Builder()
            .url(url(path))
            .header("User-Agent", UA)
            .header("Referer", url(referer))
            .header("X-Requested-With", "XMLHttpRequest")
            .apply { if (csrfToken.isNotBlank()) header("X-CSRF-TOKEN", csrfToken) }

    private fun sha1Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(byte) }
    }

    /**
     * 密码加密：SHA-1 → 40 位十六进制 → RSA 加密 → Base64。
     * 40 字符远小于单块上限 117，所以一定只有一块，用普通 PKCS#1 即可。
     */
    private fun encryptPassword(raw: String): String {
        val hex = sha1Hex(raw)
        val keyBytes = Base64.getDecoder().decode(LOGIN_PUBLIC_KEY)
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, publicKey)
        val encrypted = cipher.doFinal(hex.toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(encrypted)
    }

    private fun parseCsrf(html: String): String =
        org.jsoup.Jsoup.parse(html).selectFirst("meta[name=_csrf]")?.attr("content").orEmpty()

    /** 登录。失败抛 [XgxtException]，message 可直接展示。 */
    suspend fun login(username: String, password: String) = withContext(Dispatchers.IO) {
        synchronized(loginLock) { loginBlocking(username, password) }
    }

    private fun loginBlocking(username: String, password: String) {
        if (username.isBlank() || password.isBlank()) throw XgxtException("学工账号或密码为空")
        cookieJar.clear()
        csrfToken = ""
        sessionCredentials = null
        val pageHtml = try {
            http.newCall(baseBuilder("login", "login").get().build()).execute().use { response ->
                if (!response.isSuccessful) throw XgxtException("打不开学工登录页（HTTP ${response.code}）")
                response.body?.string().orEmpty()
            }
        } catch (e: XgxtException) {
            throw e
        } catch (e: IOException) {
            throw XgxtException("网络异常，连不上学工系统")
        }
        val csrf = parseCsrf(pageHtml)
        if (csrf.isBlank()) throw XgxtException("学工登录页没有拿到 CSRF token，稍后再试")
        csrfToken = csrf

        val form = FormBody.Builder()
            .add("mobileCodeValue", "")
            .add("username", username)
            .add("password", encryptPassword(password))
            .add("remember-me", "false")
            .build()

        val text = try {
            http.newCall(baseBuilder("loginCheck", "login").post(form).build()).execute().use { response ->
                response.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw XgxtException("网络异常，登录请求没发出去")
        }

        val json = runCatching { JSONObject(text) }.getOrNull()
            ?: throw XgxtException("学工登录返回格式异常")
        if (json.optInt("code", -1) != 0) {
            val raw = json.optString("msg")
            throw XgxtException(friendlyMessage(raw.ifBlank { "账号或密码不对" }))
        }
        sessionCredentials = username to password
        sessionVersion++
    }

    private fun friendlyMessage(raw: String): String {
        // 后端把失败原因包在 JSON 字符串里，形如 {"failureMsg":"...","failureTag":"1"}
        val inner = runCatching { JSONObject(raw) }.getOrNull()
        val msg = inner?.optString("failureMsg").orEmpty()
        return when {
            msg.contains("密码") -> "学工账号或密码不正确，请检查后重试"
            msg.contains("锁定") -> "账号被锁了，先去网页端解锁"
            msg.isNotBlank() -> msg
            else -> raw.take(80)
        }
    }

    private fun postJson(path: String, body: JSONObject, referer: String = "sys/portal"): JSONObject {
        val text = readAuthenticated(path) {
            baseBuilder(path, referer).post(body.toString().toRequestBody(jsonMedia)).build()
        }
        val json = runCatching { JSONObject(text) }.getOrNull()
            ?: throw XgxtException("学工系统返回了无法识别的内容，请稍后再试")
        if (json.optInt("code", -1) != 0) {
            val raw = json.optString("msg")
            val safe = org.jsoup.Jsoup.parse(raw).text().take(120)
            throw XgxtException(if (safe.isBlank() || safe.contains("Exception") || safe.contains("SQL", true))
                "学工系统暂时无法处理此请求，请稍后再试" else "学工系统返回：$safe")
        }
        return json
    }

    /** 会话过期时只重登一次；提交接口不得自动重试，避免重复申请。此处仅供读取接口使用。 */
    private fun readAuthenticated(path: String, request: () -> Request): String {
        for (attempt in 0..1) {
            val version = sessionVersion
            val text = try {
                http.newCall(request()).execute().use { response ->
                    val content = response.body?.string().orEmpty()
                    val expired = response.code in listOf(301, 302, 303, 307, 308, 401) || (response.code == 403 && attempt == 0) ||
                        (content.trimStart().startsWith("<") && content.contains("loginCheck"))
                    if (expired) null else {
                        if (!response.isSuccessful) throw XgxtException("学工系统返回 HTTP ${response.code}，请稍后再试")
                        content
                    }
                }
            } catch (e: IOException) {
                throw XgxtException("暂时无法连接学工系统，请检查网络后重试")
            }
            if (text != null) return text
            if (attempt == 1) break
            synchronized(loginLock) {
                if (version == sessionVersion) {
                    val credentials = sessionCredentials ?: throw XgxtException("学工登录已失效，请重新登录")
                    loginBlocking(credentials.first, credentials.second)
                }
            }
        }
        throw XgxtException("学工登录已失效，请重新登录")
    }

    private fun getPage(path: String): String {
        val safe = XgxtDocuments.safePath(path) ?: throw XgxtException("学工页面地址无效")
        return readAuthenticated(safe) { baseBuilder(safe).get().build() }
    }

    suspend fun studentDetail(): XgDocument = withContext(Dispatchers.IO) {
        val data = postJson("sys/person/getPersonInfo", JSONObject()).optJSONObject("data") ?: JSONObject()
        val person = data.optJSONObject("person") ?: JSONObject()
        val student = data.optJSONObject("student") ?: JSONObject()
        val fields = listOf(
            XgField("name", "姓名", person.optString("userName").ifBlank { person.optString("nickname") }, "text"),
            XgField("no", "学号", student.optString("studentNo"), "text"),
            XgField("class", "班级", student.optString("squadName"), "text"),
            XgField("mobile", "手机", person.optString("mobile"), "text"),
            XgField("campus", "住宿校区", student.optString("bedchamberCampusName"), "text"),
            XgField("room", "宿舍", student.optString("bedchamberNo"), "text")
        )
        XgDocument("个人学籍信息", listOf(XgSection("基本信息", fields)),
            "更多学籍信息及信息修改请进入学校网页。", "student/custom/page/studentCustomMainEdit")
    }

    suspend fun aidDetail(task: XgAidTask): XgDocument = withContext(Dispatchers.IO) {
        if (task.flowId.matches(Regex("[0-9]+"))) {
            flowDetail(XgFlow(flowId = task.flowId, title = task.name, status = task.flowStatus))
        } else XgDocument(task.name, listOf(XgSection("项目说明", listOf(
            XgField("status", "状态", task.statusText, "text"),
            XgField("info", "说明", org.jsoup.Jsoup.parse(task.info).wholeText(), "text")))),
            "资助申请需先检查学校的申报资格，可点右上角学校网页办理。",
            "aid/project/task/aidProjectTaskStudentList")
    }

    suspend fun noticeDetail(notice: XgNotice): XgDocument = withContext(Dispatchers.IO) {
        require(notice.informationId.matches(Regex("[0-9]+")))
        val data = postJson("sys/information/getInformation", JSONObject().put("informationId", notice.informationId))
            .optJSONObject("data") ?: throw XgxtException("学校暂未返回公告正文")
        val html = org.jsoup.Jsoup.parseBodyFragment(data.optString("informationContent"))
        html.select("script, style").remove()
        val text = html.wholeText().trim()
        val downloadAllowed = try {
            Regex("var\\s+downloadContent\\s*=\\s*[\"']true[\"']")
                .containsMatchIn(getPage("sys/information/informationView?informationId=${notice.informationId}"))
        } catch (_: XgxtException) { false }
        val attachments = XgxtDocuments.noticeFileIds(data, downloadAllowed)
        val files = if (attachments.isBlank()) emptyList() else try { fileMetadata(attachments) }
            catch (_: XgxtException) { emptyList() }
        val extra = if (attachments.isBlank()) emptyList() else listOf(XgSection("公告附件", listOf(
            XgField("notice-files", "附件与正文图片", if (files.isEmpty()) "附件列表暂时无法加载，请重新加载详情" else "${files.size} 个文件",
                "uploader", attachments = files))))
        val hints = buildList {
            if ((!downloadAllowed && (data.optString("attachmentId").isNotBlank() || html.select("img").isNotEmpty())) ||
                (data.optString("contentAttachmentId").isNotBlank() && data.optInt("contentAttachmentDlFlag") != 1))
                add("部分附件受学校下载设置限制，请在学校网页预览。")
            if (html.select("iframe, video, a").isNotEmpty()) add("正文中的外部链接或嵌入内容请在学校网页查看。")
            if (data.optInt("needReceipt") == 1) add("本公告需要回执，请在学校网页确认并填写。")
        }.joinToString("\n")
        XgDocument(data.optString("informationTitle").ifBlank { notice.title },
            listOf(XgSection("通知公告", listOf(
                XgField("org", "发布单位", data.optString("orgName"), "text"),
                XgField("time", "发布时间", data.optString("publishTime"), "text"),
                XgField("content", "正文", text, "text")))) + extra,
            hints, "sys/information/informationView?informationId=${notice.informationId}")
    }

    /** 当前学生门户动态菜单，不将测试账号的菜单和申请模型写死给其他用户。 */
    suspend fun services(): List<XgService> = withContext(Dispatchers.IO) {
        val portal = postJson("sys/portal/getPortalData", JSONObject().put("currentPortalId", ""))
            .optJSONObject("data") ?: return@withContext emptyList()
        val current = portal.optJSONObject("currentPortal") ?: JSONObject()
        val navId = current.optString("navId").ifBlank {
            portal.optJSONObject("sysNavMenuData")?.optString("navId").orEmpty()
        }
        if (navId.isBlank()) return@withContext emptyList()
        val roots = postJson("sys/portal/nav/getPortalNavMenus", JSONObject().put("navId", navId)
            .put("lev", 1).put("parentMenuId", JSONObject.NULL)).optJSONArray("data") ?: JSONArray()
        val result = mutableListOf<XgService>()
        for (i in 0 until roots.length()) {
            val root = roots.optJSONObject(i) ?: continue
            val data = postJson("sys/portal/nav/getAllChildMenus", JSONObject().put("navId", navId)
                .put("menuStyle", current.optInt("menuStyle", 1)).put("parentMenuId", root.optString("menuId")))
                .optJSONArray("data") ?: JSONArray()
            result += XgxtDocuments.services(data)
        }
        result.distinctBy { it.path }
    }

    suspend fun application(service: XgService): XgDocument = withContext(Dispatchers.IO) {
        require(service.modelId.matches(Regex("[0-9]+")))
        val data = postJson("sys/bpm/flow/process/getFlowDrawupData", JSONObject().put("flowModelId", service.modelId))
            .optJSONObject("data") ?: throw XgxtException("学校暂未提供此申请表")
        val document = XgxtDocuments.flow(data, service.title, service.path, application = true)
        if (service.modelId !in XgApplications.modelIds) return@withContext document
        var form = XgApplications.parse(data)
        val values = form.values.toMutableMap()
        val personData = postJson("sys/person/getPersonInfo", JSONObject()).optJSONObject("data") ?: JSONObject()
        val person = personData.optJSONObject("person") ?: JSONObject()
        val student = personData.optJSONObject("student") ?: JSONObject()
        val userId = person.firstText("userId", "id")
        val studentId = student.firstText("studentId", "id").ifBlank { person.firstText("studentId") }
        form.inputs.filter { it.config.optString("initValue") == "user" }.forEach { input ->
            val orgType = input.config.optString("orgType")
            val wantsStudent = orgType.contains("student") && !orgType.contains("user")
            values[input.id] = person.firstText("userName", "nickname")
            values[input.form + "/" + input.key.removeSuffix("Text") + "Value"] =
                if (wantsStudent && studentId.isNotBlank()) studentId else userId
        }
        // 请假的身份证、院系、班级、学号等信息直接取学工档案，避免让学生重复填写。
        val profile = autoFillProfile(form, values, person, student)
        form = profile.first
        val lookedUp = try {
            applicationLookups(form, profile.second, studentId)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            profile.second
        }
        val lookupFilled = lookedUp.filter { (id, value) -> value.isNotBlank() && profile.second[id] != value }.keys
        form = form.copy(inputs = form.inputs.map { input ->
            if (input.id in lookupFilled) input.copy(editable = false, autoFilled = true) else input
        })
        form = autoFillProfile(form.copy(values = lookedUp), lookedUp, person, student).first
        val classField = form.inputs.firstOrNull { it.kind in setOf("selectBox", "select-box-text") }
        val className = student.optString("squadName")
        if (classField != null && className.isNotBlank()) {
            val ownClass = try {
                applicationChoices("squad", className, 0).rows.singleOrNull { it.name == className }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (ownClass != null) {
                form = try {
                    form.copy(values = selectApplicationChoices(form, form.values, classField, listOf(ownClass), studentId))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    form.copy(values = form.values + (classField.id to ownClass.name) +
                        (classField.form + "/" + classField.key.removeSuffix("Text") + "Value" to ownClass.id))
                }
            }
        }
        document.copy(notice = "请核对学校返回的个人信息，填写完成后确认提交。", application = form)
    }

    private fun JSONObject.firstText(vararg keys: String): String = keys.asSequence()
        .map { optString(it).trim() }
        .firstOrNull { it.isNotBlank() && it != "null" }
        .orEmpty()

    /**
     * 用学工档案补齐表单里本应自动带出的个人信息。
     * 只处理普通输入框；下拉选择框仍交给学校联动逻辑，避免把显示名写进 id 字段。
     */
    private fun autoFillProfile(app: XgApplication, values: Map<String, String>,
        person: JSONObject, student: JSONObject): Pair<XgApplication, Map<String, String>> {
        val name = person.firstText("userName", "nickname")
        val gender = person.firstText("gender", "sex", "genderName")
        val idCard = person.firstText("identityCard", "idCard", "certificateNo")
            .ifBlank { student.firstText("identityCard", "idCard", "certificateNo") }
            .takeIf { it.length >= 15 && !it.contains('*') }.orEmpty()
        val college = student.firstText("collegeName", "departmentName", "college", "department", "facultyName", "orgName")
            .ifBlank { person.firstText("collegeName", "departmentName", "orgName") }
        val squad = student.firstText("squadName", "className")
        val studentNo = student.firstText("studentNo", "studentNumber")
        val profession = student.firstText("professionName", "majorName", "specialityName")
        val mobile = person.firstText("mobile", "mobilePhone", "phone", "telephone")
            .ifBlank { student.firstText("mobile", "mobilePhone", "phone", "telephone") }
        val address = student.firstText("homeAddress", "familyAddress", "address", "homeAddr", "familyAddr", "domicile")
            .ifBlank { person.firstText("homeAddress", "address") }
        val updated = values.toMutableMap()
        val inputs = app.inputs.map { input ->
            val label = input.label.replace(" ", "")
            val raw = when {
                input.kind !in setOf("input", "textarea", "radiobox") -> ""
                label.contains("身份证") && !label.contains("后") -> idCard
                label.contains("院系") || label.contains("学院") || label.contains("系别") -> college
                label == "班级" || label == "所在班级" || label == "行政班" -> squad
                label.contains("学号") -> studentNo
                label == "姓名" || label == "学生姓名" -> name
                label == "性别" -> gender
                label.contains("专业") -> profession
                label == "个人联系电话" || label == "本人联系电话" ||
                    label == "手机号" || label == "本人手机" -> mobile
                label.contains("家庭住址") || label == "住址" || label == "家庭地址" -> address
                else -> ""
            }
            val value = when {
                raw.isBlank() -> ""
                input.options.isEmpty() -> raw
                else -> input.options.firstOrNull { it.first == raw || it.second == raw }?.first
                    ?: input.options.firstOrNull { it.second.contains(raw) || raw.contains(it.second) }?.first.orEmpty()
            }
            val maxLength = input.config.optInt("dataLength", 0)
            if (value.isBlank() || (maxLength > 0 && value.length > maxLength)) input else {
                updated[input.id] = value
                input.copy(editable = false, autoFilled = true)
            }
        }
        return app.copy(inputs = inputs, values = XgApplications.recompute(app, updated)) to updated
    }

    suspend fun applicationChoices(type: String, query: String, offset: Int = 0, squadId: String? = null): XgChoicePage = withContext(Dispatchers.IO) {
        require(offset >= 0)
        require(squadId.isNullOrBlank() || squadId.matches(Regex("[0-9]+")))
        val (path, view) = when (type) {
            "squad" -> "school/core/squad/squadSelectListHandler" to "school.squad.squadSelectList"
            "student" -> "school/core/student/org/select/studentSelectListHandler" to "school.core.student.org.studentSelectList"
            "user" -> "sys/org/user/userSelectListHandler" to "sys.profile.organization.user.userSelectList"
            else -> throw IllegalArgumentException("不支持的选择器")
        }
        val params = JSONObject().put("searchText", query.trim())
        if (type == "student") {
            params.put("studentStatus", "1")
            if (!squadId.isNullOrBlank()) params.put("squadId", squadId)
        }
        if (type == "user") params.put("userStatus", 0)
        val data = postJson(path, JSONObject().put("method", "getData").put("limit", 30).put("offset", offset)
            .put("viewCode", view).put("sort", "").put("order", "asc").put("params", params)).optJSONObject("data") ?: JSONObject()
        val rows = data.optJSONArray("rows") ?: JSONArray()
        val result = (0 until rows.length()).mapNotNull { i ->
            val row = rows.getJSONObject(i)
            val id = row.optString(type + "Id")
            val name = row.optString(type + "Name")
            if (!id.matches(Regex("[0-9]+")) || name.isBlank()) null else XgChoice(id, name,
                listOf(row.optString(type + "No"), row.optString("squadName").takeUnless { type == "squad" }.orEmpty(),
                    row.optString("professionName"), row.optString("campusName"), row.optString("orgInfo"))
                    .filter { it.isNotBlank() }.joinToString(" · "), type)
        }
        XgChoicePage(result, data.optInt("total", result.size))
    }

    suspend fun selectApplicationChoices(app: XgApplication, values: Map<String, String>, field: XgInput,
        choices: List<XgChoice>, studentId: String? = null): Map<String, String> = withContext(Dispatchers.IO) {
        require(field in app.inputs)
        require(choices.all { it.id.matches(Regex("[0-9]+")) })
        require(field.config.optString("selectType") == "2" || choices.size <= 1)
        val updated = values.toMutableMap()
        updated[field.id] = choices.joinToString(",") { it.name }
        updated[field.form + "/" + field.key.removeSuffix("Text") + "Value"] = choices.joinToString(",") { it.id }
        applicationLookups(app, updated, studentId)
    }

    private fun applicationLookups(app: XgApplication, values: Map<String, String>, studentId: String? = null): Map<String, String> {
        val updated = values.toMutableMap()
        val templates = app.source.getJSONArray("formTemplates")
        for (i in 0 until templates.length()) {
            val template = templates.getJSONObject(i)
            val form = "form_" + template.getString("formId")
            val settings = runCatching { JSONArray(template.optString("formTemplateCtrls")) }.getOrDefault(JSONArray())
            for (j in 0 until settings.length()) {
                val rule = settings.getJSONObject(j)
                if (rule.optString("bizModelId").isBlank() || rule.optString("bizModelId") == "null") continue
                if (rule.optString("triggerNode").let { it.isNotBlank() && it != "drawup" }) continue
                val inputs = rule.optJSONArray("inParams") ?: continue
                val params = JSONObject()
                var ready = true
                for (k in 0 until inputs.length()) {
                    val input = inputs.getJSONObject(k)
                    val value = if (input.optString("paramName") == "studentId" && !studentId.isNullOrBlank())
                        studentId else updated["$form/${XgApplications.camel(input.optString("formFieldId"))}"].orEmpty()
                    if (value.isBlank()) ready = false
                    params.put(input.getString("paramName"), value)
                }
                if (!ready) continue
                val rows = postJson("sys/biz/model/getBizModelData", JSONObject().put("bizModelId", rule.getString("bizModelId"))
                    .put("inParams", params)).optJSONArray("data") ?: JSONArray()
                val row = rows.optJSONObject(0) ?: throw XgxtException("学校没有返回关联信息，请重新选择后再试")
                val outputs = rule.optJSONArray("outParams") ?: continue
                for (k in 0 until outputs.length()) {
                    val output = outputs.getJSONObject(k)
                    val key = XgApplications.camel(output.optString("formFieldId"))
                    val id = "$form/$key"
                    val field = app.inputs.firstOrNull { it.id == id } ?: continue
                    val raw = row.optString(output.optString("paramName")).takeUnless { it == "null" }.orEmpty()
                    updated[id] = field.options.firstOrNull { it.first == raw || it.second == raw }?.first ?: raw
                }
            }
        }
        return XgApplications.recompute(app, updated)
    }

    /** 提交前只读校验登录及表单版本，不调用暂存或提交接口。 */
    suspend fun verifyApplication(app: XgApplication) = withContext(Dispatchers.IO) {
        require(app.modelId in XgApplications.modelIds)
        val latest = postJson("sys/bpm/flow/process/getFlowDrawupData", JSONObject().put("flowModelId", app.modelId)).getJSONObject("data")
        val current = XgApplications.parse(latest)
        if (!XgApplications.sameSchema(app, current))
            throw XgxtException("学校已更新表单或审批人，请返回重新打开申请并核对")
    }

    private val applicationSubmitLock = java.util.concurrent.atomic.AtomicBoolean(false)

    /** 写接口独立关闭重试和重定向；结果不确定时要求先核对申请记录。 */
    private fun writeApplication(path: String, body: okhttp3.RequestBody): JSONObject {
        val writeHttp = http.newBuilder().retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false).build()
        try {
            return writeHttp.newCall(baseBuilder(path).post(body).build()).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (response.code in listOf(301, 302, 303, 307, 308, 401, 403) || text.contains("loginCheck") && text.trimStart().startsWith("<"))
                    throw XgSubmissionException("学工登录已失效，请返回后重新进入，确认申请记录后再操作", false)
                if (!response.isSuccessful) throw XgSubmissionException("学校返回 HTTP ${response.code}，结果尚未确认，请先查看申请记录", true)
                val json = runCatching { JSONObject(text) }.getOrNull()
                    ?: throw XgSubmissionException("学校返回的数据无法确认，请先查看申请记录，不要重复提交", true)
                if (!json.has("code")) throw XgSubmissionException("学校未返回明确结果，请先查看申请记录", true)
                if (json.optInt("code", -1) != 0) {
                    val message = org.jsoup.Jsoup.parse(json.optString("msg")).text().take(160)
                    throw XgSubmissionException("学校返回：" + message.ifBlank { "操作未成功，请稍后再试" }, false)
                }
                json
            }
        } catch (e: IOException) {
            throw XgSubmissionException("网络中断，结果尚未确认，请先查看申请记录，不要重复提交", true)
        }
    }

    suspend fun uploadApplicationFile(file: java.io.File, mime: String, name: String): XgAttachment = withContext(Dispatchers.IO) {
        require(file.length() in 1..(30L * 1024 * 1024)) { "附件不能为空或超过30MB" }
        val safeName = name.substringAfterLast('/').substringAfterLast('\\').replace(Regex("[\\r\\n\"]"), "_").take(120).ifBlank { "附件" }
        val body = okhttp3.MultipartBody.Builder().setType(okhttp3.MultipartBody.FORM)
            .addFormDataPart("dir", "default")
            .addFormDataPart("file", safeName, file.asRequestBody(mime.toMediaTypeOrNull() ?: "application/octet-stream".toMediaType())).build()
        val data = writeApplication("sys/common/file/uploadingFile", body).optJSONObject("data")
            ?: throw XgSubmissionException("学校未返回附件信息，请重新选择附件", false)
        val id = data.optString("fileId")
        if (!id.matches(Regex("[0-9]+"))) throw XgSubmissionException("学校未返回有效附件编号", false)
        XgAttachment(id, safeName, mime, file.length())
    }

    suspend fun submitApplication(app: XgApplication, values: Map<String, String>, nodes: JSONArray, opinion: String): String = withContext(Dispatchers.IO) {
        require(applicationSubmitLock.compareAndSet(false, true)) { "申请正在提交，请勿重复操作" }
        try {
            require(app.modelId in XgApplications.modelIds)
            val operations = app.source.optJSONArray("flowNodeOperations") ?: JSONArray()
            require((0 until operations.length()).any { operations.getJSONObject(it).optString("operationType") == "drawup" }) { "学校未开放提交权限" }
            val payload = XgApplications.payload(app, values, nodes, opinion)
            val result = writeApplication("sys/bpm/flow/process/drawupFlow", payload.toString().toRequestBody(jsonMedia))
            result.optJSONObject("data")?.optString("flowId").orEmpty()
        } finally { applicationSubmitLock.set(false) }
    }

    suspend fun flowDetail(flow: XgFlow): XgDocument = withContext(Dispatchers.IO) {
        require(flow.flowId.matches(Regex("[0-9]+")))
        val path = "sys/bpm/flow/flowMain?method=process&flowId=${flow.flowId}"
        val html = getPage(path)
        fun variable(name: String) = Regex("var\\s+" + name + "\\s*=\\s*[\"']([^\"']*)[\"']")
            .find(html)?.groupValues?.get(1).orEmpty()
        // 使用学校本人流程页面返回的节点，不调用 addFlowPermission 提升权限。
        if (variable("flowId") != flow.flowId || variable("flowProcessId").isBlank())
            throw XgxtException("学校未返回可查看的本人流程节点")
        val data = postJson("sys/bpm/flow/process/getFlowProcessData", JSONObject()
            .put("flowId", flow.flowId).put("flowProcessId", variable("flowProcessId"))
            .put("isDrafter", variable("isDrafter"))).optJSONObject("data")
            ?: throw XgxtException("学校暂未返回流程详情")
        enrichFlow(XgxtDocuments.flow(data, flow.title, path, application = false), data)
    }

    private fun fileMetadata(ids: String): List<XgAttachment> {
        if (ids.isBlank()) return emptyList()
        if (!ids.matches(Regex("[0-9,]+"))) throw XgxtException("学校返回的附件标识无法识别")
        val rows = postJson("sys/common/file/getFiles", JSONObject().put("fileIds", ids)).optJSONArray("data") ?: JSONArray()
        return (0 until rows.length()).mapNotNull { i ->
            val item = rows.optJSONObject(i) ?: return@mapNotNull null
            val id = item.optString("fileId")
            if (!id.matches(Regex("[0-9]+"))) return@mapNotNull null
            XgAttachment(id, item.optString("fileName").ifBlank { "附件" },
                item.optString("fileContentType").ifBlank { "application/octet-stream" }, item.optLong("fileSize"))
        }
    }

    private fun flowHistory(flowId: String): XgSection {
        val all = JSONArray()
        var offset = 0
        while (true) {
            val data = postJson("sys/bpm/flow/process/processListHandler", JSONObject()
                .put("method", "getData").put("limit", 100).put("offset", offset)
                .put("order", "asc").put("sort", "")
                .put("viewCode", "sys.bpm.flow.process.list").put("params", JSONObject().put("flowId", flowId)))
                .optJSONObject("data") ?: JSONObject()
            val rows = data.optJSONArray("rows") ?: JSONArray()
            if (rows.length() == 0) break
            for (i in 0 until rows.length()) all.put(rows.getJSONObject(i))
            offset += rows.length()
            if (offset >= data.optInt("total", offset)) break
        }
        return XgxtDocuments.history(all)
    }

    private suspend fun enrichFlow(document: XgDocument, data: JSONObject): XgDocument = coroutineScope {
        val flow = data.optJSONObject("flow") ?: return@coroutineScope document
        val history = async(Dispatchers.IO) {
            try { flowHistory(flow.optString("flowId")) }
            catch (_: XgxtException) { XgSection("流转记录", listOf(XgField("history-error", "加载提示", "流转记录暂时加载失败，请重新加载详情", "text"))) }
        }
        val sections = document.sections.map { section -> section.copy(fields = section.fields.map { field ->
            async(Dispatchers.IO) { when {
                field.kind == "uploader" && field.fileIds.isNotBlank() -> try {
                    val files = fileMetadata(field.fileIds)
                    field.copy(value = if (files.isEmpty()) "学校未返回可查看的附件" else "${files.size} 个附件",
                        attachments = files, available = true)
                } catch (_: XgxtException) { field.copy(value = "附件列表暂时加载失败，请重试", available = true) }
                field.opinionConfig != null -> try {
                    val config = field.opinionConfig
                    val opinions = postJson("sys/bpm/flow/process/getFlowProcessOpinions", JSONObject()
                        .put("flowId", flow.optString("flowId"))
                        .put("nodeIds", config.optString("flowNodeIds"))
                        .put("flowModelVersionId", flow.optString("flowModelVersionId"))
                        .put("sortBy", config.optString("sortBy").ifBlank { "asc" }))
                        .optJSONObject("data")?.optJSONArray("opinions") ?: JSONArray()
                    val text = XgxtDocuments.opinions(opinions, config)
                    field.copy(value = text.ifBlank { "暂无处理意见" }, available = true)
                } catch (_: XgxtException) { field.copy(value = "审批意见暂时加载失败，请重试", available = true) }
                else -> field
            } }
        }.awaitAll()) }
        val records = history.await()
        document.copy(sections = document.sections.take(1).let { summary ->
            if (summary.firstOrNull()?.title == "流程信息") sections.take(1) + records + sections.drop(1)
            else listOf(records) + sections
        })
    }

    /** 使用学工会话下载附件，不把密码或 Cookie 放进公共网址。文件只写入 App 私有缓存。 */
    suspend fun downloadAttachment(attachment: XgAttachment, target: java.io.File): java.io.File = withContext(Dispatchers.IO) {
        require(attachment.id.matches(Regex("[0-9]+")))
        val maxBytes = 30L * 1024 * 1024
        if (attachment.size > maxBytes) throw XgxtException("附件超过30MB，请在学校网页下载")
        target.parentFile?.mkdirs()
        if (target.isFile && target.length() > 0 && (attachment.size <= 0 || target.length() == attachment.size)) return@withContext target
        val temporary = java.io.File(target.parentFile, target.name + ".part")
        try {
            for (attempt in 0..1) {
                val version = sessionVersion
                val downloaded = http.newCall(baseBuilder("sys/common/file/downloadByFileId?fileId=${attachment.id}")
                    .get().build()).execute().use { response ->
                    if (response.code in listOf(301, 302, 303, 307, 308, 401) || (response.code == 403 && attempt == 0)) false else {
                        if (!response.isSuccessful) throw XgxtException("学校返回附件下载失败（HTTP ${response.code}）")
                        val body = response.body ?: throw XgxtException("学校返回的附件为空")
                        if (body.contentLength() > maxBytes) throw XgxtException("附件超过30MB，请在学校网页下载")
                        val type = response.header("Content-Type").orEmpty()
                        if (type.contains("text/html") || type.contains("application/json"))
                            throw XgxtException("学校未返回附件文件，请刷新详情后重试")
                        var count = 0L
                        body.byteStream().use { input -> temporary.outputStream().use { output ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                count += n
                                if (count > maxBytes) throw XgxtException("附件超过30MB，请在学校网页下载")
                                output.write(buffer, 0, n)
                            }
                        } }
                        if (count == 0L || (body.contentLength() >= 0 && count != body.contentLength()))
                            throw XgxtException("附件下载不完整，请重试")
                        if (target.exists() && !target.delete()) throw XgxtException("无法替换未完整下载的附件，请重试")
                        if (!temporary.renameTo(target)) throw XgxtException("无法保存附件，请重试")
                        true
                    }
                }
                if (downloaded) return@withContext target
                if (attempt == 1) break
                synchronized(loginLock) {
                    if (version == sessionVersion) {
                        val credentials = sessionCredentials ?: throw XgxtException("学工登录已失效，请重新登录")
                        loginBlocking(credentials.first, credentials.second)
                    }
                }
            }
            throw XgxtException("学工登录已失效，请刷新详情")
        } catch (e: IOException) { throw XgxtException("附件下载中断，请检查网络后重试") }
        finally { temporary.delete() }
    }

    /** 个人信息（姓名、学号、班级、手机号、身份证后四位） */
    suspend fun personInfo(): XgPersonInfo = withContext(Dispatchers.IO) {
        val json = postJson("sys/person/getPersonInfo", JSONObject())
        val data = json.optJSONObject("data") ?: JSONObject()
        val student = data.optJSONObject("student") ?: JSONObject()
        val person = data.optJSONObject("person") ?: JSONObject()
        val idCard = person.optString("identityCard")
        XgPersonInfo(
            name = person.optString("userName").ifBlank { person.optString("nickname") },
            studentNo = student.optString("studentNo").ifBlank { person.optString("account") },
            squadName = student.optString("squadName"),
            mobile = person.optString("mobile"),
            gender = person.optString("gender"),
            identityCardMasked = if (idCard.length >= 6) "******" + idCard.takeLast(4) else ""
        )
    }

    /** 综测批次列表（学年倒序） */
    suspend fun batches(): List<XgBatch> = withContext(Dispatchers.IO) {
        val json = postJson("gxzysf/cqa/batch/getAllBatch", JSONObject())
        val arr = json.optJSONArray("data") ?: JSONArray()
        (0 until arr.length()).mapNotNull { index ->
            val obj = arr.optJSONObject(index) ?: return@mapNotNull null
            XgBatch(
                batchId = obj.optString("batchId"),
                schoolYear = obj.optString("schoolYear"),
                published = obj.optInt("publishStatus", 0) == 1
            )
        }.sortedByDescending { it.schoolYear.toIntOrNull() ?: 0 }
    }

    /** 综测成绩；不传 batchId 就是全部批次 */
    suspend fun scores(batchId: String? = null): List<XgScore> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("limit", 20)
            .put("offset", 0)
            .put("method", "getData")
            .put("order", "asc")
            .put("sort", "")
            .put("viewCode", SCORE_VIEW_CODE)
            .put("params", JSONObject().apply {
                if (!batchId.isNullOrBlank()) put("batchId", batchId)
            })
        val json = postJson("gxzysf/cqa/student/person/studentScorePersonListHandler", body, "gxzysf/cqa/student/person/studentScorePersonList")
        val rows = json.optJSONObject("data")?.optJSONArray("rows") ?: JSONArray()
        (0 until rows.length()).mapNotNull { index ->
            val obj = rows.optJSONObject(index) ?: return@mapNotNull null
            XgScore(
                schoolYear = obj.optString("schoolYear"),
                totalScore = obj.optString("totalScore"),
                avgScorePoint = obj.optString("avgScorePoint"),
                avgScorePointRank = obj.optString("avgScorePointProfessionRank"),
                dailyScore = obj.optString("dailyRatioScore"),
                secondClassScore = obj.optString("secondClassRatioScore"),
                squadRank = obj.optString("squadRank"),
                professionRank = obj.optString("professionRank")
            )
        }
    }

    /**
     * 流程申请记录。
     * @param processRole 1 = 我发起的，2 = 待我处理，3 = 我办理过的
     */
    suspend fun flows(processRole: Int, limit: Int = 30, offset: Int = 0): XgFlowPage = withContext(Dispatchers.IO) {
        val params = JSONObject().put("processRole", processRole)
        val body = JSONObject()
            .put("limit", limit)
            .put("offset", offset)
            .put("method", "getData")
            .put("order", "asc")
            .put("sort", "")
            .put("viewCode", FLOW_VIEW_CODE)
            .put("params", params)
        val json = postJson("sys/bpm/flow/flowPersonalMobList", body, "sys/bpm/flow/flowPersonalList")
        val data = json.optJSONObject("data") ?: JSONObject()
        val rows = data.optJSONArray("rows") ?: JSONArray()
        XgFlowPage(
            total = data.optInt("total", 0),
            rows = (0 until rows.length()).mapNotNull { index ->
                val obj = rows.optJSONObject(index) ?: return@mapNotNull null
                XgFlow(
                    flowId = obj.optString("flowId"),
                    title = obj.optString("flowTitle"),
                    status = obj.optString("flowStatus").toIntOrNull() ?: 0,
                    processName = obj.optString("bpmTypeFullName"),
                    createTime = obj.optString("createTime"),
                    endTime = obj.optString("endTime"),
                    flowNo = obj.optString("flowNo")
                )
            }
        )
    }

    /** 奖助学金 / 评优任务列表 */
    suspend fun aidTasks(): List<XgAidTask> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("limit", 30)
            .put("offset", 0)
            .put("method", "getData")
            .put("order", "asc")
            .put("sort", "")
            .put("viewCode", AID_VIEW_CODE)
            .put("params", JSONObject())
        val json = postJson("aid/project/task/aidProjectTaskStudentListHandler", body, "aid/project/task/aidProjectTaskStudentList")
        val rows = json.optJSONObject("data")?.optJSONArray("rows") ?: JSONArray()
        (0 until rows.length()).mapNotNull { index ->
            val obj = rows.optJSONObject(index) ?: return@mapNotNull null
            XgAidTask(
                taskId = obj.optString("taskId"),
                name = obj.optString("taskName"),
                info = obj.optString("info"),
                flowStatus = obj.optString("flowStatus").toIntOrNull() ?: -1,
                flowId = obj.optString("flowId"),
                taskStatus = obj.optString("taskStatus").toIntOrNull() ?: 0
            )
        }
    }

    /** 通知公告（宣传通知 / 学校新闻 / 部门动态） */
    suspend fun notices(rows: Int = 20): List<XgNotice> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("informationTypeIds", NOTICE_TYPE_IDS)
            .put("rows", rows)
        val json = postJson("sys/information/getInformationList", body)
        val arr = json.optJSONArray("data") ?: JSONArray()
        (0 until arr.length()).mapNotNull { index ->
            val obj = arr.optJSONObject(index) ?: return@mapNotNull null
            XgNotice(
                informationId = obj.optString("informationId"),
                title = obj.optString("informationTitle"),
                publishTime = obj.optString("publishTime"),
                orgName = obj.optString("orgName"),
                author = obj.optString("author"),
                isNew = obj.optBoolean("isNew", false)
            )
        }
    }
}
