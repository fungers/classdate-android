package com.zhixing.timetable.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * 课程表数据访问对象。
 */
@Dao
interface CourseDao {

    /** 观察全部课程，数据变化时自动推送 */
    @Query("SELECT * FROM courses ORDER BY dayOfWeek ASC, startSection ASC")
    fun observeAll(): Flow<List<CourseEntity>>

    /** 一次性读取全部课程 */
    @Query("SELECT * FROM courses ORDER BY dayOfWeek ASC, startSection ASC")
    suspend fun getAll(): List<CourseEntity>

    /** 批量写入（覆盖同主键数据） */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<CourseEntity>)

    /** 清空课程缓存 */
    @Query("DELETE FROM courses")
    suspend fun clear()

    /** 课程条数 */
    @Query("SELECT COUNT(*) FROM courses")
    suspend fun count(): Int
}
