package com.zhixing.timetable.data

import com.zhixing.timetable.network.XgAidTask
import com.zhixing.timetable.network.XgBatch
import com.zhixing.timetable.network.XgFlow
import com.zhixing.timetable.network.XgFlowPage
import com.zhixing.timetable.network.XgNotice
import com.zhixing.timetable.network.XgPersonInfo
import com.zhixing.timetable.network.XgScore
import com.zhixing.timetable.network.XgService
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

data class XgxtSnapshot(
    val person: XgPersonInfo?,
    val batches: List<XgBatch>,
    val scores: List<XgScore>,
    val selectedBatchId: String?,
    val flows: XgFlowPage?,
    val flowRole: Int,
    val aidTasks: List<XgAidTask>,
    val notices: List<XgNotice>,
    val services: List<XgService>,
    val savedAtMillis: Long
)

/**
 * 学工系统本地只读快照（按学工账号 SHA-256 隔离，存 noBackupFilesDir/xgxt，原子写盘）。
 * 进入学工页先渲染快照，避免每次点开都重登并阻塞等待 6 个接口。
 */
class XgxtCache(private val directory: File) {

    private fun accountKey(username: String) = MessageDigest.getInstance("SHA-256")
        .digest(username.trim().toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    fun load(username: String): XgxtSnapshot? {
        if (username.isBlank()) return null
        return try {
            val key = accountKey(username)
            val file = File(directory, "$key.json")
            if (!file.exists()) return null
            val json = JSONObject(file.readText())
            if (json.optInt("version") != 1 || json.optString("owner") != key) return null
            val savedAt = json.optLong("savedAt", 0L)
            if (savedAt <= 0L) return null

            val person = json.optJSONObject("person")?.let { p ->
                XgPersonInfo(
                    name = p.optString("name"),
                    studentNo = p.optString("studentNo"),
                    squadName = p.optString("squadName"),
                    mobile = p.optString("mobile"),
                    gender = p.optString("gender"),
                    identityCardMasked = p.optString("identityCardMasked")
                )
            }
            val batches = json.optJSONArray("batches")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { b ->
                        XgBatch(
                            batchId = b.optString("batchId"),
                            schoolYear = b.optString("schoolYear"),
                            published = b.optBoolean("published")
                        )
                    }
                }
            }.orEmpty()
            val scores = json.optJSONArray("scores")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { s ->
                        XgScore(
                            schoolYear = s.optString("schoolYear"),
                            totalScore = s.optString("totalScore"),
                            avgScorePoint = s.optString("avgScorePoint"),
                            avgScorePointRank = s.optString("avgScorePointRank"),
                            dailyScore = s.optString("dailyScore"),
                            secondClassScore = s.optString("secondClassScore"),
                            squadRank = s.optString("squadRank"),
                            professionRank = s.optString("professionRank")
                        )
                    }
                }
            }.orEmpty()
            val flows = json.optJSONObject("flows")?.let { f ->
                val rows = f.optJSONArray("rows")?.let { arr ->
                    (0 until arr.length()).mapNotNull { i ->
                        arr.optJSONObject(i)?.let { r ->
                            XgFlow(
                                flowId = r.optString("flowId"),
                                title = r.optString("title"),
                                status = r.optInt("status", 0),
                                processName = r.optString("processName"),
                                createTime = r.optString("createTime"),
                                endTime = r.optString("endTime"),
                                flowNo = r.optString("flowNo")
                            )
                        }
                    }
                }.orEmpty()
                XgFlowPage(total = f.optInt("total", rows.size), rows = rows)
            }
            val aidTasks = json.optJSONArray("aidTasks")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { a ->
                        XgAidTask(
                            taskId = a.optString("taskId"),
                            name = a.optString("name"),
                            info = a.optString("info"),
                            flowStatus = a.optInt("flowStatus", -1),
                            flowId = a.optString("flowId"),
                            taskStatus = a.optInt("taskStatus", 0)
                        )
                    }
                }
            }.orEmpty()
            val notices = json.optJSONArray("notices")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { n ->
                        XgNotice(
                            informationId = n.optString("informationId"),
                            title = n.optString("title"),
                            publishTime = n.optString("publishTime"),
                            orgName = n.optString("orgName"),
                            author = n.optString("author"),
                            isNew = n.optBoolean("isNew")
                        )
                    }
                }
            }.orEmpty()
            val services = json.optJSONArray("services")?.let { arr ->
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let { s ->
                        XgService(
                            title = s.optString("title"),
                            path = s.optString("path"),
                            modelId = s.optString("modelId")
                        )
                    }
                }
            }.orEmpty()

            XgxtSnapshot(
                person = person,
                batches = batches,
                scores = scores,
                selectedBatchId = json.optString("selectedBatchId").ifBlank { null },
                flows = flows,
                flowRole = json.optInt("flowRole", 1).takeIf { it in 1..3 } ?: 1,
                aidTasks = aidTasks,
                notices = notices,
                services = services,
                savedAtMillis = savedAt
            )
        } catch (_: Exception) {
            null
        }
    }

    fun save(username: String, snapshot: XgxtSnapshot) {
        require(username.isNotBlank() && snapshot.savedAtMillis > 0L)
        directory.mkdirs()
        val key = accountKey(username)
        val json = JSONObject().apply {
            put("version", 1)
            put("owner", key)
            put("savedAt", snapshot.savedAtMillis)
            put("selectedBatchId", snapshot.selectedBatchId.orEmpty())
            put("flowRole", snapshot.flowRole)
            snapshot.person?.let { p ->
                put("person", JSONObject().apply {
                    put("name", p.name)
                    put("studentNo", p.studentNo)
                    put("squadName", p.squadName)
                    put("mobile", p.mobile)
                    put("gender", p.gender)
                    put("identityCardMasked", p.identityCardMasked)
                })
            }
            put("batches", JSONArray().apply {
                snapshot.batches.forEach { b ->
                    put(JSONObject().put("batchId", b.batchId).put("schoolYear", b.schoolYear).put("published", b.published))
                }
            })
            put("scores", JSONArray().apply {
                snapshot.scores.forEach { s ->
                    put(JSONObject().apply {
                        put("schoolYear", s.schoolYear)
                        put("totalScore", s.totalScore)
                        put("avgScorePoint", s.avgScorePoint)
                        put("avgScorePointRank", s.avgScorePointRank)
                        put("dailyScore", s.dailyScore)
                        put("secondClassScore", s.secondClassScore)
                        put("squadRank", s.squadRank)
                        put("professionRank", s.professionRank)
                    })
                }
            })
            snapshot.flows?.let { f ->
                put("flows", JSONObject().apply {
                    put("total", f.total)
                    put("rows", JSONArray().apply {
                        f.rows.forEach { r ->
                            put(JSONObject().apply {
                                put("flowId", r.flowId)
                                put("title", r.title)
                                put("status", r.status)
                                put("processName", r.processName)
                                put("createTime", r.createTime)
                                put("endTime", r.endTime)
                                put("flowNo", r.flowNo)
                            })
                        }
                    })
                })
            }
            put("aidTasks", JSONArray().apply {
                snapshot.aidTasks.forEach { a ->
                    put(JSONObject().apply {
                        put("taskId", a.taskId)
                        put("name", a.name)
                        put("info", a.info)
                        put("flowStatus", a.flowStatus)
                        put("flowId", a.flowId)
                        put("taskStatus", a.taskStatus)
                    })
                }
            })
            put("notices", JSONArray().apply {
                snapshot.notices.forEach { n ->
                    put(JSONObject().apply {
                        put("informationId", n.informationId)
                        put("title", n.title)
                        put("publishTime", n.publishTime)
                        put("orgName", n.orgName)
                        put("author", n.author)
                        put("isNew", n.isNew)
                    })
                }
            })
            put("services", JSONArray().apply {
                snapshot.services.forEach { s ->
                    put(JSONObject().put("title", s.title).put("path", s.path).put("modelId", s.modelId))
                }
            })
        }

        val temporary = Files.createTempFile(directory.toPath(), "xgxt-", ".tmp")
        try {
            temporary.toFile().writeText(json.toString())
            val target = File(directory, "$key.json").toPath()
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    fun remove(username: String) {
        if (username.isNotBlank()) File(directory, "${accountKey(username)}.json").delete()
    }
}
