package com.zhixing.timetable.network

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Base64
import kotlin.math.ceil

data class XgInput(val form: String, val key: String, val label: String, val kind: String,
    val config: JSONObject, val editable: Boolean, val required: Boolean,
    val autoFilled: Boolean = false) {
    val id get() = "$form/$key"
    val options get() = XgxtDocuments.options(config.optString("options"))
}
data class XgApplication(val source: JSONObject, val inputs: List<XgInput>, val values: Map<String, String>) {
    val modelId get() = source.getJSONObject("flowModel").getString("flowModelId")
    val versionId get() = source.getJSONObject("flowModelVersion").getString("flowModelVersionId")
    val title get() = source.getJSONObject("flowModel").getString("flowModelName")
}
data class XgChoice(val id: String, val name: String, val detail: String = "", val type: String = "")
data class XgChoicePage(val rows: List<XgChoice>, val total: Int)
class XgSubmissionException(message: String, val uncertain: Boolean) : Exception(message)

/** 仅支持已核对的两种起草表单；构造请求不产生网络写入。 */
object XgApplications {
    val modelIds = setOf("16774605203381349263720144560078", "17140135462581349690131957078885")
    fun camel(name: String) = Regex("_([a-zA-Z])").replace(name) { it.groupValues[1].uppercase() }
    private val dateTime = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm").withResolverStyle(ResolverStyle.STRICT)
    private fun canonical(value: Any?): String = when (value) {
        is JSONObject -> value.keys().asSequence().toList().sorted().joinToString(prefix = "{", postfix = "}") { JSONObject.quote(it) + ":" + canonical(value.opt(it)) }
        is JSONArray -> (0 until value.length()).joinToString(prefix = "[", postfix = "]") { canonical(value.opt(it)) }
        null, JSONObject.NULL -> "null"
        else -> JSONObject.quote(value.toString())
    }

    fun sameSchema(before: XgApplication, after: XgApplication): Boolean {
        fun operations(app: XgApplication): List<String> {
            val rows = app.source.optJSONArray("flowNodeOperations") ?: JSONArray()
            // 学校每次读取都会生成新的operation记录id，该id不参与提交，不作为表单变更依据。
            return (0 until rows.length()).map { rows.getJSONObject(it).let { row ->
                listOf("nodeId", "operationType", "operationName").joinToString("/") { row.optString(it) }
            } }.sorted()
        }
        fun templates(app: XgApplication): String {
            val rows = app.source.getJSONArray("formTemplates")
            return (0 until rows.length()).joinToString { rows.getJSONObject(it).let { row ->
                row.getString("formId") + ":" + canonical(JSONArray(row.optString("formTemplateCtrls", "[]")))
            } }
        }
        return before.modelId == after.modelId && before.versionId == after.versionId && operations(before) == operations(after) &&
            before.inputs.map { it.id to canonical(it.config) } == after.inputs.map { it.id to canonical(it.config) } &&
            templates(before) == templates(after) &&
            canonical(before.source.optJSONArray("flowNodePermission")) == canonical(after.source.optJSONArray("flowNodePermission")) &&
            canonical(before.source.optJSONArray("targetNodes")) == canonical(after.source.optJSONArray("targetNodes")) &&
            canonical(before.source.optJSONObject("flowModel")) == canonical(after.source.optJSONObject("flowModel"))
    }
    fun parse(data: JSONObject): XgApplication {
        require(data.getJSONObject("flowModel").getString("flowModelId") in modelIds)
        require(data.getJSONObject("flowNode").getString("nodeId") == "drawup")
        require(data.optJSONObject("flow") == null) { "仅支持新建申请" }
        val inputs = mutableListOf<XgInput>()
        val values = mutableMapOf<String, String>()
        val templates = data.getJSONArray("formTemplates")
        for (i in 0 until templates.length()) {
            val template = templates.getJSONObject(i)
            val form = "form_" + template.getString("formId")
            val initial = data.optJSONObject("formData")?.optJSONObject(form) ?: JSONObject()
            val permissions = data.optJSONArray("flowNodePermission") ?: JSONArray()
            val perCtrl = mutableMapOf<String, String>()
            for (j in 0 until permissions.length()) {
                val p = permissions.getJSONObject(j)
                if (p.optString("formTemplateId") == template.optString("formTemplateId")) {
                    val rows = runCatching { JSONArray(p.optString("ctrlPermission")) }.getOrDefault(JSONArray())
                    for (k in 0 until rows.length()) rows.getJSONObject(k).let { perCtrl[it.optString("ctrlId")] = it.optString("permission") }
                }
            }
            Jsoup.parseBodyFragment(template.getString("formTemplateHtml")).select(".form-element-ctrl[settings]").forEach { el ->
                val c = runCatching { JSONObject(String(Base64.getDecoder().decode(el.attr("settings")), Charsets.UTF_8)) }.getOrNull() ?: return@forEach
                val name = c.optString("ctrlName")
                val key = camel(name)
                val kind = el.attr("ctrl-type").ifBlank { el.tagName().removePrefix("form-ctrl-") }
                val permission = perCtrl[c.optString("id")]
                if (name.isBlank() || c.optString("ctrlTitle").isBlank() || permission == "hide" || c.optInt("display", 1) == 0) return@forEach
                // 销假由后续“学生本人销假”节点办理，起草不填销假信息。
                if (key in setOf("fdTdrjtzcedyjttcwn", "fdJzjniwbrdmepprte", "fdDjepbwebysnfydmw")) return@forEach
                if (kind in setOf("opinion", "org-value", "select-box-value", "biz-data", "script") || name.endsWith("_value")) return@forEach
                val editable = c.optInt("readOnly") != 1 && permission != "readonly" && c.optString("initValue") != "user"
                val field = XgInput(form, key, c.getString("ctrlTitle"), kind, c, editable,
                    c.optString("ctrlRules").split(',').contains("required"))
                inputs.add(field)
                val valueKey = XgxtDocuments.valueKey(name, initial)
                val initialValue = valueKey?.let { initial.opt(it) }?.takeUnless { it == JSONObject.NULL }?.toString().orEmpty()
                values[field.id] = initialValue.ifBlank {
                    when {
                        c.optString("defaultValue") == "now" -> LocalDateTime.now().format(dateTime)
                        !editable && c.optString("initValue") != "user" -> c.optString("initValue").takeUnless { it == "null" }.orEmpty()
                        else -> ""
                    }
                }
                if (name.endsWith("_text")) {
                    val rawKey = camel(name.removeSuffix("_text") + "_value")
                    values["$form/$rawKey"] = initial.optString(rawKey).takeUnless { it == "null" }.orEmpty()
                }
            }
        }
        require(inputs.isNotEmpty()) { "学校没有返回可填写的表单" }
        return XgApplication(JSONObject(data.toString()), inputs.distinctBy { it.id }, values)
    }

    fun recompute(app: XgApplication, values: Map<String, String>): Map<String, String> {
        val result = values.toMutableMap()
        if (app.modelId == "16774605203381349263720144560078") {
            val form = app.inputs.first().form
            val start = runCatching { LocalDateTime.parse(values["$form/fdStartTime"], dateTime) }.getOrNull()
            val end = runCatching { LocalDateTime.parse(values["$form/fdEndTime"], dateTime) }.getOrNull()
            result["$form/fdDayNum"] = if (start != null && end != null && end > start)
                ceil(java.time.Duration.between(start, end).toMinutes() / 1440.0).toLong().coerceAtLeast(1).toString() else ""
        }
        return result
    }

    fun validate(app: XgApplication, values: Map<String, String>): Map<String, String> {
        val result = linkedMapOf<String, String>()
        val updated = recompute(app, values)
        app.inputs.forEach { field ->
            val value = updated[field.id].orEmpty().trim()
            when {
                field.required && value.isBlank() -> result[field.id] = "请填写${field.label}"
                value.isNotBlank() && field.config.optString("dataType") == "number" && value.toBigDecimalOrNull() == null -> result[field.id] = "${field.label}请输入有效数字"
                value.isNotBlank() && field.options.isNotEmpty() && value.split(',').any { v -> field.options.none { it.first == v } } -> result[field.id] = "请重新选择${field.label}"
                value.isNotBlank() && field.kind == "date" -> {
                    val format = field.config.optString("format", "yyyy-MM-dd").replace("yyyy", "uuuu")
                    if (runCatching { DateTimeFormatter.ofPattern(format).withResolverStyle(ResolverStyle.STRICT).parse(value) }.isFailure)
                        result[field.id] = "请选择有效的${field.label}"
                }
                value.isNotBlank() && field.config.optInt("dataLength", 0) > 0 && field.kind != "date" && value.length > field.config.optInt("dataLength") -> result[field.id] = "${field.label}内容过长"
            }
            if (field.required && field.key.endsWith("Text") && updated[field.form + "/" + field.key.removeSuffix("Text") + "Value"].isNullOrBlank())
                result[field.id] = "请通过选择器选择${field.label}"
        }
        if (app.modelId == "16774605203381349263720144560078") {
            val form = app.inputs.first().form
            if (updated["$form/fdDayNum"].isNullOrBlank()) result["$form/fdEndTime"] = "结束时间必须晚于开始时间"
            val days = updated["$form/fdDayNum"]?.toLongOrNull() ?: 0
            if (days >= 11 && updated["$form/fdAyrbntfipyfjfjxn"].isNullOrBlank())
                result["$form/fdAyrbntfipyfjfjxn"] = "请假11天及以上，请添加学校要求的证明材料"
        }
        return result
    }

    fun selectedTargets(source: JSONArray): JSONArray {
        val targets = JSONArray()
        for (i in 0 until source.length()) {
            val node = JSONObject(source.getJSONObject(i).toString())
            if (!node.optBoolean("selected")) continue
            val all = node.optJSONArray("nodeHandlers") ?: JSONArray()
            val handlers = JSONArray()
            for (j in 0 until all.length()) if (all.getJSONObject(j).optBoolean("selected")) handlers.put(all.getJSONObject(j))
            require(handlers.length() > 0) { "请选择${node.optString("nodeName")}的处理人" }
            targets.put(node.put("nodeHandlers", handlers))
        }
        require((0 until targets.length()).any { targets.getJSONObject(it).optString("nodeRole") != "handround" }) { "请选择下一步审批节点" }
        return targets
    }

    fun payload(app: XgApplication, values: Map<String, String>, nodes: JSONArray, opinion: String): JSONObject {
        val updated = recompute(app, values)
        require(validate(app, updated).isEmpty()) { validate(app, updated).values.first() }
        app.inputs.filter { it.kind == "uploader" }.forEach { field ->
            require(updated[field.id].isNullOrBlank() || updated[field.id]!!.matches(Regex("[0-9]+(,[0-9]+)*"))) { "请等待附件上传完成" }
            val limit = field.config.optInt("limit", 0)
            require(limit <= 0 || updated[field.id].orEmpty().split(',').count { it.isNotBlank() } <= limit) { "${field.label}附件数量超出学校限制" }
        }
        val selected = selectedTargets(nodes)
        val offered = app.source.getJSONArray("targetNodes")
        for (i in 0 until selected.length()) {
            val node = selected.getJSONObject(i)
            val original = (0 until offered.length()).map { offered.getJSONObject(it) }
                .firstOrNull { it.optString("nodeId") == node.optString("nodeId") }
            require(original != null) { "审批节点已变化，请重新打开申请" }
            val handlers = node.getJSONArray("nodeHandlers")
            val candidates = original.optJSONArray("nodeHandlers") ?: JSONArray()
            for (j in 0 until handlers.length()) {
                val handler = handlers.getJSONObject(j)
                require((0 until candidates.length()).any { k -> candidates.getJSONObject(k).let {
                    it.optString("userId") == handler.optString("userId") && it.optString("handlerId") == handler.optString("handlerId")
                } }) { "审批人已变化，请重新打开申请" }
            }
        }
        val formData = JSONObject(app.source.getJSONObject("formData").toString())
        // 仅写回已展示字段及其选择器ID，保留服务端其他字段，不写入审批意见。
        val allowed = app.inputs.flatMap { f -> listOf(f.id) + if (f.key.endsWith("Text")) listOf(f.form + "/" + f.key.removeSuffix("Text") + "Value") else emptyList() }.toSet()
        updated.filterKeys { it in allowed }.forEach { (id, value) ->
            val form = id.substringBefore('/'); val key = id.substringAfter('/')
            val original = formData.optJSONObject(form) ?: JSONObject().also { formData.put(form, it) }
            val field = app.inputs.firstOrNull { it.id == id }
            original.put(key, if (field?.config?.optString("dataType") == "number" && value.isNotBlank()) value.toBigDecimal() else value)
        }
        val model = app.source.getJSONObject("flowModel")
        return JSONObject().put("flowModelVersionId", app.versionId).put("targetNodes", selected)
            .put("formData", formData).put("flowTitle", model.optString("flowTitleFormula").takeUnless { it == "null" }.orEmpty())
            .put("processOpinion", opinion.trim()).put("urgencyDegree", 1).put("smsNotice", 0)
            .put("submitMethod", "drawup").put("flowId", "").put("handroundAgain", if (app.source.optInt("handroundAgain", 1) == 1) 0 else 1)
    }
}
