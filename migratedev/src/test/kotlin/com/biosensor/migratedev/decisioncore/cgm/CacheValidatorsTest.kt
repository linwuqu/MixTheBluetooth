package com.biosensor.migratedev.decisioncore.cgm

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.biosensor.migratedev.orchestrator.cgm.SequentialCgmParsePipeline

class CacheValidatorsTest {

    private val patchId = "550e8400-e29b-41d4-a716-446655440000"

    // ── ① 边界规整 ──

    @Test
    fun `trimmer keeps first START to first END and drops surrounding stray`() {
        val stray = CgmRecord.Eis(2, 70, "-809339.11", "-329705.55", "873919.65", "-157.84",
            "EIS1:2,70,-809339.11,-329705.55,873919.65,-157.84")
        val start = CgmRecord.Marker(MarkerKind.START, "Start Playback")
        val eis1 = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS1:1,60,a,b,c,d")
        val end = CgmRecord.Marker(MarkerKind.END, "Playback all done")
        val secondStart = CgmRecord.Marker(MarkerKind.START, "Start Playback")
        val secondEnd = CgmRecord.Marker(MarkerKind.END, "Playback all done")
        val interPushStray = CgmRecord.Eis(1, 60, "x", "y", "z", "w", "EIS1:1,60,x,y,z,w")  // 推间杂散

        val trimmed = CacheBoundaryTrimmer.trim(
            listOf(stray, start, eis1, end, secondStart, secondEnd, interPushStray)
        )
        // 校验输入 = 首份推送(首个 START..首个 END);后续推送与推间杂散在 Completed 后被幂等忽略
        assertEquals(listOf(start, eis1, end), trimmed)
    }

    @Test
    fun `trimmer returns empty when markers missing or unordered`() {
        val start = CgmRecord.Marker(MarkerKind.START, "Start Playback")
        val eis1 = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS1:1,60,a,b,c,d")
        val end = CgmRecord.Marker(MarkerKind.END, "Playback all done")

        assertEquals(emptyList<CgmRecord>(), CacheBoundaryTrimmer.trim(listOf(eis1, end)))
        assertEquals(emptyList<CgmRecord>(), CacheBoundaryTrimmer.trim(listOf(start, eis1)))
        // END 在 START 前:无有效区间
        assertEquals(emptyList<CgmRecord>(), CacheBoundaryTrimmer.trim(listOf(end, eis1, start)))
        assertEquals(emptyList<CgmRecord>(), CacheBoundaryTrimmer.trim(emptyList()))
    }

    @Test
    fun `trimmer keeps first occurrence in repeated pushes as state machine does`() {
        // 状态机首个 END 即触发校验:trim 输出 = 首份推送(重复推送会被 Completed 后的幂等忽略)
        val start = CgmRecord.Marker(MarkerKind.START, "Start Playback")
        val eis1 = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS1:1,60,a,b,c,d")
        val end = CgmRecord.Marker(MarkerKind.END, "Playback all done")
        val records = listOf(start, eis1, end) + listOf(start, eis1, end)   // 两遍完整推送

        assertEquals(listOf(start, eis1, end), CacheBoundaryTrimmer.trim(records))
    }

    // ── ③ 去重 ──

    @Test
    fun `deduper drops adjacent duplicates and markers`() {
        val eis = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS1:1,60,a,b,c,d")
        val eisDup = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS1:1,60,a,b,c,d")  // 相邻重发(字节块重发)
        val start = CgmRecord.Marker(MarkerKind.START, "Start Playback")
        val end = CgmRecord.Marker(MarkerKind.END, "Playback all done")

        val deduped = CacheRecordDeduper.dedupe(listOf(start, eis, eisDup, end))
        assertEquals(listOf(eis), deduped)   // marker 剔除,相邻重复收拢为一条
    }

    @Test
    fun `deduper drops non-adjacent duplicates inside the same segment`() {
        val log = log("LOG:1,1,3,2026-06-23 14:31:27")
        val eisA = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS1:1,60,a,b,c,d")
        val eisB = CgmRecord.Eis(2, 70, "m", "n", "o", "p", "EIS1:2,70,m,n,o,p")

        val deduped = CacheRecordDeduper.dedupe(listOf(log, eisA, eisB, eisA))
        assertEquals(listOf(log, eisA, eisB), deduped)
    }

    @Test
    fun `deduper keeps identical text across segments`() {
        // 实测特征:不同快照段中某点的值可能恰巧相同(EIS:18 同时出现在 LOG:1 与 LOG:3 段)
        // 不同段是合法数据,不能被去重误删
        val eisA = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS1:1,60,a,b,c,d")
        val shared = CgmRecord.Eis(2, 70, "x", "y", "z", "w", "EIS1:2,70,x,y,z,w")
        val eisB = CgmRecord.Eis(3, 80, "m", "n", "o", "p", "EIS1:3,80,m,n,o,p")

        val deduped = CacheRecordDeduper.dedupe(listOf(
            log("LOG:1,1,2,2026-06-23 14:31:27"), eisA, shared,
            log("LOG:3,1,1,2026-06-23 14:36:13"), shared, eisB,
        ))
        assertEquals(
            listOf(
                log("LOG:1,1,2,2026-06-23 14:31:27"), eisA, shared,
                log("LOG:3,1,1,2026-06-23 14:36:13"), shared, eisB,
            ),
            deduped
        )
    }

    @Test
    fun `deduper treats a repeated LOG header as the same segment retransmission`() {
        val log = log("LOG:1,1,2,2026-06-23 14:31:27")
        val eisA = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS1:1,60,a,b,c,d")
        val eisB = CgmRecord.Eis(2, 70, "m", "n", "o", "p", "EIS1:2,70,m,n,o,p")

        // 整块重发:段头相同 → 段内集合不重置,重复行全部收拢
        val deduped = CacheRecordDeduper.dedupe(listOf(log, eisA, eisB, log, eisA, eisB))
        assertEquals(listOf(log, eisA, eisB), deduped)
    }

    // ── ④ 结构校验 ──

    @Test
    fun `structure validator accepts EIS1 EIS2 and CA segments with declared counts`() {
        val records = buildString {
            appendLine("LOG:1,1,95,$eis1Time")
            for (i in 1..95) appendLine("EIS1:$i,${60 + (i - 1) * 10},-1.0,2.0,3.0,4.0")
            appendLine("LOG:2,4,95,$eis2Time")
            for (i in 1..95) appendLine("EIS2:$i,${60 + (i - 1) * 10},-1.0,2.0,3.0,4.0")
            appendLine("LOG:3,2,266,$caTime")
            for (i in 1..266) appendLine("CA:$i,15.5")
            appendLine(summaryLine())
        }
        val parsed = parseLines(buildString {
            appendLine("Start Playback")
            append(records)
            appendLine("Playback all done")
        })

        val result = CgmGroups.parse(parsed)
        assertTrue(
            "结构应通过,实际: ${(result as? GroupParseResult.Failed)?.reason}",
            result is GroupParseResult.Ok)
    }

    @Test
    fun `structure validator rejects CA segment with wrong point count`() {
        val records = buildString {
            appendLine("LOG:1,1,1,$eis1Time")
            appendLine("EIS1:1,60,-1.0,2.0,3.0,4.0")
            appendLine("LOG:2,4,1,$eis2Time")
            appendLine("EIS2:1,60,-1.0,2.0,3.0,4.0")
            appendLine("LOG:3,2,266,$caTime")
            for (i in 1..200) appendLine("CA:$i,15.5")   // 声明 266,实际 200
            appendLine(summaryLine())
        }
        val parsed = parseLines(buildString {
            appendLine("Start Playback")
            append(records)
            appendLine("Playback all done")
        })

        val result = CgmGroups.parse(parsed)
        assertTrue(result is GroupParseResult.Failed)
        assertNotNull((result as GroupParseResult.Failed).reason)
    }

    @Test
    fun `95 EIS1 points pass only with seq 1 through 95 in order`() {
        val result = validatePlayback(eisSegment(95, (1..95).toList()))
        assertTrue(result.reason, result.complete)
        val channel1 = result.records.filterIsInstance<CgmRecord.Eis>().filter { it.channel == 1 }
        assertEquals(95, channel1.size)
        assertEquals(95, channel1.last().seq)
    }

    @Test
    fun `EIS1 declaration 95 rejects missing last point`() {
        val result = validatePlayback(eisSegment(95, (1..94).toList()))
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("声明 95 点，实际 94 点"))
    }

    @Test
    fun `last seq 95 alone cannot prove the segment complete`() {
        val result = validatePlayback(eisSegment(95, (1..95).filter { it != 48 }))
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("实际 94 点"))
    }

    @Test
    fun `95 EIS1 rows ending at 95 still reject a middle gap`() {
        val sequences = (1..95).map { if (it == 48) 49 else it }
        val result = validatePlayback(eisSegment(95, sequences))
        assertFalse(result.complete)
        assertEquals("LOG:1 EIS1 段第 48 点 seq 应为 48，实际 49", result.reason)
    }

    @Test
    fun `95 EIS1 rows reject a wrong first or last seq and wrong order`() {
        val cases = listOf(
            (1..95).map { if (it == 1) 0 else it },
            (1..95).map { if (it == 95) 94 else it },
            (1..95).map { when (it) { 48 -> 49; 49 -> 48; else -> it } }
        )
        for (sequences in cases) {
            val result = validatePlayback(eisSegment(95, sequences))
            assertFalse(result.complete)
            assertTrue(result.reason, result.reason.orEmpty().contains("seq"))
        }
    }

    @Test
    fun `EIS1 declaration 95 rejects an extra point`() {
        val result = validatePlayback(eisSegment(95, (1..96).toList()))
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("实际 96 点"))
    }

    @Test
    fun `identical adjacent retransmission does not inflate declared count`() {
        val lines = eisSegment(95, (1..95).toList()).toMutableList()
        lines.add(49, lines[48])
        val result = validatePlayback(lines)
        assertTrue(result.reason, result.complete)
        assertEquals(95, result.records.filterIsInstance<CgmRecord.Eis>().count { it.channel == 1 })
    }

    @Test
    fun `same seq with different content is not removed as retransmission`() {
        val lines = eisSegment(95, (1..95).toList()).toMutableList()
        lines.add(49, lines[48].replace("-1.0", "-2.0"))
        val result = validatePlayback(lines)
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("实际 96 点"))
    }

    @Test
    fun `a new LOG cannot hide the previous segment missing point`() {
        val result = validatePlayback(eisSegment(95, (1..94).toList()))
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().startsWith("LOG:1 EIS1 段"))
    }

    @Test
    fun `CA also checks declared count and consecutive seq`() {
        fun group(ca: List<String>, declared: Int = ca.size): List<String> = listOf(
            "LOG:1,1,1,$eis1Time", "EIS1:1,60,-1.0,2.0,3.0,4.0",
            "LOG:2,4,1,$eis2Time", "EIS2:1,60,-1.0,2.0,3.0,4.0",
            "LOG:3,2,$declared,$caTime",
        ) + ca + summaryLine()

        assertFalse(validatePlayback(
            group(listOf("CA:1,10", "CA:2,20"), declared = 3)
        ).complete)
        assertFalse(validatePlayback(
            group(listOf("CA:1,10", "CA:3,20", "CA:3,30"))
        ).complete)
        assertTrue(validatePlayback(
            group(listOf("CA:1,10", "CA:2,20", "CA:3,30"))
        ).complete)
    }

    @Test
    fun `a CA only group is rejected`() {
        val result = validatePlayback(listOf(
            "LOG:1,2,1,$caTime", "CA:1,10"
        ) + summaryLine())
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("缺少 EIS"))
    }

    @Test
    fun `summary is retained but does not count as a data point`() {
        val result = validatePlayback(eisSegment(95, (1..95).toList()))
        assertTrue(result.reason, result.complete)
        assertEquals(95, result.records.filterIsInstance<CgmRecord.Eis>().count { it.channel == 1 })
        assertTrue(result.records.last() is CgmRecord.Summarize)
    }

    @Test
    fun `a summarize prefix is rejected as firmware not upgraded`() {
        val result = validatePlayback(
            eisSegment(95, (1..95).toList(), summary = "summarize:$eis1Time 15.16 11505196.18 6.4")
        )
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("固件未升级"))
    }

    @Test
    fun `a group without a summary is rejected`() {
        val result = validatePlayback(eisSegment(95, (1..95).toList(), summary = null))
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("缺少摘要"))
    }

    @Test
    fun `version one two value summary is rejected`() {
        val result = validatePlayback(
            eisSegment(1, listOf(1), summary = "$patchId:$eis1Time 15.16 11505196.18")
        )
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("3 个值"))
    }

    @Test
    fun `summary time must match the EIS1 segment`() {
        val result = validatePlayback(
            eisSegment(1, listOf(1), summary = summaryLine(eis2Time))
        )
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("不一致"))
    }

    @Test
    fun `a one value summary is rejected`() {
        val result = validatePlayback(
            eisSegment(1, listOf(1), summary = "$patchId:$eis1Time 1")
        )
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("3 个值"))
    }

    @Test
    fun `validated groups carry the lowercase patch id and time`() {
        val upper = "550E8400-E29B-41D4-A716-446655440000"
        val result = validatePlayback(
            eisSegment(1, listOf(1), summary = "$upper:$eis1Time 1 2 3")
        )
        assertTrue(result.reason, result.complete)
        val group = result.groups.single()
        assertEquals(patchId, group.patchId)
        assertEquals(eis1Time, group.measuredAt)
        assertEquals("1", group.summary.eis1)
        assertEquals("2", group.summary.eis2)
        assertEquals("3", group.summary.ca)
    }

    @Test
    fun `EIS timestamp rule and segment type are still checked`() {
        val badTs = eisSegment(1, listOf(1)).map { it.replace("EIS1:1,60,", "EIS1:1,70,") }
        assertTrue(validatePlayback(badTs).reason!!.contains("ts"))
        assertTrue(validatePlayback(listOf(
            "LOG:1,1,1,2026-06-23 14:31:27", "CA:1,10"
        )).reason!!.contains("类型"))
    }

    @Test
    fun `malformed or oversized LOG declaration returns failure`() {
        for (log in listOf("LOG:bad", "LOG:1,1,99999999999999999,2026-06-23 14:31:27", "LOG:1,3,1,time")) {
            assertFalse(validatePlayback(listOf(log)).complete)
        }
    }

    @Test
    fun `structure validator rejects data before any LOG declaration`() {
        val parsed = parseLines(buildString {
            appendLine("Start Playback")
            appendLine("EIS1:1,60,-1.0,2.0,3.0,4.0")
            appendLine("Playback all done")
        })
        val result = CgmGroups.parse(parsed)
        assertTrue(result is GroupParseResult.Failed)
    }

    // ── ⑤ 链式校验(全流程) ──

    @Test
    fun `validate rejects when no markers present`() {
        val eis1 = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS1:1,60,a,b,c,d")
        val conclusion = CacheValidators.validate(listOf(eis1))
        assertFalse(conclusion.complete)
        assertTrue(conclusion.reason!!.contains("边界"))
    }

    @Test
    fun `validate accepts empty playback after stray-first payload`() {
        // 模拟实测样本:首个 START 前的杂散行会先被规整剔除,规整后只剩 marker。
        // 空回放 = 缓存已消费后的合法状态(实测 2026-08-07 第二轮:Start Playback + Playback all done,零数据),
        // 判完成不判失败——否则空缓存读会触发 3 次无意义重传
        val stray = CgmRecord.Eis(2, 70, "-809339.11", "-329705.55", "873919.65", "-157.84",
            "EIS1:2,70,-809339.11,-329705.55,873919.65,-157.84")
        val start = CgmRecord.Marker(MarkerKind.START, "Start Playback")
        val end = CgmRecord.Marker(MarkerKind.END, "Playback all done")

        val conclusion = CacheValidators.validate(listOf(stray, start, end))
        assertTrue(conclusion.complete)
        assertTrue(conclusion.records.isEmpty())
    }

    // ── ⑥ 真实样本集成(与解析管道对接) ──

    @Test
    fun `version one samples are rejected by the version two app`() = runBlocking {
        for (sample in samples) {
            val bytes = File(sample).readBytes()
            val pipeline = SequentialCgmParsePipeline()
            val records = mutableListOf<CgmRecord>()
            var offset = 0
            while (offset < bytes.size) {
                val chunk = bytes.copyOfRange(offset, minOf(offset + 100, bytes.size))
                records += pipeline.parse(chunk)
                offset += 100
            }

            val conclusion = CacheValidators.validate(records)
            assertFalse("旧格式样本 ${File(sample).name} 应被拒绝", conclusion.complete)
            assertTrue(
                "应提示无法识别,实际: ${conclusion.reason}",
                conclusion.reason.orEmpty().contains("无法识别")
            )
        }
    }

    @Test
    fun `trim captures the first push and dedupe keeps the segment skeleton`() = runBlocking {
        val push = (listOf("Start Playback") + eisSegment(3, listOf(1, 2, 3)) +
            "Playback all done").joinToString("\n", postfix = "\n")
        val records = parseLines(push + push)

        val bounded = CacheBoundaryTrimmer.trim(records)
        val dataRows = bounded.count { it is CgmRecord.Eis || it is CgmRecord.Ca }
        assertEquals("trim 应只含首份推送的完整缓存", 3 + 1 + 1, dataRows)

        val deduped = CacheRecordDeduper.dedupe(bounded)
        assertEquals("首份推送内无重复快照,去重后点数不变", dataRows,
            deduped.count { it is CgmRecord.Eis || it is CgmRecord.Ca })
    }

    // ── 工具 ──

    private val eis1Time = "2026-06-23 14:31:27"
    private val eis2Time = "2026-06-23 14:31:37"
    private val caTime = "2026-06-23 14:32:02"

    private val samples = listOf(
        "../docs/02-支持信息/数据样例/2026-07-15CGM_Cache_data.txt",
        "../docs/02-支持信息/数据样例/2026-07-20CGM_Cache_data.txt",
        "../docs/02-支持信息/数据样例/2026-07-21CGM_Cache_data.txt"
    )

    private fun summaryLine(time: String = eis1Time): String =
        "$patchId:$time 15.16 11505196.18 6.4"

    private fun eisSegment(
        count: Int,
        sequences: List<Int>,
        ca: List<String> = listOf("10"),
        summary: String? = summaryLine(),
    ): List<String> = buildList {
        add("LOG:1,1,$count,$eis1Time")
        sequences.mapIndexed { index, seq ->
            add("EIS1:$seq,${60 + index * 10},-1.0,2.0,3.0,4.0")
        }
        add("LOG:2,4,1,$eis2Time")
        add("EIS2:1,60,-1.0,2.0,3.0,4.0")
        add("LOG:3,2,${ca.size},$caTime")
        ca.forEachIndexed { index, value -> add("CA:${index + 1},$value") }
        if (summary != null) add(summary)
    }

    private fun validatePlayback(lines: List<String>): ValidationConclusion =
        CacheValidators.validate(parseLines(
            (listOf("Start Playback") + lines + "Playback all done").joinToString("\n", postfix = "\n")
        ))

    private fun parseLines(text: String): List<CgmRecord> = runBlocking {
        val pipeline = SequentialCgmParsePipeline()
        pipeline.parse(text.toByteArray(Charsets.ISO_8859_1))
    }

    private fun log(text: String): CgmRecord.Log {
        val parts = text.removePrefix("LOG:").split(",", limit = 4)
        return CgmRecord.Log(
            round = parts[0].toInt(),
            type = parts[1].toInt(),
            pointCount = parts[2].toInt(),
            measuredAt = parts[3],
            text = text,
        )
    }
}
