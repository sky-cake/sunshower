package org.ayasequart.sunshower.util

import java.util.Locale

fun extForMime(mime: String): String = when (mime) {
    "video/webm", "audio/webm" -> ".webm"
    "audio/mp4" -> ".m4a"
    else -> ".mp4"
}

fun durationText(durationUs: Long): String? {
    if (durationUs <= 0) return null
    val totalSeconds = durationUs / 1_000_000L
    return "%d:%02d".format(Locale.US, totalSeconds / 60, totalSeconds % 60)
}

fun durationTextPrecise(durationUs: Long): String? {
    if (durationUs <= 0) return null
    val tenths = durationUs / 100_000L
    return "%d:%02d.%d".format(Locale.US, tenths / 600, (tenths / 10) % 60, tenths % 10)
}

fun trimTimestamp(timeUs: Long): String {
    val ms = timeUs / 1000
    val minutes = ms / 60_000
    val seconds = ms / 1000 % 60
    return if (minutes >= 60) {
        "%d:%02d:%02d.%03d".format(Locale.US, minutes / 60, minutes % 60, seconds, ms % 1000)
    } else {
        "%d:%02d.%03d".format(Locale.US, minutes, seconds, ms % 1000)
    }
}
