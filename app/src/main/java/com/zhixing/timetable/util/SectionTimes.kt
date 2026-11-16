package com.zhixing.timetable.util

/**
 * 一节课的起止时间，形如 08:00 - 08:40。
 */
data class SectionTime(val start: String, val end: String) {
    /** 课表左侧时间列里用「08:00」这种短格式 */
    val shortLabel: String get() = start
}

/**
 * 节次时间的默认值与存取格式。
 *
 * 默认按学校作息表：每节 40 分钟，上午 5 节、下午 4 节、晚上 2 节，共 11 节。
 * 存储格式：`08:00-08:40;08:50-09:30;...`，短、好读、坏数据能兜底。
 */
object SectionTimes {

    /** 默认作息（08:00 起，每节 40 分钟） */
    val DEFAULT: List<SectionTime> = listOf(
        SectionTime("08:00", "08:40"),
        SectionTime("08:50", "09:30"),
        SectionTime("09:40", "10:20"),
        SectionTime("10:30", "11:10"),
        SectionTime("11:20", "12:00"),
        SectionTime("14:30", "15:10"),
        SectionTime("15:20", "16:00"),
        SectionTime("16:10", "16:50"),
        SectionTime("17:00", "17:40"),
        SectionTime("19:30", "20:10"),
        SectionTime("20:20", "21:00")
    )

    private val TIME_PATTERN = Regex("^([01]?\\d|2[0-3]):[0-5]\\d$")

    fun isValid(time: String): Boolean = TIME_PATTERN.matches(time.trim())

    /** 存储字符串还原成列表；缺失或损坏的部分回到默认值 */
    fun decode(raw: String?): List<SectionTime> {
        if (raw.isNullOrBlank()) return DEFAULT
        val parts = raw.split(";")
        val parsed = parts.mapNotNull { part ->
            val pieces = part.split("-")
            if (pieces.size != 2) return@mapNotNull null
            val start = pieces[0].trim()
            val end = pieces[1].trim()
            if (!isValid(start) || !isValid(end)) null else SectionTime(start, end)
        }
        return when {
            parsed.isEmpty() -> DEFAULT
            parsed.size < DEFAULT.size -> parsed + DEFAULT.drop(parsed.size)
            else -> parsed
        }
    }

    fun encode(list: List<SectionTime>): String =
        list.joinToString(";") { "${it.start}-${it.end}" }

    /** 「08:00–08:40」这种给提示文案用的写法 */
    fun rangeLabel(time: SectionTime): String = "${time.start} - ${time.end}"
}
