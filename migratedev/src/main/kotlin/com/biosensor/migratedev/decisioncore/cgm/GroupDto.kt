package com.biosensor.migratedev.decisioncore.cgm

sealed interface GroupDto {
    val patchId: String
    val measuredAt: String
    val summary: SummaryDto
    val lines: List<String>
    val pointCount: Int
}

data class V1GroupDto(
    override val patchId: String,
    override val measuredAt: String,
    val eis: EisSegmentDto,
    val ca: CaSegmentDto?,
    override val summary: V1SummaryDto,
) : GroupDto {
    override val lines: List<String>
        get() = eis.lines + ca?.lines.orEmpty() + summary.text
    override val pointCount: Int
        get() = eis.points.size + (ca?.points?.size ?: 0)
}

data class V2GroupDto(
    override val patchId: String,
    override val measuredAt: String,
    val eis1: EisSegmentDto,
    val eis2: EisSegmentDto,
    val ca: CaSegmentDto,
    override val summary: V2SummaryDto,
) : GroupDto {
    override val lines: List<String>
        get() = eis1.lines + eis2.lines + ca.lines + summary.text
    override val pointCount: Int
        get() = eis1.points.size + eis2.points.size + ca.points.size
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

sealed interface SummaryDto {
    val patchId: String
    val measuredAt: String
    val text: String
}

data class V1SummaryDto(
    override val patchId: String,
    override val measuredAt: String,
    val ca: String,
    val eis: String,
    override val text: String,
) : SummaryDto

data class V2SummaryDto(
    override val patchId: String,
    override val measuredAt: String,
    val eis1: String,
    val eis2: String,
    val ca: String,
    override val text: String,
) : SummaryDto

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
    private val SEGMENT_TYPES = setOf(1, 2, 4)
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
        val parsed = mutableListOf<GroupDto>()
        for ((index, group) in groups.withIndex()) {
            val dto = if (isVersion2(group)) V2GroupParser.parse(group)
            else V1GroupParser.parse(group)
            if (dto == null) return GroupParseResult.Failed(reason(index + 1, group))
            parsed += dto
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

    private fun isVersion2(group: List<Segment>): Boolean =
        group.any { it.log.type == 4 } ||
            group.any { segment ->
                segment.points.any {
                    it is CgmRecord.Eis && (it.channel == 2 || it.text.startsWith("EIS1:"))
                }
            } ||
            group.flatMap { it.summaries }.any { it.values.size >= 3 }

    private fun reason(number: Int, group: List<Segment>): String {
        val types = group.map { it.log.type }
        val summaries = group.flatMap { it.summaries }
        val summary = summaries.firstOrNull()
        val version2 = isVersion2(group)
        return when {
            summaries.size > 1 -> "第 $number 个测量组出现多条摘要"
            summary == null -> "第 $number 个测量组缺少摘要（需要 <uuid>: 前缀）"
            summary.patchId == null ->
                "第 $number 个测量组摘要缺少贴片编号（固件未升级，请升级固件后重试）"
            version2 && summary.values.size != 3 ->
                "第 $number 个测量组摘要应为 3 个值（EIS1/EIS2/CA），实际 ${summary.values.size} 个"
            !version2 && summary.values.size != 2 ->
                "第 $number 个测量组摘要应为 2 个值（CA/EIS），实际 ${summary.values.size} 个"
            summary.measuredAt != group.first().log.measuredAt ->
                "第 $number 个测量组摘要时间 ${summary.measuredAt} 与 EIS 段 ${group.first().log.measuredAt} 不一致"
            version2 -> "第 $number 个测量组${version2ShapeProblem(types)}"
            else -> "第 $number 个测量组旧格式应为 1 或 1→2，实际 ${types.joinToString("→")}"
        }
    }

    private fun version2ShapeProblem(types: List<Int>): String = when {
        !types.contains(4) -> "缺少 EIS2(类型 4)段"
        !types.contains(2) -> "缺少 CA(类型 2)段"
        else -> "顺序应为 1→4→2，实际 ${types.joinToString("→")}"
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
        val expectedChannel = when (declaration.type) {
            1 -> 1
            4 -> 2
            else -> null
        }
        val wrongType = points.firstOrNull { point ->
            when (declaration.type) {
                1, 4 -> point !is CgmRecord.Eis || point.channel != expectedChannel
                2 -> point !is CgmRecord.Ca
                else -> true
            }
        }
        if (wrongType != null) {
            if (expectedChannel != null && wrongType is CgmRecord.Eis) {
                return "$label 通道错误: 期望 EIS$expectedChannel，实际 EIS${wrongType.channel}（${wrongType.text}）"
            }
            return "$label 数据点类型错误: ${wrongType.text}"
        }
        for ((index, point) in points.withIndex()) {
            val seq = if (point is CgmRecord.Eis) point.seq else (point as CgmRecord.Ca).seq
            if (seq != index + 1) return "${label}第 ${index + 1} 点 seq 应为 ${index + 1}，实际 $seq"
        }
        if (declaration.type == 1 || declaration.type == 4) {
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
        4 -> "EIS2"
        2 -> "CA"
        else -> "类型 $type"
    }
}

private object V1GroupParser {
    fun parse(segments: List<Segment>): V1GroupDto? {
        val types = segments.map { it.log.type }
        if (types != listOf(1) && types != listOf(1, 2)) return null
        val summary = segments.flatMap { it.summaries }.singleOrNull() ?: return null
        if (summary.values.size != 2) return null
        val patchId = summary.patchId ?: return null
        val measuredAt = segments.first().log.measuredAt
        if (summary.measuredAt != measuredAt) return null
        return V1GroupDto(
            patchId = patchId,
            measuredAt = measuredAt,
            eis = segments[0].toEisSegmentDto(),
            ca = segments.getOrNull(1)?.toCaSegmentDto(),
            summary = V1SummaryDto(
                patchId = patchId,
                measuredAt = summary.measuredAt,
                ca = summary.values[0],
                eis = summary.values[1],
                text = summary.text,
            ),
        )
    }
}

private object V2GroupParser {
    fun parse(segments: List<Segment>): V2GroupDto? {
        if (segments.map { it.log.type } != listOf(1, 4, 2)) return null
        val summary = segments.flatMap { it.summaries }.singleOrNull() ?: return null
        if (summary.values.size != 3) return null
        val patchId = summary.patchId ?: return null
        val measuredAt = segments.first().log.measuredAt
        if (summary.measuredAt != measuredAt) return null
        return V2GroupDto(
            patchId = patchId,
            measuredAt = measuredAt,
            eis1 = segments[0].toEisSegmentDto(),
            eis2 = segments[1].toEisSegmentDto(),
            ca = segments[2].toCaSegmentDto(),
            summary = V2SummaryDto(
                patchId = patchId,
                measuredAt = summary.measuredAt,
                eis1 = summary.values[0],
                eis2 = summary.values[1],
                ca = summary.values[2],
                text = summary.text,
            ),
        )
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
