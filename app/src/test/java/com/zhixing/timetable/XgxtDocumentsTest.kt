package com.zhixing.timetable

import com.zhixing.timetable.network.XgFlow
import com.zhixing.timetable.network.XgxtDocuments
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

class XgxtDocumentsTest {
    private fun config(vararg pairs: Pair<String, Any>): String = Base64.getEncoder()
        .encodeToString(JSONObject(mapOf(*pairs)).toString().toByteArray(Charsets.UTF_8))

    @Test fun flowStatusMatchesSchoolAndDraftIsSeparateFromAll() {
        val rows = (0..4).map { XgFlow(flowId = "$it", status = it) }
        assertEquals(5, XgxtDocuments.filterFlows(rows, "", -1).size)
        for (status in 0..4) assertEquals(listOf("$status"), XgxtDocuments.filterFlows(rows, "", status).map { it.flowId })
        assertEquals(listOf("草稿", "办理中", "已完成", "已终止", "已撤销"), rows.map { it.statusText })
    }

    @Test fun historySortsByTimeDeduplicatesAndKeepsPendingState() {
        val rows = JSONArray("""[
            {"flowProcessId":"2","nodeName":"审核","processStatus":0,"receiptTime":"2026-11-28 11:00","handlerName":"老师乙"},
            {"flowProcessId":"1","nodeName":"申请","processStatus":1,"operationName":"提交","processTime":"2026-11-28 10:00","processUserName":"同学甲","processOpinion":"<p>申请内容</p>"},
            {"flowProcessId":"1","nodeName":"重复","processStatus":1}]
        """)
        val section = XgxtDocuments.history(rows)
        assertEquals(2, section.fields.size)
        assertTrue(section.fields[0].label.contains("提交"))
        assertTrue(section.fields[0].value.contains("申请内容"))
        assertTrue(section.fields[1].label.contains("待处理"))
        assertTrue(section.fields[1].value.contains("老师乙"))
        assertFalse(section.fields[1].label.contains("通过"))
    }

    @Test fun emptyHistoryAndDiscardedRecordAreExplicit() {
        assertTrue(XgxtDocuments.history(JSONArray()).fields.single().value.contains("暂未返回"))
        val row = JSONArray("""[{"flowProcessId":"1","nodeName":"审核","discardOpinion":1}]""")
        assertTrue(XgxtDocuments.history(row).fields.single().label.contains("已作废"))
    }

    @Test fun noticesCollectOnlySchoolFileIdsAndDeduplicate() {
        val data = JSONObject().put("attachmentId", "123,456").put("contentAttachmentId", "789")
            .put("contentAttachmentDlFlag", 1).put("informationContent", """
                <img src="/sys/common/file/imgView?fileId=123">
                <img src="https://xgxt.gxvnu.edu.cn/sys/common/file/imgView?fileId=101">
                <img src="https://external.example/sys/common/file/imgView?fileId=999">
                <img src="http://xgxt.gxvnu.edu.cn/sys/common/file/imgView?fileId=777">
                <img src="data:image/png;base64,AAAA">
            """)
        assertEquals("123,456,789,101", XgxtDocuments.noticeFileIds(data))
        assertEquals("", XgxtDocuments.noticeFileIds(data, allowDownloads = false))
    }

    @Test fun restrictedBodyAttachmentIsNotOfferedForDownload() {
        val data = JSONObject().put("attachmentId", "123").put("contentAttachmentId", "456")
            .put("contentAttachmentDlFlag", 0)
        assertEquals("123", XgxtDocuments.noticeFileIds(data))
    }

    @Test fun flowSearchCombinesStatusWithTitleNumberAndDate() {
        val rows = listOf(
            com.zhixing.timetable.network.XgFlow(flowId = "1", title = "班级活动申请", status = 2, flowNo = "ABC-123", createTime = "2026-11-28"),
            com.zhixing.timetable.network.XgFlow(flowId = "2", title = "请假申请", status = 1, flowNo = "ABC-456", createTime = "2026-11-27"))
        assertEquals(listOf("1"), XgxtDocuments.filterFlows(rows, " abc-123 ", -1).map { it.flowId })
        assertEquals(listOf("1"), XgxtDocuments.filterFlows(rows, "2026-11-28", 2).map { it.flowId })
        assertTrue(XgxtDocuments.filterFlows(rows, "请假", 2).isEmpty())
        assertEquals(2, XgxtDocuments.filterFlows(rows, "", -1).size)
    }

    @Test fun submittedCamelCaseDataMatchesUnderscoreTemplateIncludingPersonText() {
        val name = config("ctrlName" to "fd_applicant_text", "ctrlTitle" to "申请人")
        val subject = config("ctrlName" to "fd_activity_subject", "ctrlTitle" to "活动主题")
        val fields = XgxtDocuments.fields("""<span class="form-ctrl-org-text" data-element-config="$name"></span>
            <span class="form-ctrl-textbox" data-element-config="$subject"></span>""",
            JSONObject().put("fdApplicantText", "示例学生").put("fdActivitySubject", "班级主题活动"))
        assertEquals(listOf("示例学生", "班级主题活动"), fields.map { it.value })
        assertTrue(fields.all { it.available })
    }

    @Test fun exactNullAndZeroAreNotOverwrittenByCamelFallback() {
        val values = JSONObject().put("fd_count", JSONObject.NULL).put("fdCount", 8).put("fdZero", 0)
        assertEquals("fd_count", XgxtDocuments.valueKey("fd_count", values))
        assertEquals("fdZero", XgxtDocuments.valueKey("fd_zero", values))
        assertNull(XgxtDocuments.valueKey("fd_missing", values))
        val cfg = config("ctrlName" to "fd_zero", "ctrlTitle" to "人数")
        assertEquals("0", XgxtDocuments.fields("<span data-element-config='$cfg'></span>", values).single().value)
    }

    @Test fun absentFieldIsDifferentFromPresentEmptyValue() {
        val cfg = config("ctrlName" to "fd_note", "ctrlTitle" to "备注")
        val html = "<span data-element-config='$cfg'></span>"
        assertFalse(XgxtDocuments.fields(html, JSONObject()).single().available)
        assertTrue(XgxtDocuments.fields(html, JSONObject().put("fdNote", "")).single().available)
    }

    @Test fun opinionFormattingHonorsVisibilityAndDiscardsOldOpinions() {
        val rows = JSONArray("""[
            {"processOpinion":"旧意见","processUserName":"老师甲","discardOpinion":1},
            {"processOpinion":"<p>同意</p>","processUserName":"老师乙","processTime":"2026-11-28 12:00:00","deptName":"隐藏部门"}]
        """)
        val text = XgxtDocuments.opinions(rows, JSONObject().put("showDept", 0).put("showTime", 1))
        assertTrue(text.contains("同意"))
        assertTrue(text.contains("老师乙"))
        assertTrue(text.contains("2026-11-28"))
        assertFalse(text.contains("旧意见"))
        assertFalse(text.contains("隐藏部门"))
        assertFalse(XgxtDocuments.opinions(rows, JSONObject().put("showOpinionContent", 0)).contains("同意"))
    }

    @Test fun missingOpinionTextDoesNotInventApproval() {
        val rows = JSONArray("""[{"processUserName":"示例老师","processOpinion":""}]""")
        assertTrue(XgxtDocuments.opinions(rows, JSONObject()).contains("未填写文字意见"))
        assertEquals("", XgxtDocuments.opinions(rows, JSONObject().put("showNullOpinion", 0)))
    }

    @Test fun nestedMenusUseServerModelsAndDeduplicate() {
        val menu = JSONArray("""[{"children":[
            {"menuName":"请假","menuUrl":"sys/bpm/flow/flowMain?method=drawup&flowModelId=123"},
            {"menuName":"未开放","menuUrl":null},
            {"menuName":"记录","menuUrl":"sys/bpm/flow/flowPersonalList"}]},
            {"menuName":"记录","menuUrl":"sys/bpm/flow/flowPersonalList"}]""")
        val result = XgxtDocuments.services(menu)
        assertEquals(2, result.size)
        assertEquals("123", result[0].modelId)
        assertEquals("", result[1].modelId)
    }

    @Test fun dropdownValuesUseLabelsAndPreserveUnknownOptions() {
        val cfg = config("ctrlName" to "field", "ctrlTitle" to "类型", "ctrlRules" to "required",
            "options" to "1|第一项\n2|第二项\n")
        val html = "<span class='form-ctrl-select' data-element-config='$cfg'></span>"
        val field = XgxtDocuments.fields(html, JSONObject().put("field", "2,9")).single()
        assertEquals("第二项、9", field.value)
        assertTrue(field.required)
        assertEquals(2, field.options.size)
    }

    @Test fun hiddenIdsAndScriptsNeverBecomeVisibleFields() {
        val name = config("ctrlName" to "person_text", "ctrlTitle" to "申请人")
        val id = config("ctrlName" to "person_value", "ctrlTitle" to "内部ID")
        val script = config("ctrlName" to "script", "ctrlTitle" to "内部脚本")
        val fields = XgxtDocuments.fields("""<span class="form-ctrl-org-text" data-element-config="$name"></span>
            <span class="form-ctrl-org-value" data-element-config="$id"></span>
            <span class="form-ctrl-script" data-element-config="$script"></span>""", JSONObject())
        assertEquals(listOf("申请人"), fields.map { it.label })
    }

    @Test fun repeatedRendererAndBrokenConfigAreSafe() {
        val cfg = config("ctrlName" to "memo", "ctrlTitle" to "事由")
        val html = "<span data-element-config='$cfg'></span><ctrl-input name='memo' settings='$cfg'></ctrl-input><span settings='broken'></span>"
        assertEquals(1, XgxtDocuments.fields(html, JSONObject()).size)
    }

    @Test fun formValuesAreJoinedByServerFormId() {
        val cfg = config("ctrlName" to "memo", "ctrlTitle" to "事由")
        val template = JSONObject().put("formId", "example").put("formName", "申请信息")
            .put("formTemplateHtml", "<span class='form-ctrl-input' data-element-config='$cfg'></span>")
        val data = JSONObject().put("formTemplates", JSONArray().put(template))
            .put("formData", JSONObject().put("form_example", JSONObject().put("memo", "合成测试数据")))
        val document = XgxtDocuments.flow(data, "测试表单", "sys/bpm/flow/flowMain", true)
        assertEquals("合成测试数据", document.sections.single().fields.single().value)
        assertTrue(document.notice.contains("当前请在学校网页"))
    }

    @Test fun attachmentIdsAndObjectValuesAreNotShownAsUserText() {
        val attachment = config("ctrlName" to "file", "ctrlTitle" to "材料")
        val nested = config("ctrlName" to "opinion", "ctrlTitle" to "意见")
        val fields = XgxtDocuments.fields("""<span class="form-ctrl-uploader" data-element-config="$attachment"></span>
            <span class="form-ctrl-opinion" data-element-config="$nested"></span>""",
            JSONObject().put("file", "internal-file-id").put("opinion", JSONObject().put("internal", "hidden")))
        assertFalse(fields[0].value.contains("internal-file-id"))
        assertFalse(fields[1].value.contains("hidden"))
    }

    @Test fun onlySchoolHttpsOrRelativeBusinessPathsCanBeOpened() {
        assertEquals("sys/bpm/flow/flowMain?flowId=123", XgxtDocuments.safePath("https://xgxt.gxvnu.edu.cn/sys/bpm/flow/flowMain?flowId=123"))
        assertEquals("aid/project/task/taskStudentList", XgxtDocuments.safePath("/aid/project/task/taskStudentList"))
        listOf("https://evil.example/sys/portal", "http://xgxt.gxvnu.edu.cn/sys/portal",
            "javascript:alert(1)", "//evil.example/sys/portal", "sys/../login", "https://xgxt.gxvnu.edu.cn:444/sys/portal")
            .forEach { assertNull(it, XgxtDocuments.safePath(it)) }
    }
}
