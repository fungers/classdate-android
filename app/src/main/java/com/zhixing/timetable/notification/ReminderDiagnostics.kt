package com.zhixing.timetable.notification

import android.util.Log

/** 只记录阶段和异常类型，不把课程、账号或系统异常消息写入日志。 */
internal object ReminderDiagnostics {
    fun record(stage: String, error: Throwable? = null) {
        if (error == null) Log.i("ClassReminder", stage)
        else Log.w("ClassReminder", "$stage: ${error.javaClass.simpleName}")
    }
}
