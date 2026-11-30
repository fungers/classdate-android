package com.zhixing.timetable.network

import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.util.Base64

data class XgService(val title: String, val path: String, val modelId: String = "")
data class XgField(val name: String, val label: String, val value: String, val kind: String,
    val required: Boolean = false, val options: List<Pair<String, String>> = emptyList(),
    val available: Boolean = true, val fileIds: String = "",
    val attachments: List<XgAttachment> = emptyList(), val opinionConfig: JSONObject? = null)
data class XgAttachment(val id: String, val name: String, val mime: String = "application/octet-stream", val size: Long = 0)
data class XgSection(val title: String, val fields: List<XgField>)
data class XgDocument(val title: String, val sections: List<XgSection>, val notice: String = "",
    val officialPath: String = "", val application: XgApplication? = null)

/** 只解析服务器授予的表单，不执行学校页面脚本，也不从字段名推测编辑权限。 */
object XgxtDocuments {
    fun history(rows: JSONArray): XgSection {
        val records = (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
            .distinctBy { it.optString("flowProcessId").ifBlank { it.toString() } }
            .sortedBy { it.optString("processTime").ifBlank { it.optString("receiptTime").ifBlank { "\uffff" } } }
        val fields = records.mapIndexed { index, row ->
            val operation = row.optString("operationName").ifBlank {
                when (row.optInt("processStatus", -1)) { 0 -> "待处理"; 1 -> "已处理"; else -> "处理记录" }
            }
            val label = listOf(row.optString("nodeName"), operation).filter { it.isNotBlank() }.joinToString(" · ") +
                if (row.optInt("discardOpinion") == 1) "（已作废）" else ""
            val content = buildList {
                row.optString("processUserName").ifBlank { row.optString("handlerName") }.takeIf { it.isNotBlank() }?.let { add(it) }
                row.optString("processTime").takeIf { it.isNotBlank() }?.let { add("处理时间：$it") }
                if (row.optString("processTime").isBlank()) row.optString("receiptTime").takeIf { it.isNotBlank() }?.let { add("接收时间：$it") }
                Jsoup.parseBodyFragment(row.optString("processOpinion")).wholeText().trim().takeIf { it.isNotBlank() }?.let { add(it) }
            }.joinToString("\n").ifBlank { "学校尚未返回此节点的处理信息" }
            XgField("history_$index", label, content, "history")
        }
        return XgSection("流转记录", fields.ifEmpty { listOf(XgField("no-history", "暂无流转记录", "学校暂未返回流转记录", "text")) })
    }

    /** 仅提取学校附件接口的数字标识，外部图片地址不携带登录会话请求。 */
    fun noticeFileIds(data: JSONObject, allowDownloads: Boolean = true): String {
        if (!allowDownloads) return ""
        val ids = linkedSetOf<String>()
        val names = listOf("attachmentId") + if (data.optInt("contentAttachmentDlFlag", 0) == 1) listOf("contentAttachmentId") else emptyList()
        names.forEach { name ->
            data.optString(name).split(',').map { it.trim() }.filter { it.matches(Regex("[0-9]+")) }.forEach { ids.add(it) }
        }
        Jsoup.parseBodyFragment(data.optString("informationContent")).select("img[src]").forEach { image ->
            val uri = runCatching { java.net.URI(image.attr("src")) }.getOrNull() ?: return@forEach
            if (uri.rawAuthority != null && uri.host != "xgxt.gxvnu.edu.cn") return@forEach
            if (uri.scheme != null && uri.scheme != "https") return@forEach
            if (uri.userInfo != null || uri.port !in listOf(-1, 443)) return@forEach
            val path = uri.path.orEmpty().removePrefix("/")
            if (path !in setOf("sys/common/file/imgView", "sys/common/file/commonFileView")) return@forEach
            uri.rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("fileId=") }
                ?.substringAfter('=')?.takeIf { it.matches(Regex("[0-9]+")) }?.let { ids.add(it) }
        }
        return ids.joinToString(",")
    }

    fun filterFlows(rows: List<XgFlow>, query: String, status: Int): List<XgFlow> {
        val search = query.trim()
        return rows.filter { flow -> (status == -1 || flow.status == status) && (search.isBlank() ||
            listOf(flow.title, flow.flowNo, flow.processName, flow.createTime).any { it.contains(search, ignoreCase = true) }) }
    }

    fun services(data: JSONArray): List<XgService> {
        val result = mutableListOf<XgService>()
        fun visit(nodes: JSONArray) {
            for (i in 0 until nodes.length()) {
                val node = nodes.optJSONObject(i) ?: continue
                val title = node.optString("menuName")
                val path = node.optString("menuUrl").takeUnless { it == "null" }.orEmpty()
                if (title.isNotBlank() && path.isNotBlank()) {
                    val model = Regex("[?&]flowModelId=([0-9]+)").find(path)?.groupValues?.get(1).orEmpty()
                    result += XgService(title, path, model)
                }
                node.optJSONArray("children")?.let { visit(it) }
            }
        }
        visit(data)
        return result.distinctBy { it.path }
    }

    fun options(raw: String): List<Pair<String, String>> = raw.lineSequence().mapNotNull { line ->
        val parts = line.trim().split('|', limit = 2)
        if (parts.size == 2 && parts[0].isNotBlank()) parts[0] to parts[1] else null
    }.toList()

    /** 学校在渲染时将数据库下划线字段转换为驼峰属性；保留原字段优先，避免覆盖显式空值。 */
    fun valueKey(name: String, values: JSONObject): String? {
        if (values.has(name)) return name
        val camel = Regex("_([a-zA-Z])").replace(name) { it.groupValues[1].uppercase() }
        return camel.takeIf { values.has(it) }
    }

    fun opinions(rows: JSONArray, config: JSONObject): String {
        var opinions = (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
            .filter { config.optInt("discardOpinion", 0) == 1 || it.optInt("discardOpinion", 0) != 1 }
        if (config.optInt("showEndOpinion", 0) == 1) {
            opinions = opinions.groupBy { it.optString("nodeId") + ":" + it.optString("processUserId") }
                .values.map { group -> group.maxBy { it.optString("processTime") } }
        }
        return opinions.mapNotNull { row ->
            val content = Jsoup.parseBodyFragment(row.optString("processOpinion")).wholeText().trim()
            if (content.isBlank() && config.optInt("showNullOpinion", 1) == 0) return@mapNotNull null
            buildList {
                if (config.optInt("showOpinionContent", 1) != 0) add(content.ifBlank { "已处理（未填写文字意见）" })
                val person = buildList {
                    row.optString("processUserName").takeIf { it.isNotBlank() }?.let { add(it) }
                    if (config.optInt("showDept", 0) == 1) row.optString("deptName").takeIf { it.isNotBlank() }?.let { add(it) }
                    if (config.optInt("showPost", 0) == 1) row.optString("processUserPostName").takeIf { it.isNotBlank() }?.let { add(it) }
                }.joinToString(" · ")
                if (person.isNotBlank()) add(person)
                if (config.optInt("showTime", 1) != 0) row.optString("processTime").takeIf { it.isNotBlank() }?.let { add(it) }
            }.joinToString("\n").takeIf { it.isNotBlank() }
        }.joinToString("\n\n")
    }

    fun fields(html: String, values: JSONObject): List<XgField> {
        return Jsoup.parseBodyFragment(html).select("[data-element-config], [settings]").mapNotNull { el ->
            val raw = el.attr("data-element-config").ifBlank { el.attr("settings") }
            val cfg = runCatching { JSONObject(String(Base64.getDecoder().decode(raw), Charsets.UTF_8)) }
                .getOrNull() ?: return@mapNotNull null
            val name = cfg.optString("ctrlName").ifBlank { el.attr("name") }
            if (name.isBlank()) return@mapNotNull null
            val kind = (el.classNames().firstOrNull { it.startsWith("form-ctrl-") }
                ?.removePrefix("form-ctrl-") ?: el.tagName().removePrefix("form-ctrl-").removePrefix("ctrl-"))
            if (kind in setOf("org-value", "select-box-value", "script", "biz-data") || name.endsWith("_value"))
                return@mapNotNull null
            val label = cfg.optString("ctrlTitle").ifBlank { el.attr("label") }
            if (label.isBlank()) return@mapNotNull null
            val choices = options(cfg.optString("options"))
            val key = valueKey(name, values)
            val value = key?.let { values.opt(it) }?.takeUnless { it == JSONObject.NULL }?.toString().orEmpty()
            val display = when {
                kind == "uploader" -> if (value.isBlank()) "无附件" else "已上传附件（请在学校网页查看原件）"
                value.startsWith("[") || value.startsWith("{") -> "请在学校网页查看此项"
                choices.isNotEmpty() -> value.split(',').joinToString("、") { v -> choices.firstOrNull { it.first == v }?.second ?: v }
                else -> Jsoup.parseBodyFragment(value.replace("\n", "<br>")).wholeText().trim()
            }
            XgField(name, label, display, kind, cfg.optString("ctrlRules").split(',').contains("required"), choices,
                available = key != null, fileIds = if (kind == "uploader") value else "",
                opinionConfig = cfg.takeIf { kind == "opinion" })
        }.distinctBy { it.name }
    }

    fun flow(data: JSONObject, title: String, path: String, application: Boolean): XgDocument {
        val templates = data.optJSONArray("formTemplates") ?: JSONArray()
        val formData = data.optJSONObject("formData") ?: JSONObject()
        val sections = (0 until templates.length()).mapNotNull { i ->
            val template = templates.optJSONObject(i) ?: return@mapNotNull null
            val values = formData.optJSONObject("form_" + template.optString("formId")) ?: JSONObject()
            XgSection(template.optString("formName").let { if (it.isBlank() || it == "默认表单") "申请内容" else it }, fields(template.optString("formTemplateHtml"), values))
        }
        val flow = data.optJSONObject("flow")
        val summary = if (application || flow == null) emptyList() else listOf(XgSection("流程信息", listOf(
            XgField("status", "状态", flow.optString("flowStatusText"), "text"),
            XgField("creator", "申请人", flow.optString("creatorName"), "text"),
            XgField("number", "流程编号", flow.optString("flowNo"), "text"),
            XgField("created", "提交时间", flow.optString("createTimeString").ifBlank { flow.optString("createTime") }, "text"),
            XgField("ended", "结束时间", flow.optString("endTimeString").ifBlank { flow.optString("endTime") }, "text")
        ).filter { it.value.isNotBlank() }))
        val name = data.optJSONObject("flowModel")?.optString("flowModelName").orEmpty().ifBlank { title }
        return XgDocument(name, summary + sections,
            if (application) "这是学校返回的申请表预览。表单含附件、人员选择和节点校验，当前请在学校网页填写、暂存和提交。"
            else "", path)
    }

    fun safePath(path: String): String? {
        val uri = runCatching { java.net.URI(path) }.getOrNull() ?: return null
        if (uri.isAbsolute && (uri.scheme != "https" || uri.host != "xgxt.gxvnu.edu.cn" || uri.port !in listOf(-1, 443))) return null
        if (path.startsWith("//") || path.contains('\\') || uri.userInfo != null) return null
        val relative = (uri.rawPath ?: "").removePrefix("/")
        if (!relative.startsWith("sys/") && !relative.startsWith("student/") && !relative.startsWith("aid/") && !relative.startsWith("gxzysf/")) return null
        if (relative.split('/').any { it == ".." }) return null
        return relative + (uri.rawQuery?.let { "?$it" } ?: "")
    }
}
