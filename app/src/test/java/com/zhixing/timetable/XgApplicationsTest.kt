package com.zhixing.timetable

import com.zhixing.timetable.network.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class XgApplicationsTest {
    companion object {
        fun fixture(name: String = "activity"): XgApplication {
            val text = XgApplicationsTest::class.java.getResourceAsStream("/xgxt/$name.json")!!.bufferedReader().use { it.readText() }
            return XgApplications.parse(JSONObject(text))
        }
        fun filled(app: XgApplication): Map<String, String> = app.values.toMutableMap().apply {
            app.inputs.forEach { field ->
                if (field.required) put(field.id, field.options.firstOrNull()?.first ?: "测试内容")
                if (field.key.endsWith("Text")) put(field.form + "/" + field.key.removeSuffix("Text") + "Value", "123")
            }
            if (app.modelId == "16774605203381349263720144560078") {
                val form = app.inputs.first().form
                put("$form/fdStartTime", "2026-12-01 08:00")
                put("$form/fdEndTime", "2026-12-02 08:00")
            }
        }.let { XgApplications.recompute(app, it) }
    }

    @Test fun schoolLeaveTemplateHasNativeInputsAndExcludesLaterReturnNode() {
        val app = fixture("leave")
        assertEquals(19, app.inputs.size)
        assertTrue(app.inputs.any { it.key == "fdStartTime" && it.kind == "date" })
        assertTrue(app.inputs.any { it.kind == "uploader" })
        assertFalse(app.inputs.any { it.kind == "opinion" || it.label == "销假时间" })
        assertFalse(app.inputs.first { it.key == "fdDayNum" }.editable)
        assertFalse(app.inputs.first { it.key.endsWith("Text") }.editable)
    }

    @Test fun activityTemplateContainsClassAndMultiPersonSelectors() {
        val app = fixture()
        assertEquals(12, app.inputs.size)
        assertTrue(app.inputs.any { it.key == "fdTyfcthdnfhztcsapText" })
        val people = app.inputs.single { it.key == "fdCcpmrjtpffezwnhpText" }
        assertEquals("2", people.config.getString("selectType"))
        assertEquals("student,user", people.config.getString("orgType"))
        assertTrue(app.inputs.any { it.kind == "uploader" })
    }

    @Test fun requiredIdentityNeedsItsRealIdNotJustVisibleName() {
        val app = fixture()
        val values = filled(app).toMutableMap()
        val applicant = app.inputs.first { it.config.optString("initValue") == "user" }
        values[applicant.form + "/" + applicant.key.removeSuffix("Text") + "Value"] = ""
        assertTrue(XgApplications.validate(app, values).containsKey(applicant.id))
    }

    @Test fun leaveDaysRoundUpAndDoNotUseCalendarDateDifference() {
        val app = fixture("leave"); val form = app.inputs.first().form
        val values = filled(app) + ("$form/fdEndTime" to "2026-12-02 08:01")
        assertEquals("2", XgApplications.recompute(app, values)["$form/fdDayNum"])
        assertEquals("1", XgApplications.recompute(app, values + ("$form/fdEndTime" to "2026-12-01 08:01"))["$form/fdDayNum"])
        val body = XgApplications.payload(app, values, app.source.getJSONArray("targetNodes"), "")
        assertTrue(body.getJSONObject("formData").getJSONObject(form).get("fdDayNum") is Number)
    }

    @Test fun invalidAndReversedDatesCannotSubmit() {
        val app = fixture("leave"); val form = app.inputs.first().form
        for (date in listOf("2026-12-01 08:00", "2026-11-30 08:00", "2026-02-30 08:00")) {
            assertTrue(XgApplications.validate(app, filled(app) + ("$form/fdEndTime" to date)).containsKey("$form/fdEndTime"))
        }
    }

    @Test fun elevenDaysRequireSupportingAttachment() {
        val app = fixture("leave"); val form = app.inputs.first().form
        val values = filled(app) + ("$form/fdEndTime" to "2026-12-12 08:00")
        assertTrue(XgApplications.validate(app, values).containsKey("$form/fdAyrbntfipyfjfjxn"))
        assertTrue(XgApplications.validate(app, values + ("$form/fdAyrbntfipyfjfjxn" to "999")).isEmpty())
    }

    @Test fun unknownChoiceValueCannotBeSubmitted() {
        val app = fixture("leave"); val field = app.inputs.first { it.options.isNotEmpty() }
        assertTrue(XgApplications.validate(app, filled(app) + (field.id to "unknown")).containsKey(field.id))
    }

    @Test fun payloadKeepsHiddenDefaultsAndUsesCamelKeysAndSelectedHandlers() {
        val app = fixture()
        val form = app.inputs.first().form
        app.source.getJSONObject("formData").getJSONObject(form).put("serverOnly", "preserve")
        val nodes = JSONArray(app.source.getJSONArray("targetNodes").toString())
        nodes.getJSONObject(0).getJSONArray("nodeHandlers").put(JSONObject().put("userId", "102").put("selected", false))
        val body = XgApplications.payload(app, filled(app) + ("$form/fakeField" to "ignore"), nodes, "说明")
        val values = body.getJSONObject("formData").getJSONObject(form)
        assertEquals("preserve", values.getString("serverOnly"))
        assertTrue(values.has("fdDwtbejcaamipcyepText"))
        assertFalse(values.has("fd_dwtbejcaamipcyep_text"))
        assertFalse(values.has("fakeField"))
        assertEquals(1, body.getJSONArray("targetNodes").getJSONObject(0).getJSONArray("nodeHandlers").length())
        assertEquals("drawup", body.getString("submitMethod"))
        assertEquals("", body.getString("flowId"))
        assertEquals(0, body.getInt("smsNotice"))
    }

    @Test fun missingNextHandlerIsRejectedBeforeNetworkWrite() {
        val app = fixture()
        val nodes = JSONArray(app.source.getJSONArray("targetNodes").toString())
        nodes.getJSONObject(0).getJSONArray("nodeHandlers").getJSONObject(0).put("selected", false)
        try { XgApplications.payload(app, filled(app), nodes, ""); fail("必须选择审批人") }
        catch (_: IllegalArgumentException) { }
    }

    @Test fun hiddenAndReadonlyNodePermissionsAreRespected() {
        val app = fixture(); val source = JSONObject(app.source.toString())
        val template = source.getJSONArray("formTemplates").getJSONObject(0)
        val input = app.inputs.first { it.editable }
        val permissions = JSONArray().put(JSONObject().put("ctrlId", input.config.getString("id")).put("permission", "readonly"))
        source.put("flowNodePermission", JSONArray().put(JSONObject().put("formTemplateId", template.getString("formTemplateId")).put("ctrlPermission", permissions.toString())))
        assertFalse(XgApplications.parse(source).inputs.first { it.id == input.id }.editable)
        permissions.getJSONObject(0).put("permission", "hide")
        source.getJSONArray("flowNodePermission").getJSONObject(0).put("ctrlPermission", permissions.toString())
        assertFalse(XgApplications.parse(source).inputs.any { it.id == input.id })
    }

    @Test fun unsupportedModelAndExistingFlowsNeverBecomeNewApplications() {
        val source = JSONObject(fixture().source.toString()).put("flow", JSONObject().put("flowId", "9"))
        try { XgApplications.parse(source); fail("不应允许把已有申请作为新建提交") } catch (_: IllegalArgumentException) { }
        source.remove("flow"); source.getJSONObject("flowModel").put("flowModelId", "999")
        try { XgApplications.parse(source); fail("未核对模型不能提交") } catch (_: IllegalArgumentException) { }
    }

    @Test fun freshRandomOperationIdsDoNotFalselyBlockButChangedApproversDo() {
        val app = fixture()
        val source = JSONObject(app.source.toString())
        source.getJSONArray("flowNodeOperations").getJSONObject(0).put("id", "random-read-id")
        assertTrue(XgApplications.sameSchema(app, XgApplications.parse(source)))
        source.getJSONArray("targetNodes").getJSONObject(0).getJSONArray("nodeHandlers").getJSONObject(0).put("userId", "202")
        assertFalse(XgApplications.sameSchema(app, XgApplications.parse(source)))
    }

    @Test fun pendingLocalAttachmentsAndForeignApproversCannotEnterPayload() {
        val app = fixture()
        val attachment = app.inputs.first { it.kind == "uploader" }
        try { XgApplications.payload(app, filled(app) + (attachment.id to "local"), app.source.getJSONArray("targetNodes"), ""); fail("本地附件必须先上传") }
        catch (_: IllegalArgumentException) { }
        val nodes = JSONArray(app.source.getJSONArray("targetNodes").toString())
        nodes.getJSONObject(0).getJSONArray("nodeHandlers").getJSONObject(0).put("userId", "foreign")
        try { XgApplications.payload(app, filled(app), nodes, ""); fail("不能提交非学校返回的审批人") }
        catch (_: IllegalArgumentException) { }
    }
}
