package com.zhixing.timetable

import com.zhixing.timetable.network.JwglErrorCode
import com.zhixing.timetable.network.JwglException
import com.zhixing.timetable.network.JwglPageDetector
import com.zhixing.timetable.network.JwglxtClient
import com.zhixing.timetable.network.PasswordPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class JwglPasswordChangeTest {

    companion object {
        private const val TEST_ID = "26081180220"
        private const val TEST_NAME = "测试同学"
        private const val OLD_PWD = "Old@9527aA"
        private const val NEW_PWD = "New@7381bB"

        private val LOGIN_HTML = """
            <html><body>
              <input id="yhm" name="yhm" type="text" />
              <input id="csrftoken" name="csrftoken" type="hidden" value="csrf-123" />
              <input id="mmsfjm" name="mmsfjm" type="hidden" value="0" />
            </body></html>
        """.trimIndent()

        private val RESET_HTML = """
            <!doctype html><html><head><title>教学管理信息服务平台</title></head><body>
              <span id="xtmc">广西职业师范学院-教学管理信息服务平台</span>
              <form id="ajaxForm" name="ajaxForm" action="/jwglxt/xtgl/mmgl_xgRsaMm.html" method="post">
                <input type="hidden" id="yhm" name="yhm" value="$TEST_ID" />
                <input type="hidden" name="doType" value="save" />
                <input type="hidden" id="sfcyxmmkl" name="sfcyxmmkl" value="1" />
                <input type="hidden" id="mmsfjm" name="mmsfjm" value="0" />
                <input type="hidden" id="min" name="min" value="8" />
                <input type="hidden" id="max" name="max" value="16" />
                <div class="alert alert-warning">
                  <h4 class="alert-heading">请重置密码！</h4>
                  <pre class="alert-warning">您的密码保持不变已超过规定时间，需要修改。</pre>
                </div>
                <input class="form-control" value="$TEST_NAME" disabled />
                <input type="password" name="ymm" id="ymm" />
                <input type="password" name="mm" id="mm" />
                <input type="password" name="nmm" id="nmm" />
              </form>
              <script src="/jwglxt/js/globalweb/comp/xtgl/yhgl/xgMmQz.js"></script>
            </body></html>
        """.trimIndent()

        private val HOME_HTML = "<html><head><title>教学管理信息服务平台</title></head><body>index_initMenu</body></html>"

        private val KB_INDEX_HTML = """
            <html><body>
              <select id="xnm"><option value="2026" selected="selected">2026-2027</option></select>
              <select id="xqm"><option value="3" selected="selected">1</option></select>
            </body></html>
        """.trimIndent()

        private val KB_JSON = """
            {
              "kbList": [
                {"kcmc":"数据结构","xqj":"2","jcs":"3-4节","xm":"李老师","cdmc":"2教201","zcd":"1-16周"}
              ],
              "xsxx": {"XM":"$TEST_NAME","XH":"$TEST_ID","BJMC":"26软件1班","XNMC":"2026-2027","XQMMC":"1"}
            }
        """.trimIndent()
    }

    @Test
    fun passwordPolicyValidatesSchoolRulesAndNormalizesFullWidth() {
        assertEquals(OLD_PWD, PasswordPolicy.normalizePassword("　Ｏｌｄ＠９５２７ａＡ\u200b "))
        assertEquals(TEST_ID, PasswordPolicy.normalizeStudentId(" ２６０８１１８０２２０ "))

        assertTrue(PasswordPolicy.validate(NEW_PWD, "1", 8, 16, TEST_ID).ok)
        assertFalse(PasswordPolicy.validate("Ab1!", "1", 8, 16, TEST_ID).ok)
        assertFalse(PasswordPolicy.validate("Abcd1234!", "1", 8, 16, TEST_ID).ok)
        assertFalse(PasswordPolicy.validate("Qwe73819@A", "1", 8, 16, TEST_ID).ok)
        assertFalse(PasswordPolicy.validate("${TEST_ID}aA@", "1", 8, 16, TEST_ID).ok)
        assertFalse(PasswordPolicy.validate("Abcdefg888", "1", 8, 16, TEST_ID).ok)
    }

    @Test
    fun detectorDistinguishesResetPageEvalPageAndUnknownNotice() {
        assertTrue(JwglPageDetector.isPasswordResetPage(RESET_HTML))
        assertFalse(JwglPageDetector.isLoginPage(RESET_HTML))
        assertFalse(JwglPageDetector.isHomePage(RESET_HTML))

        val block = JwglPageDetector.detectLoginBlock(
            "https://jw.gxvnu.edu.cn/jwglxt/xtgl/index_initMenu.html",
            RESET_HTML
        )
        assertNotNull(block)
        assertEquals(JwglErrorCode.PASSWORD_CHANGE_REQUIRED, block!!.code)
        assertTrue(block.message!!.contains("您的密码保持不变已超过规定时间，需要修改。"))
        assertEquals(TEST_NAME, block.passwordReset?.studentName)
        assertEquals(TEST_ID, block.passwordReset?.username)
        assertEquals(8, block.passwordReset?.minLength)
        assertEquals(16, block.passwordReset?.maxLength)

        val evalBlock = JwglPageDetector.detectLoginBlock(
            "https://jw.gxvnu.edu.cn/jwglxt/xspjgl/xspj_cxXspjIndex.html",
            "<html><head><title>学生评价</title></head><body>请评价并提交</body></html>"
        )
        assertEquals(JwglErrorCode.EVALUATION_REQUIRED, evalBlock?.code)

        val hint = JwglPageDetector.extractPageHint(
            "<html><head><title>学籍核对通知</title></head><body><div class=\"alert alert-warning\">请先完成2026学年学籍信息确认</div></body></html>"
        )
        assertEquals("请先完成2026学年学籍信息确认", hint)
    }

    @Test
    fun endToEndForceResetChangePasswordAndFetchTimetable() = runBlocking {
        val changed = AtomicBoolean(false)
        val loggedOut = AtomicBoolean(false)
        val lastSubmit = AtomicReference<Map<String, String>>(emptyMap())

        withLocalServer({ req ->
            val path = req.path
            val method = req.method
            val cookie = req.headers["cookie"].orEmpty()
            when {
                path.endsWith("/xtgl/login_slogin.html") && method == "GET" -> {
                    SimpleResponse(200, LOGIN_HTML, listOf("Set-Cookie" to "JSESSIONID=sid_init; Path=/jwglxt"))
                }
                path.endsWith("/xtgl/login_slogin.html") && method == "POST" -> {
                    SimpleResponse(
                        302,
                        "",
                        listOf(
                            "Set-Cookie" to "JSESSIONID=sid_logged; Path=/jwglxt",
                            "Location" to "/jwglxt/xtgl/index_initMenu.html"
                        )
                    )
                }
                path.endsWith("/xtgl/index_initMenu.html") -> {
                    assertTrue(cookie.contains("JSESSIONID=sid_logged"))
                    SimpleResponse(200, if (changed.get()) HOME_HTML else RESET_HTML)
                }
                path.endsWith("/xtgl/mmgl_cxCheckRsaYhMm.html") -> {
                    SimpleResponse(200, "true")
                }
                path.endsWith("/xtgl/mmgl_xgRsaMm.html") -> {
                    lastSubmit.set(parseForm(req.body))
                    changed.set(true)
                    SimpleResponse(200, "\"修改密码成功！\"")
                }
                path.endsWith("/logout") -> {
                    loggedOut.set(true)
                    SimpleResponse(200, "ok")
                }
                path.endsWith("/kbcx/xskbcx_cxXskbcxIndex.html") -> {
                    SimpleResponse(200, if (changed.get()) KB_INDEX_HTML else "<html><body>无功能权限</body></html>")
                }
                path.endsWith("/kbcx/xskbcx_cxXsKb.html") -> {
                    SimpleResponse(200, KB_JSON)
                }
                else -> SimpleResponse(404, "not found")
            }
        }) { port ->
            val client = JwglxtClient("http://127.0.0.1:$port/jwglxt")

            // 1. 首次登录被强制改密拦截，精确抛出 PASSWORD_CHANGE_REQUIRED 与原因
            try {
                client.login(TEST_ID, OLD_PWD)
                fail("应抛出 PASSWORD_CHANGE_REQUIRED")
            } catch (e: JwglException) {
                assertEquals(JwglErrorCode.PASSWORD_CHANGE_REQUIRED, e.code)
                assertTrue(e.message!!.contains("您的密码保持不变已超过规定时间，需要修改。"))
            }

            // 2. 应用内直连改密
            val res = client.changePassword(TEST_ID, OLD_PWD, NEW_PWD)
            assertTrue(res.ok)
            assertTrue(loggedOut.get())
            assertEquals("save", lastSubmit.get()["doType"])
            assertEquals(OLD_PWD, lastSubmit.get()["ymm"])
            assertEquals(NEW_PWD, lastSubmit.get()["mm"])

            // 3. 改密后重新登录并成功拉取课表
            client.login(TEST_ID, NEW_PWD)
            val timetable = client.fetchTimetable()
            assertEquals(1, timetable.courses.size)
            assertEquals("数据结构", timetable.courses[0].name)
        }
    }

    @Test
    fun unknownNoticePageSurfacesRealServerHint() = runBlocking {
        withLocalServer({ req ->
            when {
                req.path.endsWith("/xtgl/login_slogin.html") && req.method == "GET" -> {
                    SimpleResponse(200, LOGIN_HTML, listOf("Set-Cookie" to "JSESSIONID=sid_init; Path=/jwglxt"))
                }
                req.path.endsWith("/xtgl/login_slogin.html") && req.method == "POST" -> {
                    SimpleResponse(302, "", listOf("Location" to "/jwglxt/xtgl/custom_notice.html"))
                }
                req.path.endsWith("/xtgl/custom_notice.html") -> {
                    SimpleResponse(
                        200,
                        "<html><head><title>学籍核对通知</title></head><body><div class=\"alert alert-warning\">请先完成2026学年学籍信息确认</div></body></html>"
                    )
                }
                else -> SimpleResponse(404, "not found")
            }
        }) { port ->
            val client = JwglxtClient("http://127.0.0.1:$port/jwglxt")
            try {
                client.login(TEST_ID, OLD_PWD)
                fail("应透出未知提示页原文")
            } catch (e: JwglException) {
                assertTrue(e.message!!.contains("请先完成2026学年学籍信息确认"))
            }
        }
    }

    private data class SimpleRequest(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val body: String
    )

    private data class SimpleResponse(
        val status: Int,
        val body: String,
        val headers: List<Pair<String, String>> = emptyList()
    )

    private suspend fun withLocalServer(
        handler: (SimpleRequest) -> SimpleResponse,
        block: suspend (Int) -> Unit
    ) {
        val serverSocket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val running = AtomicBoolean(true)
        val acceptThread = thread(isDaemon = true) {
            while (running.get()) {
                val socket = try {
                    serverSocket.accept()
                } catch (_: Exception) {
                    break
                }
                handleSocket(socket, handler)
            }
        }
        try {
            block(serverSocket.localPort)
        } finally {
            running.set(false)
            runCatching { serverSocket.close() }
            acceptThread.join(1000)
        }
    }

    private fun handleSocket(socket: Socket, handler: (SimpleRequest) -> SimpleResponse) {
        socket.use { s ->
            val input = BufferedInputStream(s.getInputStream())
            val headerLine = readAsciiLine(input) ?: return
            val parts = headerLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val path = parts[1].substringBefore('?')

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val key = line.substring(0, colon).trim().lowercase()
                    val value = line.substring(colon + 1).trim()
                    headers[key] = headers[key]?.let { "$it; $value" } ?: value
                }
            }

            val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
            val bodyBytes = if (contentLength > 0) {
                val buf = ByteArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val n = input.read(buf, read, contentLength - read)
                    if (n <= 0) break
                    read += n
                }
                buf.copyOf(read)
            } else {
                ByteArray(0)
            }

            val resp = handler(SimpleRequest(method, path, headers, String(bodyBytes, Charsets.UTF_8)))
            val respBytes = resp.body.toByteArray(Charsets.UTF_8)
            val reason = if (resp.status == 302) "Found" else if (resp.status == 200) "OK" else "Error"
            val out = s.getOutputStream()
            val head = buildString {
                append("HTTP/1.1 ${resp.status} $reason\r\n")
                append("Content-Type: text/html; charset=UTF-8\r\n")
                append("Content-Length: ${respBytes.size}\r\n")
                append("Connection: close\r\n")
                resp.headers.forEach { (k, v) -> append("$k: $v\r\n") }
                append("\r\n")
            }
            out.write(head.toByteArray(Charsets.ISO_8859_1))
            out.write(respBytes)
            out.flush()
        }
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (baos.size() == 0) null else String(baos.toByteArray(), Charsets.ISO_8859_1)
            }
            if (b == '\n'.code) {
                val bytes = baos.toByteArray()
                val len = if (prev == '\r'.code && bytes.isNotEmpty()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.ISO_8859_1)
            }
            baos.write(b)
            prev = b
        }
    }

    private fun parseForm(body: String): Map<String, String> =
        body.split("&")
            .filter { it.contains("=") }
            .associate { pair ->
                val idx = pair.indexOf('=')
                URLDecoder.decode(pair.substring(0, idx), "UTF-8") to
                    URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
            }
}
