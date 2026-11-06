package com.biosensor.migratedev.translation.cgm

import com.biosensor.migratedev.decisioncore.upload.ResultUnit
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

const val CGM_RANGE_LOW = 3.9
const val CGM_RANGE_HIGH = 7.8

private const val MARD_MIN = 0.0
private const val MARD_MAX = 100.0

data class CgmUnitSummary(
    val unit: Int,
    val title: String?,
    val pointCount: Int,
    val mard: Double?,
    val mean: Double?,
    val highRatio: Double,
    val lowRatio: Double,
    val durationMillis: Long?,
    val firstTime: String?,
    val lastTime: String?
)

internal fun ResultUnit.toSummary(): CgmUnitSummary {
    val values = points.map { it.predicted }.filter { it.isFinite() }
    return CgmUnitSummary(
        unit = unit,
        title = title,
        pointCount = points.size,
        mard = mard.takeIf { it.isFinite() && it > MARD_MIN && it <= MARD_MAX },
        mean = if (values.isEmpty()) null else values.average(),
        highRatio = values.ratio { it > CGM_RANGE_HIGH },
        lowRatio = values.ratio { it < CGM_RANGE_LOW },
        durationMillis = durationMillis(),
        firstTime = points.firstOrNull()?.rawTime,
        lastTime = points.lastOrNull()?.rawTime
    )
}

private fun List<Double>.ratio(predicate: (Double) -> Boolean): Double =
    if (isEmpty()) 0.0 else count(predicate).toDouble() / size

private fun ResultUnit.durationMillis(): Long? {
    val first = points.firstOrNull() ?: return null
    val last = points.lastOrNull() ?: return null
    val start = parseRawTime(first.rawTime)
    val end = parseRawTime(last.rawTime)
    if (start != null && end != null) {
        return Duration.between(start, end).toMillis().takeIf { it > 0 }
    }
    return (last.time - first.time).toLong().times(1000L).takeIf { it > 0 }
}

private val RAW_TIME_FORMATS = listOf(
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
)

private fun parseRawTime(text: String?): LocalDateTime? {
    if (text.isNullOrBlank()) return null
    for (format in RAW_TIME_FORMATS) {
        try {
            return LocalDateTime.parse(text, format)
        } catch (_: DateTimeParseException) {
        }
    }
    return null
}
