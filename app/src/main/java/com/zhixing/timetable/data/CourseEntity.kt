package com.zhixing.timetable.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 课程实体：一条记录对应教务课表里的一个「课程-星期-节次-周次」组合。
 * [ownerId] 是账号学号，用于把多个账号的课表分开缓存。
 */
@Entity(tableName = "courses", indices = [Index("ownerId")])
data class CourseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 归属账号的学号 */
    val ownerId: String = "",
    /** 课程名称，例如「大学英语Ⅲ」 */
    val name: String,
    /** 教师姓名 */
    val teacher: String,
    /** 上课教室，例如「(罗文)2教105」 */
    val room: String,
    /** 校区，例如「罗文校区」 */
    val campus: String,
    /** 星期几：1=周一 ... 7=周日 */
    val dayOfWeek: Int,
    /** 开始节次 */
    val startSection: Int,
    /** 结束节次 */
    val endSection: Int,
    /** 教务返回的原始周次文本，例如「1-5周,7-16周」 */
    val weeksRaw: String,
    /** 解析后的周次集合，用逗号分隔，例如「1,2,3,4,5,7」 */
    val weeks: String,
    /** 用于取配色的键（课程名+教师） */
    val colorKey: String,
    /** true = 用户手动添加的课。同步教务时只覆盖 isLocal=false 的部分，手动课一直留着 */
    val isLocal: Boolean = false,
    /** 手动课程可独立指定时间；空字符串表示跟随学校节次作息。 */
    @ColumnInfo(defaultValue = "''") val customStartTime: String = "",
    @ColumnInfo(defaultValue = "''") val customEndTime: String = "",
    @ColumnInfo(defaultValue = "0") val isEvent: Boolean = false
)
