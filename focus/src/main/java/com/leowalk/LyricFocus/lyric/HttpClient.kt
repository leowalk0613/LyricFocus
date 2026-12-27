package com.leowalk.LyricFocus.lyric

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object HttpClient {

    /** 普通歌词源请求：单行/单首歌，快速返回 */
    val instance: OkHttpClient by lazy {
        build(connectSeconds = 10, readSeconds = 10, writeSeconds = 10)
    }

    /**
     * AI 翻译/歌词净化：整首歌词一次性发送，长歌输出动辄 20~60 秒，
     * 用 10 秒读超时必然超时失败，这里单独放宽。
     */
    val aiInstance: OkHttpClient by lazy {
        build(connectSeconds = 15, readSeconds = 120, writeSeconds = 30)
    }

    private fun build(connectSeconds: Long, readSeconds: Long, writeSeconds: Long): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(connectSeconds, TimeUnit.SECONDS)
            .readTimeout(readSeconds, TimeUnit.SECONDS)
            .writeTimeout(writeSeconds, TimeUnit.SECONDS)
            .build()
    }
}
