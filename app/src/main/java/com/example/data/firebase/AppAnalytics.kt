package com.example.data.firebase

import android.content.Context
import android.util.Log

class AppAnalytics private constructor(@Suppress("UNUSED_PARAMETER") private val context: Context) {
    fun logEvent(name: String, params: Map<String, Any?> = emptyMap()) {
        Log.d("AppAnalytics", "event=$name params=$params")
    }

    fun recordWatchTime(seconds: Long, animeId: String, episodeId: String) {
        Log.d("AppAnalytics", "watch_time=${seconds}s anime=$animeId ep=$episodeId")
    }

    companion object {
        @Volatile
        private var instance: AppAnalytics? = null

        fun getInstance(context: Context): AppAnalytics {
            return instance ?: synchronized(this) {
                instance ?: AppAnalytics(context.applicationContext).also { instance = it }
            }
        }
    }
}
