package com.zhixing.timetable
import com.zhixing.timetable.network.*
import org.junit.Assert.*
import org.junit.Test
import java.io.EOFException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class JwglErrorsTest {
 @Test fun statusCodesAreReadable() {
  for (code in listOf(500,502,503,504,429,403,404)) {
   assertTrue(JwglErrors.http(code).startsWith("教务系统返回 $code"))
   assertTrue(JwglErrors.http(code).endsWith("请稍后再试"))
  }
 }
 @Test fun proxyErrorWithSuccessStatusIsRejected() {
  for (body in listOf("", "<html><title>502 Bad Gateway</title></html>", "<title>系统维护</title>")) {
   try { JwglErrors.checkBody(body); fail("应识别错误页面") } catch (e: JwglException) { assertTrue(e.message!!.contains("请稍后再试")) }
  }
 }
 @Test fun regularPagesAndEmptyListsAreAllowed() {
  listOf("<title>学生课表查询</title><script>var code=502</script>", "{\"kbList\":[]}", "{\"items\":[]}").forEach(JwglErrors::checkBody)
 }
 @Test fun timeoutDoesNotBlamePassword() {
  assertEquals("教务系统响应超时，请稍后再试",JwglErrors.message(SocketTimeoutException("private")))
 }
 @Test fun credentialRejectionPointsToInAppPasswordUpdate() {
  val message = JwglErrors.credentialRejected()
  assertTrue(message.contains("可能是学校已更新密码"))
  assertTrue(message.contains("更新教务密码"))
 }
 @Test fun networkErrorsExposeSpecificReasons() {
  assertTrue(JwglErrors.message(UnknownHostException("dns")).contains("域名"))
  assertTrue(JwglErrors.message(ConnectException("refused")).contains("拒绝"))
  assertTrue(JwglErrors.message(SSLException("cert")).contains("安全连接"))
  assertTrue(JwglErrors.message(SocketException("reset")).contains("中断"))
  assertTrue(JwglErrors.message(EOFException("eof")).contains("中断"))
 }
 @Test fun toSyncExceptionPreservesCodeAndPasswordReset() {
  val reset = PasswordResetInfo(reason = "密码已过期", studentName = "测试同学", username = "26081180220", minLength = 8, maxLength = 16)
  val jwgl = JwglException("教务系统提示：密码已过期", JwglErrorCode.PASSWORD_CHANGE_REQUIRED, reset)
  val sync = JwglErrors.toSyncException(jwgl)
  assertEquals(JwglErrorCode.PASSWORD_CHANGE_REQUIRED, sync.code)
  assertEquals("密码已过期", sync.passwordReset?.reason)
  assertEquals("测试同学", sync.passwordReset?.studentName)
 }
}
