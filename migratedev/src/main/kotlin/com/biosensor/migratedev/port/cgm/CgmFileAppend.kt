package com.biosensor.migratedev.port.cgm

import com.biosensor.migratedev.decisioncore.cgm.CgmFileAppendResult
import com.biosensor.migratedev.decisioncore.cgm.CgmRecord

/**
 * 入库校验:追加写之前,把本次记录和文件里已有的比一遍,整段重复的丢掉。
 * 例:文件已有 LOG A;本次收到 A、B。跳过整段 A,只追加完整的 B。
 */
internal object CgmFileAppend {
    data class Plan(val text: String, val result: CgmFileAppendResult)

    /**
     * @param existing 文件里已有的记录(已解析,不是原始文本)
     * @param records 本次待写入的记录
     * @param appendLeadingNewline 文件非空且结尾没有换行时为 true——先补一个换行再接新段
     */
    fun plan(
        path: String,
        existing: List<CgmRecord>,
        records: List<CgmRecord>,
        appendLeadingNewline: Boolean,
    ): Plan {
        val existingSegments = segments(existing)
        val seen = existingSegments.mapTo(mutableSetOf()) { it.lines }
        val added = mutableListOf<Segment>()
        val duplicates = mutableListOf<Segment>()
        for (segment in segments(records)) {
            if (seen.add(segment.lines)) added += segment else duplicates += segment
        }
        val newLines = added.flatMap { it.lines }
        val text = if (newLines.isEmpty()) "" else buildString {
            if (appendLeadingNewline) append('\n')
            newLines.forEach { appendLine(it) }
        }
        return Plan(text, CgmFileAppendResult(
            path = path,
            addedSegments = added.count { it.kind == SegmentKind.LOG },
            duplicateSegments = duplicates.count { it.kind == SegmentKind.LOG },
            addedPoints = added.sumOf { it.pointCount },
            duplicatePoints = duplicates.sumOf { it.pointCount },
            totalPoints = existingSegments.sumOf { it.pointCount } + added.sumOf { it.pointCount },
            addedSummaries = added.count { it.kind == SegmentKind.SUMMARY },
            duplicateSummaries = duplicates.count { it.kind == SegmentKind.SUMMARY },
        ))
    }

    /**
     * 分段:一个 LOG 声明带它后面的数据点;摘要单独成段。
     *
     * 摘要单独成段是为了重复读时的比对:整组重放时 LOG 段与数据点逐行相同,可以整段跳过;
     * 若把摘要挂在 CA 段尾,摘要值一旦不同,整段 CA 都会被当成新数据重复写入。
     * 边界标记不是数据,不参与分段。
     */
    private fun segments(records: List<CgmRecord>): List<Segment> {
        val result = mutableListOf<Segment>()
        var current: MutableList<CgmRecord>? = null
        for (record in records) {
            when (record) {
                is CgmRecord.Marker -> Unit
                is CgmRecord.Log -> {
                    current = mutableListOf(record)
                    result += Segment(current)
                }
                is CgmRecord.Summarize -> {
                    result += Segment(mutableListOf(record))
                    current = null
                }
                else -> {
                    if (current == null) {
                        current = mutableListOf()
                        result += Segment(current)
                    }
                    current += record
                }
            }
        }
        return result
    }

    private enum class SegmentKind { LOG, SUMMARY, OTHER }

    /** `records` 在分段过程中还会增长，所以派生值用 getter 现算。 */
    private class Segment(val records: List<CgmRecord>) {
        val lines: List<String> get() = records.map { it.text }
        val kind: SegmentKind
            get() = when (records.firstOrNull()) {
                is CgmRecord.Log -> SegmentKind.LOG
                is CgmRecord.Summarize -> SegmentKind.SUMMARY
                else -> SegmentKind.OTHER
            }
        val pointCount: Int get() = records.count { it is CgmRecord.Eis || it is CgmRecord.Ca }
    }
}
