package com.zhixing.timetable
import com.zhixing.timetable.network.*
import org.junit.Assert.*
import org.junit.Test
import java.net.SocketTimeoutException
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
}
