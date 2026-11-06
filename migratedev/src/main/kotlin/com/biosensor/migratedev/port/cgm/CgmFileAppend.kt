package com.biosensor.migratedev.port.cgm

import com.biosensor.migratedev.decisioncore.cgm.CgmFileAppendResult
import com.biosensor.migratedev.decisioncore.cgm.CgmGroups
import com.biosensor.migratedev.decisioncore.cgm.CgmRecord
import com.biosensor.migratedev.decisioncore.cgm.CgmRecordParser
import com.biosensor.migratedev.decisioncore.cgm.GroupDto
import com.biosensor.migratedev.decisioncore.cgm.GroupParseResult

internal data class GroupKey(
    val userId: String,
    val deviceId: String,
    val patchId: String,
    val measuredAt: String,
)

internal data class CgmStoredFile(
    val path: String,
    val groups: List<GroupDto>,
    val keptText: String,
    val truncated: Boolean,
) {
    val points: Int get() = groups.sumOf { it.pointCount }
}

internal object CgmFileAppend {
    data class Plan(val text: String, val result: CgmFileAppendResult)

    fun keyOf(userId: String, deviceId: String, dto: GroupDto): GroupKey =
        GroupKey(userId, deviceId, dto.patchId, dto.measuredAt)

    fun scan(path: String, content: String): CgmStoredFile {
        if (content.isBlank()) {
            return CgmStoredFile(path, emptyList(), "", truncated = content.isNotEmpty())
        }
        val lines = content.lines()
        val parsed = mutableListOf<Pair<Int, CgmRecord>>()
        var badLine: Int? = null
        for ((index, line) in lines.withIndex()) {
            if (line.isBlank()) continue
            val record = CgmRecordParser.parse(line)
            if (record == null || record is CgmRecord.Invalid) {
                badLine = index
                break
            }
            parsed += index to record
        }

        val groups = mutableListOf<MutableList<Pair<Int, CgmRecord>>>()
        for (item in parsed) {
            when (val record = item.second) {
                is CgmRecord.Marker -> return corrupt(
                    path, "第 ${item.first + 1} 行不应出现回放边界: ${record.text}")
                is CgmRecord.Log ->
                    if (record.type == 1) {
                        groups += mutableListOf(item)
                    } else {
                        if (groups.isEmpty()) return leadingFailure(path, item)
                        groups.last() += item
                    }
                else -> {
                    if (groups.isEmpty()) return leadingFailure(path, item)
                    groups.last() += item
                }
            }
        }

        if (badLine != null) {
            val laterType1 = lines.drop(badLine + 1).any {
                (CgmRecordParser.parse(it) as? CgmRecord.Log)?.type == 1
            }
            val lastGroupStart = groups.lastOrNull()?.firstOrNull()?.first ?: -1
            if (laterType1 || lastGroupStart < 0 || badLine < lastGroupStart) {
                return corrupt(path, "第 ${badLine + 1} 行无法识别: ${lines[badLine]}")
            }
            groups.removeAt(groups.lastIndex)
        }

        val stored = mutableListOf<GroupDto>()
        for ((index, group) in groups.withIndex()) {
            val parsed = CgmGroups.parse(group.map { it.second })
            if (parsed is GroupParseResult.Failed) {
                if (index == groups.lastIndex) break
                return corrupt(
                    path,
                    "第 ${group.first().first + 1} 行起的组损坏: ${parsed.reason}",
                )
            }
            stored += (parsed as GroupParseResult.Ok).groups.singleOrNull()
                ?: return corrupt(path, "第 ${group.first().first + 1} 行起的组缺少贴片编号")
        }

        val keptText = buildString {
            stored.forEach { group -> group.lines.forEach { appendLine(it) } }
        }
        return CgmStoredFile(path, stored, keptText, truncated = keptText != content)
    }

    fun plan(
        userId: String,
        deviceId: String,
        path: String,
        incoming: List<GroupDto>,
        seen: Set<GroupKey>,
        existingPoints: Int,
        existingGroups: Int,
        appendLeadingNewline: Boolean,
    ): Plan {
        val known = HashSet(seen)
        val (added, duplicates) = incoming.partition {
            known.add(keyOf(userId, deviceId, it))
        }
        val newLines = added.flatMap { it.lines }
        val text = if (newLines.isEmpty()) "" else buildString {
            if (appendLeadingNewline) append('\n')
            newLines.forEach { appendLine(it) }
        }
        return Plan(text, CgmFileAppendResult(
            path = path,
            addedSegments = added.sumOf { it.segmentCount() },
            duplicateSegments = duplicates.sumOf { it.segmentCount() },
            addedPoints = added.sumOf { it.pointCount },
            duplicatePoints = duplicates.sumOf { it.pointCount },
            totalPoints = existingPoints + added.sumOf { it.pointCount },
            addedSummaries = added.size,
            duplicateSummaries = duplicates.size,
            addedGroups = added.size,
            duplicateGroups = duplicates.size,
            groupCount = existingGroups + added.size,
        ))
    }

    private fun GroupDto.segmentCount(): Int = lines.count { it.startsWith("LOG:") }

    private fun leadingFailure(path: String, item: Pair<Int, CgmRecord>): Nothing =
        corrupt(path, "第 ${item.first + 1} 行前缺少 EIS 段: ${item.second.text}")

    private fun corrupt(path: String, reason: String): Nothing =
        throw IllegalStateException("$path 损坏: $reason")
}
