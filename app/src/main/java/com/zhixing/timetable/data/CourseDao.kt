package com.zhixing.timetable.data

import androidx.room.Dao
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

    /** 事务替换，失败或取消时保留旧缓存，不暴露中间空表。 */
    @Transaction
    suspend fun replaceByOwner(ownerId: String, items: List<CourseEntity>) {
        clearByOwner(ownerId)
        insertAll(items)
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
