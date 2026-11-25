package com.zhixing.timetable.data

import androidx.room.Dao
import androidx.room.Update
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Transaction
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * 课程表数据访问对象。所有查询都按账号（学号）隔离。
 */
@Dao
interface CourseDao {

    /** 观察某个账号的课程，数据变化时自动推送 */
    @Query("SELECT * FROM courses WHERE ownerId = :ownerId ORDER BY dayOfWeek ASC, startSection ASC")
    fun observeByOwner(ownerId: String): Flow<List<CourseEntity>>

    /** 一次性读取某个账号的课程 */
    @Query("SELECT * FROM courses WHERE ownerId = :ownerId ORDER BY dayOfWeek ASC, startSection ASC")
    suspend fun getByOwner(ownerId: String): List<CourseEntity>

    /** 批量写入（覆盖同主键数据） */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<CourseEntity>)

    /** 事务替换教务课程：只清掉教务那部分，手动添加的课保留，失败时旧缓存不动。 */
    @Transaction
    suspend fun replaceByOwner(ownerId: String, items: List<CourseEntity>) {
        clearRemoteByOwner(ownerId)
        insertAll(items)
    }

    /** 在同一事务中取得旧快照并替换，写入失败时不会产生变更提醒。 */
    @Transaction
    suspend fun replaceAndGetPrevious(ownerId: String, items: List<CourseEntity>): List<CourseEntity> {
        val previous = getByOwner(ownerId)
        replaceByOwner(ownerId, items)
        return previous
    }

    /** 只清教务同步来的课程 */
    @Query("DELETE FROM courses WHERE ownerId = :ownerId AND isLocal = 0")
    suspend fun clearRemoteByOwner(ownerId: String)

    /** 添加一门手动课程，返回新 id */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: CourseEntity): Long

    /** 删除一门手动课程（带 ownerId 防止误删别的账号的课） */
    @Query("DELETE FROM courses WHERE id = :id AND ownerId = :ownerId AND isLocal = 1")
    suspend fun deleteLocal(id: Long, ownerId: String)

    @Query("SELECT * FROM courses WHERE id = :id AND ownerId = :ownerId AND isLocal = 1")
    suspend fun getLocal(id: Long, ownerId: String): CourseEntity?

    @Update
    suspend fun updateExisting(item: CourseEntity): Int

    /** 原位编辑，避免复制出重复课程；已删除、教务课程及其他账号记录不可改。 */
    @Transaction
    suspend fun updateLocal(item: CourseEntity): Int {
        val original = getLocal(item.id, item.ownerId) ?: return 0
        val updated = ManualCourseEdits.apply(original, item) ?: return 0
        return updateExisting(updated)
    }

    /** 清空某个账号的课程缓存 */
    @Query("DELETE FROM courses WHERE ownerId = :ownerId")
    suspend fun clearByOwner(ownerId: String)

    /** 清空全部账号的课程缓存 */
    @Query("DELETE FROM courses")
    suspend fun clearAll()

    /** 某个账号的课程条数 */
    @Query("SELECT COUNT(*) FROM courses WHERE ownerId = :ownerId")
    suspend fun countByOwner(ownerId: String): Int

    /** 老数据（ownerId 为空）归到当前账号 */
    @Query("UPDATE courses SET ownerId = :ownerId WHERE ownerId = ''")
    suspend fun adoptLegacyRows(ownerId: String)
}
