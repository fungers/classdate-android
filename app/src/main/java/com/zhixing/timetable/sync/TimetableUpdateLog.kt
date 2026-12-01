package com.zhixing.timetable.sync

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 一条课表变更：kind 用来上色，text 是完整的一句说明。 */
data class TimetableUpdateItem(
    val kind: String,
    val text: String
)

/**
 * 一次同步检测到的课表变更。
 * 一次同步可能同时有几条（调课、停课、教室变更、新增），这里全部按顺序保留。
 */
data class TimetableUpdateRecord(
    val at: Long,
    val semester: String,
    val items: List<TimetableUpdateItem>
)

/**
 * 课表更新记录的编码与整理规则。
 * 只做纯数据转换，方便 JVM 单元测试；落盘交给 [TimetableUpdateStore]。
 */
object TimetableUpdateLog {

    /** 最多保留最近多少次同步记录，避免 SharedPreferences 无限膨胀。 */
    const val MAX_RECORDS = 60

    /** 单次同步最多记录多少条变更；正常一次只有几条。 */
    const val MAX_ITEMS_PER_RECORD = 100

    /** 把一次同步的变更转成记录；没有变更就不记。 */
    fun makeRecord(
        at: Long,
        semester: String,
        changes: List<TimetableChanges.Change>
    ): TimetableUpdateRecord? {
        if (changes.isEmpty()) return null
        val items = changes.take(MAX_ITEMS_PER_RECORD).map { change ->
            TimetableUpdateItem(change.kind.name, change.description())
        }
        return TimetableUpdateRecord(at = at, semester = semester.trim(), items = items)
    }

    /** 新记录放最前面，只留最近 [MAX_RECORDS] 次。 */
    fun append(
        existing: List<TimetableUpdateRecord>,
        record: TimetableUpdateRecord
    ): List<TimetableUpdateRecord> = (listOf(record) + existing).take(MAX_RECORDS)

    fun encode(records: List<TimetableUpdateRecord>): String {
        val array = JSONArray()
        records.forEach { record ->
            val items = JSONArray()
            record.items.forEach { item ->
                items.put(
                    JSONObject()
                        .put("kind", item.kind)
                        .put("text", item.text)
                )
            }
            array.put(
                JSONObject()
                    .put("at", record.at)
                    .put("semester", record.semester)
                    .put("items", items)
            )
        }
        return array.toString()
    }

    fun decode(raw: String?): List<TimetableUpdateRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                val at = obj.optLong("at", 0L)
                if (at <= 0L) return@mapNotNull null
                val itemsArray = obj.optJSONArray("items") ?: JSONArray()
                val items = (0 until itemsArray.length()).mapNotNull { itemIndex ->
                    val item = itemsArray.optJSONObject(itemIndex) ?: return@mapNotNull null
                    val text = item.optString("text").trim()
                    if (text.isEmpty()) return@mapNotNull null
                    TimetableUpdateItem(item.optString("kind"), text)
                }
                if (items.isEmpty()) return@mapNotNull null
                TimetableUpdateRecord(at, obj.optString("semester"), items)
            }.sortedByDescending { it.at }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

/** 按账号把课表更新记录存在本机；和课表缓存一样，换账号各看各的。 */
class TimetableUpdateStore(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences("zhixing_update_log", Context.MODE_PRIVATE)

    fun load(ownerId: String): List<TimetableUpdateRecord> {
        val owner = ownerId.trim()
        if (owner.isEmpty()) return emptyList()
        return TimetableUpdateLog.decode(sp.getString(key(owner), null))
    }

    /** 同步检测到变更后调用；没有变更或写盘失败都返回 false。 */
    fun append(
        ownerId: String,
        semester: String,
        at: Long,
        changes: List<TimetableChanges.Change>
    ): Boolean {
        val owner = ownerId.trim()
        if (owner.isEmpty()) return false
        val record = TimetableUpdateLog.makeRecord(at, semester, changes) ?: return false
        val next = TimetableUpdateLog.append(load(owner), record)
        return sp.edit().putString(key(owner), TimetableUpdateLog.encode(next)).commit()
    }

    fun remove(ownerId: String) {
        val owner = ownerId.trim()
        if (owner.isNotEmpty()) sp.edit().remove(key(owner)).apply()
    }

    private fun key(owner: String) = "log_$owner"
}
