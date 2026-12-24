package dev.follow.music.platform

import android.util.Log

private const val LOGCAT_TAG = "Follow"

actual fun writePlatformLog(level: String, tag: String, message: String) {
    val priority = when (level) {
        "W" -> Log.WARN
        "E" -> Log.ERROR
        else -> Log.INFO
    }
    Log.println(priority, LOGCAT_TAG, "$tag: $message")
}
