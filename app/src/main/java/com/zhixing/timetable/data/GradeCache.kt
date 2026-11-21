package com.zhixing.timetable.data

import com.zhixing.timetable.network.GradeItem
import com.zhixing.timetable.network.GradeParser
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.AtomicMoveNotSupportedException
import java.security.MessageDigest

data class CachedGrades(val items: List<GradeItem>, val savedAtMillis: Long,
    val currentYear: String = "", val currentTerm: String = "", val coursesLoaded: Boolean = false)

/** 按账号隔离的私有成绩快照；空成绩也是有效缓存，写入失败不破坏上次记录。 */
class GradeCache(private val directory: File) {
    private fun accountKey(ownerId: String) = MessageDigest.getInstance("SHA-256")
        .digest(ownerId.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    fun load(ownerId: String): CachedGrades? {
        if (ownerId.isBlank()) return null
        return try {
            val key = accountKey(ownerId)
            val json = JSONObject(File(directory, "$key.json").readText())
            if (json.optInt("version") != 1 || json.optString("owner") != key) return null
            val saved = json.getLong("savedAt")
            if (saved <= 0L) return null
            CachedGrades(GradeParser.parse(json.toString()).items, saved,
                json.optString("currentYear"), json.optString("currentTerm"), json.optBoolean("coursesLoaded"))
        } catch (_: Exception) { null }
    }

    fun save(ownerId: String, items: List<GradeItem>, savedAtMillis: Long,
        currentYear: String = "", currentTerm: String = "", coursesLoaded: Boolean = false) {
        require(ownerId.isNotBlank() && savedAtMillis > 0L)
        directory.mkdirs()
        val key = accountKey(ownerId)
        val rows = JSONArray()
        items.forEach { grade ->
            rows.put(JSONObject().put("kcmc", grade.name).put("cj", grade.score)
                .put("xf", grade.credits).put("jd", grade.gradePoint)
                .put("xnm", grade.year).put("xqm", grade.term)
                .put("kcxzmc", grade.nature).put("ksxz", grade.exam).put("kch_id", grade.courseId))
        }
        val json = JSONObject().put("version", 1).put("owner", key).put("savedAt", savedAtMillis)
            .put("items", rows).put("totalCount", items.size).put("currentYear", currentYear)
            .put("currentTerm", currentTerm).put("coursesLoaded", coursesLoaded)
        val temporary = Files.createTempFile(directory.toPath(), "grades-", ".tmp")
        try {
            temporary.toFile().writeText(json.toString())
            val target = File(directory, "$key.json").toPath()
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally { Files.deleteIfExists(temporary) }
    }

    fun remove(ownerId: String) {
        if (ownerId.isNotBlank()) File(directory, "${accountKey(ownerId)}.json").delete()
    }
}
