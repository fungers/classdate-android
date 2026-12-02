package com.zhixing.timetable.network

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 全局共享的底层 OkHttpClient（复用连接池与线程池）。
 * 各业务客户端通过 [OkHttpClient.newBuilder] 挂载独立的 CookieJar 和超时策略。
 */
internal object SharedHttp {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
