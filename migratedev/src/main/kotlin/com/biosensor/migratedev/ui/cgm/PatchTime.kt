package com.biosensor.migratedev.ui.cgm

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val PATCH_TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

private val PATCH_CLOCK_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MM-dd HH:mm")

internal fun formatPatchTime(millis: Long): String =
    format(millis, PATCH_TIME_FORMAT)

internal fun formatPatchClock(millis: Long): String =
    format(millis, PATCH_CLOCK_FORMAT)

internal fun formatDuration(millis: Long): String {
    val minutes = millis.coerceAtLeast(0) / 60_000
    return when {
        minutes < 1 -> "不足 1m"
        minutes < 60 -> "${minutes}m"
        minutes < MINUTES_PER_DAY -> hoursAndMinutes(minutes)
        else -> daysAndHours(minutes)
    }
}

private fun format(millis: Long, pattern: DateTimeFormatter): String =
    LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())
        .format(pattern)

private fun hoursAndMinutes(minutes: Long): String {
    val rest = minutes % 60
    return "${minutes / 60}h" + if (rest > 0) "${rest}m" else ""
}

private fun daysAndHours(minutes: Long): String {
    val hours = minutes % MINUTES_PER_DAY / 60
    return "${minutes / MINUTES_PER_DAY}d" + if (hours > 0) "${hours}h" else ""
}

private const val MINUTES_PER_DAY = 24 * 60L
