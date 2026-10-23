package com.biosensor.migratedev.decisioncore.cgm

/** END 到达后检查整次回放。例子见 docs/SOP/Workflow/03-缓存明文流.md §3.2。 */
object CacheValidators {
    fun validate(records: List<CgmRecord>): ValidationConclusion {
        val playback = CacheBoundaryTrimmer.trim(records)
        if (playback.isEmpty()) {
            val reason = "缺少 Start Playback / Playback all done 边界"
            return ValidationConclusion(false, reason, checks = listOf(ValidationCheck("回放边界", false, reason)))
        }
        val data = CacheRecordDeduper.dedupe(playback)
        val duplicateCount = playback.count { it !is CgmRecord.Marker } - data.size
        val checks = listOf(
            ValidationCheck("回放边界", true, "START 和 END 齐全，边界外忽略 ${records.size - playback.size} 条记录"),
            ValidationCheck("接收重发", true, "合并 $duplicateCount 条相邻重复记录，边界标记不写入文件")
        )
        val result = CacheStructureValidator.validate(data)
        return ValidationConclusion(result.ok, result.message, if (result.ok) data else emptyList(), checks + result.checks)
    }
}

data class ValidationCheck(val name: String, val passed: Boolean, val detail: String)

data class ValidationConclusion(
    val complete: Boolean, val reason: String? = null, val records: List<CgmRecord> = emptyList(),
    val checks: List<ValidationCheck> = emptyList()
)

/** 例：杂散 EIS → START → 本次数据 → END → 下次数据。只取 START 到首个 END。 */
object CacheBoundaryTrimmer {
    fun trim(records: List<CgmRecord>): List<CgmRecord> {
        val start = records.indexOfFirst { it is CgmRecord.Marker && it.kind == MarkerKind.START }
        val end = records.indexOfFirst { it is CgmRecord.Marker && it.kind == MarkerKind.END }
        if (start < 0 || end < start) return emptyList()
        return records.subList(start, end + 1)
    }
}

/** 例：EIS:1 原文连续收到两次，只留一次；不同 LOG 段中的相同点仍保留。 */
object CacheRecordDeduper {
    fun dedupe(records: List<CgmRecord>): List<CgmRecord> {
        val result = mutableListOf<CgmRecord>()
        for (record in records) {
            if (record is CgmRecord.Marker) continue
            if (record.text != result.lastOrNull()?.text) result += record
        }
        return result
    }
}

/**
 * 逐段检查 + 测量组完整性。
 *
 * 段：`LOG:` 声明带它后面的数据点。类型 1=EIS1、4=EIS2、2=CA；
 * EIS 段要求 seq 按接收顺序 1..n、ts 从 60 起每点加 10；CA 只查点数与 seq。
 *
 * 组：一个类型 1 的 LOG 起一个新组；旧格式组是 类型 1 + 类型 2（可只有类型 1），
 * 新格式组必须是 类型 1 → 类型 4 → 类型 2 齐全且顺序正确；缺一即整次读失败。
 * 段数多时逐段上报会把界面刷满，所以只报第一条结论。
 */
object CacheStructureValidator {
    data class StructureResult(
        val ok: Boolean, val message: String? = null, val checks: List<ValidationCheck> = emptyList()
    )

    fun validate(records: List<CgmRecord>): StructureResult {
        val segments = mutableListOf<Segment>()
        var declaration: SegmentDeclaration? = null
        val points = mutableListOf<CgmRecord>()
        val summaries = mutableListOf<CgmRecord.Summarize>()
        var summarySeen = false

        /** 结算上一段。返回失败原因；null 表示通过。 */
        fun closeSegment(): String? {
            val segment = declaration ?: return null
            val reason = segmentFailure(segment, points)
            if (reason != null) return reason
            segments += Segment(segment, points.toList(), summaries.toList())
            points.clear()
            summaries.clear()
            summarySeen = false
            return null
        }

        for (record in records) {
            when (record) {
                is CgmRecord.Log -> {
                    closeSegment()?.let { return structureFailure(it) }
                    val parsed = LogFields.parse(record.text)
                        ?: return structureFailure("LOG 段声明格式异常: ${record.text}")
                    if (parsed.type != 1 && parsed.type != 2 && parsed.type != 4) {
                        return structureFailure("LOG:${parsed.round} 未知段类型: ${parsed.type}")
                    }
                    declaration = SegmentDeclaration(
                        number = parsed.round.toString(),
                        type = parsed.type,
                        pointCount = parsed.pointCount,
                        measuredAt = parsed.measuredAt,
                    )
                    points.clear()
                    summaries.clear()
                    summarySeen = false
                }
                is CgmRecord.Eis, is CgmRecord.Ca -> {
                    if (declaration == null) {
                        return structureFailure("数据行前无 LOG 段声明: ${record.text}")
                    }
                    if (summarySeen) {
                        return structureFailure("摘要后还有数据: ${record.text}")
                    }
                    points += record
                }
                is CgmRecord.Summarize -> {
                    summarySeen = true
                    summaries += record
                }
                is CgmRecord.Marker -> Unit
            }
        }
        // 新 LOG 结束上一段；回放结尾结束最后一段。没有 LOG 和数据点的空回放合法。
        closeSegment()?.let { return structureFailure(it) }
        validateGroups(segments)?.let { return structureFailure(it) }

        val pointTotal = segments.sumOf { it.points.size }
        val detail = if (segments.isEmpty()) "空缓存，0 个数据点"
        else "${segments.size} 段 · $pointTotal 点 · seq 与 ts 连续"
        return StructureResult(true, checks = listOf(ValidationCheck("缓存结构", true, detail)))
    }

    /** 返回本段第一处不合格的原因；null 表示本段通过。 */
    private fun segmentFailure(
        declaration: SegmentDeclaration, points: List<CgmRecord>
    ): String? {
        val label = "LOG:${declaration.number} ${typeLabel(declaration.type)} 段"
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
            val expected = index + 1
            if (seq != expected) return "${label}第 $expected 点 seq 应为 $expected，实际 $seq"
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

    /**
     * 组完整性。新格式组必须 1 → 4 → 2 齐全；旧格式组保持 1 或 1 → 2。
     * 新格式识别：出现类型 4、`EIS1:`/`EIS2:` 行、或 3 值摘要，任一即可。
     */
    private fun validateGroups(segments: List<Segment>): String? {
        if (segments.isEmpty()) return null
        val groups = mutableListOf<MutableList<Segment>>()
        for (segment in segments) {
            if (segment.declaration.type == 1) {
                groups.add(mutableListOf(segment))
            } else {
                if (groups.isEmpty()) groups.add(mutableListOf())
                groups.last().add(segment)
            }
        }
        for ((index, group) in groups.withIndex()) {
            groupFailure(index + 1, group)?.let { return it }
        }
        return null
    }

    private fun groupFailure(number: Int, group: List<Segment>): String? {
        val types = group.map { it.declaration.type }
        val newFormat = group.any { it.declaration.type == 4 } ||
            group.any { segment ->
                segment.points.any {
                    it is CgmRecord.Eis &&
                        (it.text.startsWith("EIS1:") || it.text.startsWith("EIS2:"))
                }
            } ||
            group.any { segment -> segment.summaries.any { it.values.size >= 3 } }

        if (newFormat) {
            if (types != listOf(1, 4, 2)) {
                val detail = when {
                    types.count { it == 1 } > 1 -> "出现多个 EIS1(类型 1)段"
                    !types.contains(4) -> "缺少 EIS2(类型 4)段"
                    !types.contains(2) -> "缺少 CA(类型 2)段"
                    else -> "顺序应为 1→4→2，实际 ${types.joinToString("→")}"
                }
                return "第 $number 个测量组$detail"
            }
            val summaries = group.flatMap { it.summaries }
            if (summaries.size > 1) return "第 $number 个测量组出现多条摘要"
            val summary = summaries.firstOrNull() ?: return null
            if (summary.values.size != 3) {
                return "第 $number 个测量组摘要应为 3 个值（EIS1/EIS2/CA），实际 ${summary.values.size} 个"
            }
            val eis1Time = group.first { it.declaration.type == 1 }.declaration.measuredAt
            val summaryTime = summary.measuredAt
            if (summaryTime != null && summaryTime != eis1Time) {
                return "第 $number 个测量组摘要时间 $summaryTime 与 EIS1 段 $eis1Time 不一致"
            }
            return null
        }

        // 旧格式放行：1、1→2，以及单段 CA（旧固件可只回放其中一段）。
        // 新固件的完整性要求由上面对新格式的判断兜住。
        if (types != listOf(1) && types != listOf(1, 2) && types != listOf(2)) {
            return "第 $number 个测量组旧格式应为 1、1→2 或 2，实际 ${types.joinToString("→")}"
        }
        return null
    }

    private fun typeLabel(type: Int): String = when (type) {
        1 -> "EIS"
        4 -> "EIS2"
        2 -> "CA"
        else -> "类型 $type"
    }

    private fun structureFailure(reason: String): StructureResult =
        StructureResult(false, reason, listOf(ValidationCheck("缓存结构", false, reason)))

    private data class SegmentDeclaration(
        val number: String, val type: Int, val pointCount: Int, val measuredAt: String?
    )

    private data class Segment(
        val declaration: SegmentDeclaration,
        val points: List<CgmRecord>,
        val summaries: List<CgmRecord.Summarize>,
    )
}
