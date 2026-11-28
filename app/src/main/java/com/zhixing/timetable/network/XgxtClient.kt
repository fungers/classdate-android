package com.zhixing.timetable.network

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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
    /** 状态文案：1 审批中 / 2 已完成 / 3 已驳回 / 4 已作废 */
    val statusText: String
        get() = when (status) {
            1 -> "审批中"
            2 -> "已完成"
            3 -> "已驳回"
            4 -> "已取消"
            else -> "已结束"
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

    private var csrfToken: String = ""

    private val http: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun clearSession() {
        cookieJar.clear()
        csrfToken = ""
    }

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
        val keyBytes = Base64.decode(LOGIN_PUBLIC_KEY, Base64.NO_WRAP)
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, publicKey)
        val encrypted = cipher.doFinal(hex.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    private fun parseCsrf(html: String): String =
        Regex("name=\"_csrf\" content=\"([^\"]+)\"").find(html)?.groupValues?.getOrNull(1).orEmpty()

    /** 登录。失败抛 [XgxtException]，message 可直接展示。 */
    suspend fun login(username: String, password: String) = withContext(Dispatchers.IO) {
        if (username.isBlank() || password.isBlank()) throw XgxtException("学工账号或密码为空")
        clearSession()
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
    }

    private fun friendlyMessage(raw: String): String {
        // 后端把失败原因包在 JSON 字符串里，形如 {"failureMsg":"...","failureTag":"1"}
        val inner = runCatching { JSONObject(raw) }.getOrNull()
        val msg = inner?.optString("failureMsg").orEmpty()
        return when {
            msg.contains("密码") -> "密码不对，去学工页面右上角改一下密码"
            msg.contains("锁定") -> "账号被锁了，先去网页端解锁"
            msg.isNotBlank() -> msg
            else -> raw.take(80)
        }
    }

    private fun postJson(path: String, body: JSONObject, referer: String = "sys/portal"): JSONObject {
        val request = baseBuilder(path, referer)
            .post(body.toString().toRequestBody(jsonMedia))
            .build()
        val text = try {
            http.newCall(request).execute().use { response ->
                if (response.code == 401 || response.code == 302) {
                    throw XgxtException("学工会话已失效，重新进入一次")
                }
                response.body?.string().orEmpty()
            }
        } catch (e: XgxtException) {
            throw e
        } catch (e: IOException) {
            throw XgxtException("网络异常，稍后重试")
        }
        val json = runCatching { JSONObject(text) }.getOrNull()
            ?: throw XgxtException("学工返回格式异常")
        if (json.optInt("code", 0) != 0) {
            throw XgxtException(json.optString("msg").ifBlank { "学工系统返回异常" })
        }
        return json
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
    suspend fun flows(processRole: Int, limit: Int = 30): XgFlowPage = withContext(Dispatchers.IO) {
        val params = JSONObject().put("processRole", processRole)
        val body = JSONObject()
            .put("limit", limit)
            .put("offset", 0)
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
