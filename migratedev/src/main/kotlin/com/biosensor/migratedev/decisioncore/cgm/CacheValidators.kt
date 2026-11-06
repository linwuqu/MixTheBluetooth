package com.biosensor.migratedev.decisioncore.cgm

object CacheValidators {
    fun validate(records: List<CgmRecord>): ValidationConclusion {
        val playback = CacheBoundaryTrimmer.trim(records)
        if (playback.isEmpty()) {
            val reason = "缺少 Start Playback / Playback all done 边界"
            return ValidationConclusion(
                false, reason, checks = listOf(ValidationCheck("回放边界", false, reason)))
        }
        val data = CacheRecordDeduper.dedupe(playback)
        val duplicateCount = playback.count { it !is CgmRecord.Marker } - data.size
        val structure = CgmGroups.parse(data)
        val checks = listOf(
            ValidationCheck(
                "回放边界", true,
                "START 和 END 齐全，边界外忽略 ${records.size - playback.size} 条记录"),
            ValidationCheck("接收重发", true, "合并 $duplicateCount 条段内重复记录"),
        ) + when (structure) {
            is GroupParseResult.Ok -> listOf(
                ValidationCheck("缓存结构", true, structureDetail(data, structure.groups.size)))
            is GroupParseResult.Failed -> listOf(
                ValidationCheck("缓存结构", false, structure.reason))
        }
        return ValidationConclusion(
            complete = structure is GroupParseResult.Ok,
            reason = (structure as? GroupParseResult.Failed)?.reason,
            records = if (structure is GroupParseResult.Ok) data else emptyList(),
            checks = checks,
            groups = (structure as? GroupParseResult.Ok)?.groups.orEmpty(),
        )
    }

    private fun structureDetail(records: List<CgmRecord>, groups: Int): String {
        val segments = records.count { it is CgmRecord.Log }
        val points = records.count { it is CgmRecord.Eis || it is CgmRecord.Ca }
        return if (segments == 0) "空缓存，0 个数据点" else "$segments 段 · $points 点 · $groups 组"
    }
}

data class ValidationCheck(val name: String, val passed: Boolean, val detail: String)

data class ValidationConclusion(
    val complete: Boolean,
    val reason: String? = null,
    val records: List<CgmRecord> = emptyList(),
    val checks: List<ValidationCheck> = emptyList(),
    val groups: List<GroupDto> = emptyList(),
)

object CacheBoundaryTrimmer {
    fun trim(records: List<CgmRecord>): List<CgmRecord> {
        val start = records.indexOfFirst { it.isMarker(MarkerKind.START) }
        if (start < 0) return emptyList()
        val end = (start until records.size)
            .firstOrNull { records[it].isMarker(MarkerKind.END) }
            ?: return emptyList()
        return records.subList(start, end + 1)
    }

    private fun CgmRecord.isMarker(kind: MarkerKind): Boolean =
        this is CgmRecord.Marker && this.kind == kind
}

object CacheRecordDeduper {
    fun dedupe(records: List<CgmRecord>): List<CgmRecord> {
        val result = mutableListOf<CgmRecord>()
        var seen = mutableSetOf<String>()
        var currentHeader: String? = null
        for (record in records) {
            if (record is CgmRecord.Marker) continue
            if (record is CgmRecord.Log) {
                if (record.text != currentHeader) {
                    currentHeader = record.text
                    seen = mutableSetOf()
                }
                if (seen.add(record.text)) result += record
                continue
            }
            if (seen.add(record.text)) result += record
        }
        return result
    }
}
