package com.biosensor.migratedev.decisioncore.cgm

data class GroupDto(
    val patchId: String,
    val measuredAt: String,
    val eis: EisSegmentDto,
    val ca: CaSegmentDto?,
    val summary: SummaryDto,
) {
    val lines: List<String>
        get() = eis.lines + ca?.lines.orEmpty() + summary.text
    val pointCount: Int
        get() = eis.points.size + (ca?.points?.size ?: 0)
}

data class EisPointDto(
    val seq: Int,
    val ts: Int,
    val v1: String,
    val v2: String,
    val v3: String,
    val v4: String,
    val text: String,
)

data class EisSegmentDto(
    val measuredAt: String,
    val logText: String,
    val points: List<EisPointDto>,
) {
    val lines: List<String> get() = listOf(logText) + points.map { it.text }
}

data class CaPointDto(val seq: Int, val value: String, val text: String)

data class CaSegmentDto(
    val measuredAt: String,
    val logText: String,
    val points: List<CaPointDto>,
) {
    val lines: List<String> get() = listOf(logText) + points.map { it.text }
}

data class SummaryDto(
    val patchId: String,
    val measuredAt: String,
    val ca: String,
    val eis: String,
    val text: String,
)

internal data class Segment(
    val log: CgmRecord.Log,
    val points: List<CgmRecord>,
    val summaries: List<CgmRecord.Summarize>,
)

sealed interface GroupParseResult {
    data class Ok(val groups: List<GroupDto>) : GroupParseResult
    data class Failed(val reason: String) : GroupParseResult
}

object CgmGroups {
    private val SEGMENT_TYPES = setOf(1, 2)
    private val TIMESTAMP_PATTERN = Regex("""\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}""")

    fun parse(records: List<CgmRecord>): GroupParseResult {
        val segments = mutableListOf<Segment>()
        var log: CgmRecord.Log? = null
        val points = mutableListOf<CgmRecord>()
        val summaries = mutableListOf<CgmRecord.Summarize>()
        var summarySeen = false

        fun closeSegment(): String? {
            val current = log ?: return null
            val failure = segmentFailure(current, points)
            if (failure != null) return failure
            segments += Segment(current, points.toList(), summaries.toList())
            points.clear()
            summaries.clear()
            summarySeen = false
            return null
        }

        for (record in records) {
            when (record) {
                is CgmRecord.Invalid -> return GroupParseResult.Failed("无法识别的行: ${record.text}")
                is CgmRecord.Log -> {
                    closeSegment()?.let { return GroupParseResult.Failed(it) }
                    if (record.type !in SEGMENT_TYPES) {
                        return GroupParseResult.Failed("LOG:${record.round} 未知段类型: ${record.type}")
                    }
                    log = record
                    points.clear()
                    summaries.clear()
                    summarySeen = false
                }
                is CgmRecord.Eis, is CgmRecord.Ca -> {
                    if (log == null) {
                        return GroupParseResult.Failed("数据行前无 LOG 段声明: ${record.text}")
                    }
                    if (summarySeen) {
                        return GroupParseResult.Failed("摘要后还有数据: ${record.text}")
                    }
                    points += record
                }
                is CgmRecord.Summarize -> {
                    if (log == null) {
                        return GroupParseResult.Failed("摘要前无 LOG 段声明: ${record.text}")
                    }
                    summarySeen = true
                    summaries += record
                }
                is CgmRecord.Marker -> Unit
            }
        }
        closeSegment()?.let { return GroupParseResult.Failed(it) }

        val groups = splitIntoGroups(segments)
            ?: return GroupParseResult.Failed("测量组缺少 EIS(类型 1)段")
        val parsed = groups.mapIndexed { index, group ->
            parseGroup(group) ?: return GroupParseResult.Failed(reason(index + 1, group))
        }
        return GroupParseResult.Ok(parsed)
    }

    private fun splitIntoGroups(segments: List<Segment>): List<List<Segment>>? {
        if (segments.isEmpty()) return emptyList()
        if (segments.first().log.type != 1) return null
        val groups = mutableListOf<MutableList<Segment>>()
        for (segment in segments) {
            if (segment.log.type == 1) groups += mutableListOf(segment)
            else groups.last() += segment
        }
        return groups
    }

    private fun parseGroup(segments: List<Segment>): GroupDto? {
        val types = segments.map { it.log.type }
        if (types != listOf(1) && types != listOf(1, 2)) return null
        val summary = segments.flatMap { it.summaries }.singleOrNull() ?: return null
        if (summary.values.size != 2) return null
        val patchId = summary.patchId ?: return null
        val measuredAt = segments.first().log.measuredAt
        if (summary.measuredAt != measuredAt) return null
        return GroupDto(
            patchId = patchId,
            measuredAt = measuredAt,
            eis = segments[0].toEisSegmentDto(),
            ca = segments.getOrNull(1)?.toCaSegmentDto(),
            summary = SummaryDto(
                patchId = patchId,
                measuredAt = summary.measuredAt,
                ca = summary.values[0],
                eis = summary.values[1],
                text = summary.text,
            ),
        )
    }

    private fun reason(number: Int, group: List<Segment>): String {
        val types = group.map { it.log.type }
        val summaries = group.flatMap { it.summaries }
        val summary = summaries.firstOrNull()
        return when {
            summaries.size > 1 -> "第 $number 个测量组出现多条摘要"
            summary == null -> "第 $number 个测量组缺少摘要（需要 <uuid>: 前缀）"
            summary.patchId == null ->
                "第 $number 个测量组摘要缺少贴片编号（固件未升级，请升级固件后重试）"
            summary.values.size != 2 ->
                "第 $number 个测量组摘要应为 2 个值（CA/EIS），实际 ${summary.values.size} 个"
            summary.measuredAt != group.first().log.measuredAt ->
                "第 $number 个测量组摘要时间 ${summary.measuredAt} 与 EIS 段 ${group.first().log.measuredAt} 不一致"
            else -> "第 $number 个测量组旧格式应为 1 或 1→2，实际 ${types.joinToString("→")}"
        }
    }

    private fun segmentFailure(
        declaration: CgmRecord.Log,
        points: List<CgmRecord>,
    ): String? {
        val label = "LOG:${declaration.round} ${typeLabel(declaration.type)} 段"
        if (!TIMESTAMP_PATTERN.matches(declaration.measuredAt)) {
            return "$label 时间戳格式异常: ${declaration.measuredAt}"
        }
        if (points.size != declaration.pointCount) {
            return "$label 声明 ${declaration.pointCount} 点，实际 ${points.size} 点"
        }
        val wrongType = points.firstOrNull { point ->
            when (declaration.type) {
                1 -> point !is CgmRecord.Eis
                2 -> point !is CgmRecord.Ca
                else -> true
            }
        }
        if (wrongType != null) {
            return "$label 数据点类型错误: ${wrongType.text}"
        }
        for ((index, point) in points.withIndex()) {
            val seq = if (point is CgmRecord.Eis) point.seq else (point as CgmRecord.Ca).seq
            if (seq != index + 1) return "${label}第 ${index + 1} 点 seq 应为 ${index + 1}，实际 $seq"
        }
        if (declaration.type == 1) {
            for ((index, point) in points.withIndex()) {
                val eis = point as CgmRecord.Eis
                val expectedTs = 60 + index * 10
                if (eis.ts != expectedTs) {
                    return "$label seq=${eis.seq} 的 ts 应为 $expectedTs，实际 ${eis.ts}"
                }
            }
        }
        return null
    }

    private fun typeLabel(type: Int): String = when (type) {
        1 -> "EIS"
        2 -> "CA"
        else -> "类型 $type"
    }
}

private fun Segment.toEisSegmentDto(): EisSegmentDto = EisSegmentDto(
    measuredAt = log.measuredAt,
    logText = log.text,
    points = points.map {
        val eis = it as CgmRecord.Eis
        EisPointDto(eis.seq, eis.ts, eis.v1, eis.v2, eis.v3, eis.v4, eis.text)
    },
)

private fun Segment.toCaSegmentDto(): CaSegmentDto = CaSegmentDto(
    measuredAt = log.measuredAt,
    logText = log.text,
    points = points.map {
        val ca = it as CgmRecord.Ca
        CaPointDto(ca.seq, ca.value, ca.text)
    },
)
