package com.biosensor.migratedev.port.cgm

import com.biosensor.migratedev.decisioncore.cgm.CacheValidators
import com.biosensor.migratedev.decisioncore.cgm.CgmRecord
import com.biosensor.migratedev.decisioncore.cgm.V2GroupDto
import com.biosensor.migratedev.orchestrator.cgm.SequentialCgmParsePipeline
import com.biosensor.migratedev.translation.cgm.summarizeRecords
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 新固件格式：`EIS1:` / `EIS2:` 双通道、LOG 类型 4、三值摘要。
 * 同时验证「三段必须成组」的硬约束和摘要单独成段的入库去重。
 */
class NewFirmwareFormatTest {

    private val patchId = "550e8400-e29b-41d4-a716-446655440000"

    private val eis1Segment = listOf("LOG:1,1,3,2026-10-23 09:24:40") +
        (1..3).map { "EIS1:$it,${50 + it * 10},1,2,3,4" }
    private val eis2Segment = listOf("LOG:2,4,3,2026-10-23 09:25:10") +
        (1..3).map { "EIS2:$it,${50 + it * 10},1,2,3,4" }
    private val caSegment = listOf("LOG:3,2,3,2026-10-23 09:26:00") +
        (1..3).map { "CA:$it,6.4" }
    private val summaryLine = "$patchId:2026-10-23 09:24:40 17061.23 42949672.95 6.405"

    private val newGroup = eis1Segment + eis2Segment + caSegment + summaryLine

    // ── 解析 ──

    @Test
    fun `parser reads both eis channels and log type 4`() = runBlocking {
        val records = parse(newGroup)
        val eis = records.filterIsInstance<CgmRecord.Eis>()
        assertEquals(listOf(1, 1, 1, 2, 2, 2), eis.map { it.channel })
        assertEquals(listOf(1, 4, 2), records.filterIsInstance<CgmRecord.Log>().map { it.type })
        val summary = records.filterIsInstance<CgmRecord.Summarize>().single()
        assertEquals("设备摘要必须带贴片编号", patchId, summary.patchId)
        assertEquals(listOf("17061.23", "42949672.95", "6.405"), summary.values)
    }

    @Test
    fun `archive summary carries the patch uuid prefix`() = runBlocking {
        val uuid = "550e8400-e29b-41d4-a716-446655440000"
        val records = parse(listOf("$uuid:2026-10-23 09:24:40 1.0 2.0 3.0"))
        val summary = records.filterIsInstance<CgmRecord.Summarize>().single()
        assertEquals(uuid, summary.patchId)
        assertEquals(listOf("1.0", "2.0", "3.0"), summary.values)
    }

    // ── 组完整性 ──

    @Test
    fun `complete new group passes`() = runBlocking {
        val result = CacheValidators.validate(parse(newGroup))
        assertTrue(result.reason, result.complete)
        val group = result.groups.single() as V2GroupDto
        assertEquals("17061.23", group.summary.eis1)
        assertEquals("42949672.95", group.summary.eis2)
        assertEquals("6.405", group.summary.ca)
    }

    @Test
    fun `new group without eis2 fails`() = runBlocking {
        val result = CacheValidators.validate(parse(eis1Segment + caSegment + summaryLine))
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("缺少 EIS2"))
    }

    @Test
    fun `new group without ca fails`() = runBlocking {
        val result = CacheValidators.validate(parse(eis1Segment + eis2Segment + summaryLine))
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("缺少 CA"))
    }

    @Test
    fun `new group in wrong order fails`() = runBlocking {
        val result = CacheValidators.validate(parse(eis1Segment + caSegment + eis2Segment + summaryLine))
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("顺序应为 1→4→2"))
    }

    @Test
    fun `eis1 points under a type 4 declaration fail the channel check`() = runBlocking {
        val wrong = (1..3).map { "EIS1:$it,${50 + it * 10},1,2,3,4" }
        val result = CacheValidators.validate(
            parse(eis1Segment + listOf(eis2Segment.first()) + wrong + caSegment + summaryLine)
        )
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("通道错误"))
    }

    @Test
    fun `new group with a two value summary fails`() = runBlocking {
        val result = CacheValidators.validate(
            parse(eis1Segment + eis2Segment + caSegment +
                "$patchId:2026-10-23 09:24:40 17061.23 6.405")
        )
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("3 个值"))
    }

    @Test
    fun `summary time must match the eis1 log time`() = runBlocking {
        val result = CacheValidators.validate(
            parse(eis1Segment + eis2Segment + caSegment +
                "$patchId:2026-10-23 09:25:10 17061.23 42949672.95 6.405")
        )
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("不一致"))
    }

    @Test
    fun `new group without a summary fails`() = runBlocking {
        val result = CacheValidators.validate(parse(eis1Segment + eis2Segment + caSegment))
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("缺少摘要"))
    }

    @Test
    fun `a summarize prefix means the firmware was not upgraded`() = runBlocking {
        val result = CacheValidators.validate(
            parse(eis1Segment + eis2Segment + caSegment +
                "summarize:2026-10-23 09:24:40 17061.23 42949672.95 6.405")
        )
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("固件未升级"))
    }

    // ── 入库存量去重 ──

    @Test
    fun `repeated new group is a duplicate and adds no lines`() = runBlocking {
        val validated = CacheValidators.validate(parse(newGroup))
        val incoming = validated.groups
        val path = "cgm/user-1/AA_01/2026-10-23.txt"

        val first = CgmFileAppend.plan(
            "user-1", "AA:01", path, incoming, emptySet(), 0, 0, appendLeadingNewline = false)
        assertEquals(1, first.result.addedGroups)
        assertEquals(9, first.result.addedPoints)
        assertEquals(1, first.result.addedSummaries)

        val seen = validated.groups.mapTo(mutableSetOf()) {
            CgmFileAppend.keyOf("user-1", "AA:01", it)
        }
        val repeated = CgmFileAppend.plan(
            "user-1", "AA:01", path, incoming, seen,
            existingPoints = first.result.totalPoints,
            existingGroups = first.result.groupCount,
            appendLeadingNewline = false,
        )
        assertEquals("", repeated.text)
        assertEquals(0, repeated.result.addedPoints)
        assertEquals(0, repeated.result.addedSummaries)
        assertEquals(9, repeated.result.duplicatePoints)
        assertEquals(1, repeated.result.duplicateSummaries)
        assertEquals(1, repeated.result.duplicateGroups)
    }

    @Test
    fun `changed summary for the same group is still a duplicate`() = runBlocking {
        val validated = CacheValidators.validate(parse(newGroup))
        val seen = validated.groups.mapTo(mutableSetOf()) {
            CgmFileAppend.keyOf("user-1", "AA:01", it)
        }
        val plan = CgmFileAppend.plan(
            "user-1", "AA:01", "cgm/user-1/AA_01/2026-10-23.txt",
            validated.groups, seen,
            existingPoints = 9, existingGroups = 1, appendLeadingNewline = false,
        )
        assertEquals("组键只认贴片编号与测量时间，摘要值变了还是同一组", "", plan.text)
        assertEquals(0, plan.result.addedPoints)
        assertEquals(1, plan.result.duplicateGroups)
        assertEquals(1, plan.result.duplicateSummaries)
    }

    // ── 看板计数 ──

    @Test
    fun `board summary counts channels measurements and last summary`() = runBlocking {
        val summary = summarizeRecords(parse(newGroup))
        assertEquals(3, summary.eis1Points)
        assertEquals(3, summary.eis2Points)
        assertEquals(6, summary.eisPoints)
        assertEquals(3, summary.caPoints)
        assertEquals(1, summary.measurements)
        assertEquals(1, summary.summaries)
        assertEquals("2026-10-23 09:24:40", summary.lastSummaryAt)
        assertEquals("17061.23", summary.lastSummaryEis1)
        assertEquals("42949672.95", summary.lastSummaryEis2)
        assertEquals("6.405", summary.lastSummaryCa)
        assertEquals("2026-10-23 09:24:40", summary.firstTime)
        assertEquals("2026-10-23 09:26:00", summary.lastTime)
        assertTrue(summary.version2)
    }

    /** 回放边界由调用方补，校验器只关心 START..END 内的内容。 */
    private fun parse(lines: List<String>): List<CgmRecord> = runBlocking {
        SequentialCgmParsePipeline().parse(
            (listOf("Start Playback") + lines + "Playback all done")
                .joinToString("\n", postfix = "\n").toByteArray(Charsets.ISO_8859_1)
        )
    }
}
