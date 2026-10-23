package com.biosensor.migratedev.decisioncore.patch

import com.biosensor.migratedev.decisioncore.cgm.CgmRecord
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/** 归档段的类别；SUMMARY 单独一类，方便统计与哈希规范化。 */
enum class PatchSegmentKind { EIS1, EIS2, CA, SUMMARY, OTHER }

/**
 * 归档段：一个 LOG 声明带它后面的数据点，或一条摘要。
 *
 * 切法与 [com.biosensor.migratedev.port.cgm.CgmFileAppend] 一致：
 * LOG 起新段、摘要单独成段、Marker 不参与、其他行归当前段。
 */
data class PatchSegment(
    val records: List<CgmRecord>,
    val kind: PatchSegmentKind,
    val logAtText: String?,
    val logAtMillis: Long?,
    val pointCount: Int,
) {
    val lines: List<String> = records.map { it.text }

    /** 摘要用规范化文本（去掉 UUID/summarize 前缀），其余用原文。 */
    val hashText: String =
        if (kind == PatchSegmentKind.SUMMARY) PatchArchive.canonicalSummaryText(lines.first())
        else lines.joinToString("\n")
}

/** 一个测量组：新固件 EIS1+EIS2+CA(+SUMMARY)，旧固件 EIS1(+CA)。 */
data class MeasurementGroup(
    val segments: List<PatchSegment>,
    val complete: Boolean,
    /** 用于 measurementKey 的后半段：摘要时间 / EIS1 的 LOG 时间 / 段哈希前 12 位。 */
    val keySuffix: String,
    val logAtText: String?,
    val logAtMillis: Long?,
    /** 不完整或前缀冲突时的原因；正常为 null。 */
    val warning: String? = null,
) {
    val pointCount: Int get() = segments.sumOf { it.pointCount }
    val measurementKey: String get() = keySuffix
    fun key(deviceId: String, patchId: String): String = "$deviceId:$patchId:$keySuffix"
}

/** 绑定时的设备文件基线：段数与最后一段哈希。 */
data class ArchiveBaseline(
    val segmentCount: Int,
    val tailSha256: String?,
) {
    companion object {
        fun of(segments: List<PatchSegment>): ArchiveBaseline =
            ArchiveBaseline(
                segments.size,
                segments.lastOrNull()?.let { PatchArchive.segmentHash(it) },
            )

        val Empty = ArchiveBaseline(0, null)
    }
}

data class ArchiveCandidates(
    val groups: List<MeasurementGroup>,
    /** 基线段数/尾哈希对不上：文件被重建/删过，退回时间筛选。 */
    val baselineValid: Boolean,
    val warning: String? = null,
)

/** 纯规则：不碰文件、不碰数据库，单测直接覆盖。 */
object PatchArchive {

    private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun segments(records: List<CgmRecord>): List<PatchSegment> {
        val raw = mutableListOf<MutableList<CgmRecord>>()
        var current: MutableList<CgmRecord>? = null
        for (record in records) {
            when (record) {
                is CgmRecord.Marker -> Unit
                is CgmRecord.Log -> {
                    current = mutableListOf(record)
                    raw.add(current)
                }
                is CgmRecord.Summarize -> {
                    raw.add(mutableListOf(record))
                    current = null
                }
                else -> {
                    if (current == null) {
                        current = mutableListOf()
                        raw.add(current)
                    }
                    current.add(record)
                }
            }
        }
        return raw.map { buildSegment(it) }
    }

    private fun buildSegment(records: MutableList<CgmRecord>): PatchSegment {
        val first = records.firstOrNull()
        val kind = when (first) {
            is CgmRecord.Log -> when (first.type) {
                1 -> PatchSegmentKind.EIS1
                4 -> PatchSegmentKind.EIS2
                2 -> PatchSegmentKind.CA
                else -> PatchSegmentKind.OTHER
            }
            is CgmRecord.Summarize -> PatchSegmentKind.SUMMARY
            else -> PatchSegmentKind.OTHER
        }
        val logAtText = when (first) {
            is CgmRecord.Log -> first.measuredAt
            is CgmRecord.Summarize -> first.measuredAt
            else -> null
        }
        // 用一次性拷贝冻结：current 之后还会增长，但 hashText/pointCount 在构造时已定型
        val frozen = records.toList()
        return PatchSegment(
            records = frozen,
            kind = kind,
            logAtText = logAtText,
            logAtMillis = parseTime(logAtText),
            pointCount = frozen.count { it is CgmRecord.Eis || it is CgmRecord.Ca },
        )
    }

    /**
     * 按测量组切分：EIS1 起新组，EIS2/CA/SUMMARY 归当前组。
     * 新格式组要求 EIS1→EIS2→CA（摘要可选）；旧格式要求 EIS1 或 EIS1→CA。
     */
    fun groups(segments: List<PatchSegment>): List<MeasurementGroup> {
        val raw = mutableListOf<MutableList<PatchSegment>>()
        for (segment in segments) {
            if (segment.kind == PatchSegmentKind.OTHER) continue
            if (segment.kind == PatchSegmentKind.EIS1 || raw.isEmpty()) {
                raw.add(mutableListOf(segment))
            } else {
                raw.last().add(segment)
            }
        }
        return raw.map { group -> buildGroup(group) }
    }

    private fun buildGroup(segments: List<PatchSegment>): MeasurementGroup {
        val kinds = segments.map { it.kind }
        val newFormat = segments.any { segment ->
            segment.kind == PatchSegmentKind.EIS2 ||
                segment.records.any {
                    it is CgmRecord.Eis &&
                        (it.text.startsWith("EIS1:") || it.text.startsWith("EIS2:"))
                } ||
                segment.records.any {
                    it is CgmRecord.Summarize && it.values.size >= 3
                }
        }
        val summary = segments.firstOrNull { it.kind == PatchSegmentKind.SUMMARY }
        val eis1 = segments.firstOrNull { it.kind == PatchSegmentKind.EIS1 }
        val expected = if (newFormat) {
            listOf(PatchSegmentKind.EIS1, PatchSegmentKind.EIS2, PatchSegmentKind.CA)
        } else {
            null
        }

        val dataKinds = kinds.filter { it != PatchSegmentKind.SUMMARY }
        val complete = if (expected != null) {
            dataKinds == expected
        } else {
            dataKinds == listOf(PatchSegmentKind.EIS1) ||
                dataKinds == listOf(PatchSegmentKind.EIS1, PatchSegmentKind.CA)
        }
        val warning = when {
            complete -> null
            expected != null -> "测量组不完整：${kinds.joinToString("→") { kindLabel(it) }}"
            else -> "旧格式测量组不完整：${kinds.joinToString("→") { kindLabel(it) }}"
        }

        val keyTime = summary?.logAtText ?: eis1?.logAtText
        val keySuffix = keyTime ?: segments.firstOrNull()?.let { segmentHash(it).take(12) }.orEmpty()
        return MeasurementGroup(
            segments = segments,
            complete = complete,
            keySuffix = keySuffix,
            logAtText = keyTime,
            logAtMillis = parseTime(keyTime),
            warning = warning,
        )
    }

    /**
     * 基线 → 首次对时截断 → 测量组。
     *
     * 基线对不上时退回全部段（文件被重建/删过），并带 warning；不静默。
     */
    fun candidates(
        allSegments: List<PatchSegment>,
        baseline: ArchiveBaseline,
        firstSyncAtMillis: Long?,
    ): ArchiveCandidates {
        val baselineValid = baseline.segmentCount <= allSegments.size &&
            (baseline.segmentCount == 0 ||
                segmentHash(allSegments[baseline.segmentCount - 1]) == baseline.tailSha256)
        val afterBaseline = if (baselineValid) {
            allSegments.drop(baseline.segmentCount)
        } else {
            allSegments
        }
        val groups = groups(afterBaseline).filter { group ->
            if (firstSyncAtMillis == null) true
            else group.logAtMillis != null && group.logAtMillis >= firstSyncAtMillis - 60_000L
        }
        return ArchiveCandidates(
            groups = groups,
            baselineValid = baselineValid,
            warning = if (baselineValid) null
            else "设备文件基线失效（可能被重建或删除），本次按时间重新筛选",
        )
    }

    /** 摘要规范化：`summarize:` / `<uuid>:` 统一成 `summarize:`，值保持原文。 */
    fun canonicalSummaryText(text: String): String {
        val colon = text.indexOf(':')
        if (colon <= 0) return text
        return "summarize:" + text.substring(colon + 1)
    }

    /** 归档写摘要：把前缀换成当前 lease 的 patchId。 */
    fun stampSummary(text: String, patchId: String): String {
        val colon = text.indexOf(':')
        if (colon <= 0) return text
        return "$patchId:" + text.substring(colon + 1)
    }

    /** 数据段用原文，摘要段用规范化文本。 */
    fun segmentHash(segment: PatchSegment): String = sha256(segment.hashText)

    fun segmentHash(text: String): String = sha256(text)

    /** `yyyy-MM-dd HH:mm:ss` 按手机默认时区解析；解析失败返回 null。 */
    fun parseTime(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        return try {
            LocalDateTime.parse(text.trim(), TIME_FORMAT)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        } catch (_: DateTimeParseException) {
            null
        }
    }

    fun formatTime(millis: Long): String =
        LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(millis), ZoneId.systemDefault())
            .format(TIME_FORMAT)

    private fun kindLabel(kind: PatchSegmentKind): String = when (kind) {
        PatchSegmentKind.EIS1 -> "EIS1"
        PatchSegmentKind.EIS2 -> "EIS2"
        PatchSegmentKind.CA -> "CA"
        PatchSegmentKind.SUMMARY -> "摘要"
        PatchSegmentKind.OTHER -> "其他"
    }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
