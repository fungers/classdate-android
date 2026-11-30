package com.zhixing.timetable

import com.zhixing.timetable.network.XgxtClient
import com.zhixing.timetable.network.XgxtException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.net.ServerSocket
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

class XgxtClientTest {
    @Test fun applicationSubmitPostsExactlyOnceAndUsesSchoolPayload() = runBlocking {
        val server = StubServer()
        var writes = 0
        val app = XgApplicationsTest.fixture()
        server.createContext("/sys/bpm/flow/process/drawupFlow") {
            writes++
            val body = JSONObject(String(it.body, Charsets.UTF_8))
            assertEquals(app.versionId, body.getString("flowModelVersionId"))
            assertEquals("drawup", body.getString("submitMethod"))
            assertEquals(1, body.getJSONArray("targetNodes").length())
            it.reply("""{"code":0,"data":{"flowId":"888"}}""")
        }
        server.start()
        try {
            val client = XgxtClient("http://127.0.0.1:${server.port}/")
            assertEquals("888", client.submitApplication(app, XgApplicationsTest.filled(app), app.source.getJSONArray("targetNodes"), "本地模拟"))
            assertEquals(1, writes)
        } finally { server.stop() }
    }

    @Test fun applicationWriteNeverReloginsOrFollowsRedirects() = runBlocking {
        val server = StubServer()
        var writes = 0; var logins = 0
        server.createContext("/sys/bpm/flow/process/drawupFlow") {
            writes++; it.responseHeaders["Location"] = "/login"; it.reply("", 302)
        }
        server.createContext("/login") { logins++; it.reply("unexpected login") }
        server.start()
        try {
            val app = XgApplicationsTest.fixture()
            val client = XgxtClient("http://127.0.0.1:${server.port}/")
            try { client.submitApplication(app, XgApplicationsTest.filled(app), app.source.getJSONArray("targetNodes"), ""); fail("重定向不能视为提交成功") }
            catch (e: com.zhixing.timetable.network.XgSubmissionException) { assertFalse(e.uncertain) }
            assertEquals(1, writes); assertEquals(0, logins)
        } finally { server.stop() }
    }

    @Test fun ambiguousWriteResponseIsNotRetriedOrClaimedSuccessful() = runBlocking {
        for (response in listOf("<html>502 gateway</html>", "{}")) {
            val server = StubServer(); var writes = 0
            server.createContext("/sys/bpm/flow/process/drawupFlow") { writes++; it.reply(response) }
            server.start()
            try {
                val app = XgApplicationsTest.fixture()
                val client = XgxtClient("http://127.0.0.1:${server.port}/")
                try { client.submitApplication(app, XgApplicationsTest.filled(app), app.source.getJSONArray("targetNodes"), ""); fail("结果不明不能视为成功") }
                catch (e: com.zhixing.timetable.network.XgSubmissionException) { assertTrue(e.uncertain) }
                assertEquals(1, writes)
            } finally { server.stop() }
        }
    }

    @Test fun invalidApplicationNeverCallsSubmissionEndpoint() = runBlocking {
        val server = StubServer(); var writes = 0
        server.createContext("/sys/bpm/flow/process/drawupFlow") { writes++; it.reply("{\"code\":0}") }
        server.start()
        try {
            val app = XgApplicationsTest.fixture()
            val client = XgxtClient("http://127.0.0.1:${server.port}/")
            try { client.submitApplication(app, app.values, app.source.getJSONArray("targetNodes"), ""); fail("空表单不能提交") }
            catch (_: IllegalArgumentException) { }
            assertEquals(0, writes)
        } finally { server.stop() }
    }

    @Test fun attachmentUploadUsesMultipartAndRequiresSchoolFileId() = runBlocking {
        val server = StubServer(); var uploads = 0
        server.createContext("/sys/common/file/uploadingFile") {
            uploads++
            val body = String(it.body, Charsets.UTF_8)
            assertTrue(body.contains("name=\"file\""))
            assertTrue(body.contains("name=\"dir\""))
            assertTrue(body.contains("sample attachment"))
            it.reply("""{"code":0,"data":{"fileId":"999"}}""")
        }
        val file = java.nio.file.Files.createTempFile("xg-upload-test", ".txt").toFile().apply { writeText("sample attachment") }
        server.start()
        try {
            val client = XgxtClient("http://127.0.0.1:${server.port}/")
            val result = client.uploadApplicationFile(file, "text/plain", "sample.txt")
            assertEquals("999", result.id)
            assertEquals(1, uploads)
        } finally { server.stop(); file.delete() }
    }

    @Test fun selectorUsesSchoolSearchParamsAndCorrectTypeIds() = runBlocking {
        val server = StubServer()
        server.createContext("/school/core/student/org/select/studentSelectListHandler") {
            val body = JSONObject(String(it.body, Charsets.UTF_8))
            assertEquals("示例", body.getJSONObject("params").getString("searchText"))
            assertEquals("1", body.getJSONObject("params").getString("studentStatus"))
            assertEquals("44", body.getJSONObject("params").getString("squadId"))
            assertEquals(30, body.getInt("offset"))
            it.reply("""{"code":0,"data":{"total":31,"rows":[{"studentId":"33","studentName":"示例学生","studentNo":"TEST33","squadName":"示例班"}]}}""")
        }
        server.start()
        try {
            val client = XgxtClient("http://127.0.0.1:${server.port}/")
            val page = client.applicationChoices("student", "示例", 30, "44")
            assertEquals("33", page.rows.single().id)
            assertEquals("示例学生", page.rows.single().name)
            assertEquals(31, page.total)
        } finally { server.stop() }
    }

    @Test fun selectorAllowsDefaultRosterWithoutSearchText() = runBlocking {
        val server = StubServer()
        server.createContext("/school/core/student/org/select/studentSelectListHandler") {
            val body = JSONObject(String(it.body, Charsets.UTF_8))
            assertEquals("", body.getJSONObject("params").getString("searchText"))
            assertEquals("1", body.getJSONObject("params").getString("studentStatus"))
            assertFalse(body.getJSONObject("params").has("squadId"))
            it.reply("""{"code":0,"data":{"total":1,"rows":[{"studentId":"35","studentName":"默认名单学生","studentNo":"TEST35","squadName":"示例班"}]}}""")
        }
        server.start()
        try {
            val client = XgxtClient("http://127.0.0.1:${server.port}/")
            val page = client.applicationChoices("student", "", 0)
            assertEquals("默认名单学生", page.rows.single().name)
            assertEquals(1, page.total)
        } finally { server.stop() }
    }

    private class StubRequest(val socket: Socket, val body: ByteArray) {
        val responseHeaders = mutableMapOf<String, String>()
        fun reply(body: String, status: Int = 200) {
            val bytes = body.toByteArray(Charsets.UTF_8)
            val headers = "HTTP/1.1 $status Test\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n" +
                responseHeaders.entries.joinToString("") { "${it.key}: ${it.value}\r\n" } + "\r\n"
            socket.getOutputStream().apply { write(headers.toByteArray()); write(bytes); flush() }
        }
    }
    private class StubServer {
        private val socket = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val port get() = socket.localPort
        private val routes = ConcurrentHashMap<String, (StubRequest) -> Unit>()
        @Volatile private var running = true
        @Volatile var failure: Throwable? = null
        private val worker = Thread {
            while (running) {
                try {
                    socket.accept().use { client ->
                        client.soTimeout = 5000
                        val input = client.getInputStream().buffered()
                        fun line(): String {
                            val result = StringBuilder()
                            while (true) {
                                val b = input.read()
                                if (b == -1 || b == 10) return result.toString().trimEnd('\r')
                                result.append(b.toChar())
                            }
                        }
                        val first = line()
                        if (first.isNotEmpty()) {
                            val path = first.split(' ')[1].substringBefore('?')
                            var length = 0
                            while (true) {
                                val header = line()
                                if (header.isEmpty()) break
                                if (header.startsWith("Content-Length:", true)) length = header.substringAfter(':').trim().toInt()
                            }
                            val body = ByteArray(length)
                            var offset = 0
                            while (offset < length) { val n = input.read(body, offset, length - offset); if (n < 0) break; offset += n }
                            val request = StubRequest(client, body)
                            routes[path]?.invoke(request) ?: request.reply("", 404)
                        }
                    }
                } catch (e: Exception) { if (running) failure = e }
            }
        }.apply { isDaemon = true }
        fun createContext(path: String, block: (StubRequest) -> Unit) { routes[path] = block }
        fun start() { worker.start() }
        fun stop() { running = false; socket.close(); worker.join(3000); failure?.let { throw AssertionError(it) } }
    }

    @Test fun attachmentUsesSessionRetriesExpiredReadAndCachesCompleteBytes() = runBlocking {
        val server = StubServer()
        var downloads = 0
        server.createContext("/login") { it.reply("<meta name=\"_csrf\" content=\"test-token\">") }
        server.createContext("/loginCheck") { it.reply("{\"code\":0}") }
        server.createContext("/sys/common/file/downloadByFileId") {
            downloads++
            if (downloads == 1) it.reply("", 401)
            else {
                it.responseHeaders["Content-Type"] = "application/octet-stream"
                it.reply("sample-file")
            }
        }
        val dir = java.nio.file.Files.createTempDirectory("xgxt-test").toFile()
        val file = java.io.File(dir, "example.bin")
        server.start()
        try {
            val client = XgxtClient("http://127.0.0.1:${server.port}/")
            client.login("test-account", "test-password")
            val attachment = com.zhixing.timetable.network.XgAttachment("123", "example.bin", size = 11)
            assertEquals("sample-file", client.downloadAttachment(attachment, file).readText())
            assertEquals(2, downloads)
            client.downloadAttachment(attachment, file)
            assertEquals(2, downloads)
            assertFalse(java.io.File(dir, "example.bin.part").exists())
        } finally { server.stop(); file.delete(); dir.delete() }
    }

    @Test fun attachmentErrorPageIsNeverSavedAsAFile() = runBlocking {
        val server = StubServer()
        server.createContext("/sys/common/file/downloadByFileId") {
            it.responseHeaders["Content-Type"] = "application/json"
            it.reply("{\"code\":1,\"msg\":\"no file\"}")
        }
        val dir = java.nio.file.Files.createTempDirectory("xgxt-test").toFile()
        val file = java.io.File(dir, "example.bin")
        server.start()
        try {
            val client = XgxtClient("http://127.0.0.1:${server.port}/")
            try {
                client.downloadAttachment(com.zhixing.timetable.network.XgAttachment("123", "example.bin"), file)
                fail("不应把错误响应保存为附件")
            } catch (_: XgxtException) { assertFalse(file.exists()) }
        } finally { server.stop(); file.delete(); dir.delete() }
    }

    @Test fun expiredCsrf403ReloginsOnlyOnceForARead() = runBlocking {
        val server = StubServer()
        var logins = 0
        var reads = 0
        server.createContext("/login") { it.reply("<meta name=\"_csrf\" content=\"test-token\">") }
        server.createContext("/loginCheck") { logins++; it.reply("{\"code\":0}") }
        server.createContext("/sys/person/getPersonInfo") {
            reads++
            if (reads == 1) it.reply("", 403) else it.reply("{\"code\":0,\"data\":{}}")
        }
        server.start()
        try {
            val client = XgxtClient("http://127.0.0.1:${server.port}/")
            client.login("test-account", "test-password")
            client.personInfo()
            assertEquals(2, logins)
            assertEquals(2, reads)
        } finally { server.stop() }
    }

    @Test fun expiredReadReloginsOnceAndKeepsPagingParameters() = runBlocking {
        val server = StubServer()
        var logins = 0
        var reads = 0
        var offset = -1
        server.createContext("/login") { it.reply("<meta name=\"_csrf\" content=\"test-token\">") }
        server.createContext("/loginCheck") { logins++; it.reply("{\"code\":0}") }
        server.createContext("/sys/bpm/flow/flowPersonalMobList") {
            reads++
            offset = JSONObject(String(it.body)).getInt("offset")
            if (reads == 1) {
                it.responseHeaders["Location"] = "/login"
                it.reply("", 302)
            } else it.reply("""{"code":0,"data":{"total":35,"rows":[{"flowId":"123","flowTitle":"测试申请"}]}}""")
        }
        server.start()
        try {
            val client = XgxtClient("http://127.0.0.1:${server.port}/")
            client.login("test-account", "test-password")
            val page = client.flows(1, offset = 30)
            assertEquals(2, logins)
            assertEquals(2, reads)
            assertEquals(30, offset)
            assertEquals(35, page.total)
            assertEquals("123", page.rows.single().flowId)
            client.clearSession()
        } finally { server.stop() }
    }

    @Test fun persistentExpiryStopsAndServerStackTraceIsHidden() = runBlocking {
        val server = StubServer()
        var logins = 0
        var expired = true
        server.createContext("/login") { it.reply("<meta name=\"_csrf\" content=\"test-token\">") }
        server.createContext("/loginCheck") { logins++; it.reply("{\"code\":0}") }
        server.createContext("/sys/person/getPersonInfo") {
            if (expired) it.reply("", 401)
            else it.reply("""{"code":1,"msg":"java.lang.IllegalStateException: SQL internal trace"}""")
        }
        server.start()
        try {
            val client = XgxtClient("http://127.0.0.1:${server.port}/")
            client.login("test-account", "test-password")
            try { client.personInfo(); fail("应提示登录失效") }
            catch (e: XgxtException) { assertTrue(e.message.orEmpty().contains("重新登录")) }
            assertEquals(2, logins)
            expired = false
            try { client.personInfo(); fail("应隐藏后端堆栈") }
            catch (e: XgxtException) { assertFalse(e.message.orEmpty().contains("SQL")) }
        } finally { server.stop() }
    }
}
