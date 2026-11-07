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
            "EIS:2,70,-809339.11,-329705.55,873919.65,-157.84")
        val start = CgmRecord.Marker(MarkerKind.START, "Start Playback")
        val eis1 = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS:1,60,a,b,c,d")
        val end = CgmRecord.Marker(MarkerKind.END, "Playback all done")
        val secondStart = CgmRecord.Marker(MarkerKind.START, "Start Playback")
        val secondEnd = CgmRecord.Marker(MarkerKind.END, "Playback all done")
        val interPushStray = CgmRecord.Eis(1, 60, "x", "y", "z", "w", "EIS:1,60,x,y,z,w")  // 推间杂散

        val trimmed = CacheBoundaryTrimmer.trim(
            listOf(stray, start, eis1, end, secondStart, secondEnd, interPushStray)
        )
        // 校验输入 = 首份推送(首个 START..首个 END);后续推送与推间杂散在 Completed 后被幂等忽略
        assertEquals(listOf(start, eis1, end), trimmed)
    }

    @Test
    fun `trimmer returns empty when markers missing or unordered`() {
        val start = CgmRecord.Marker(MarkerKind.START, "Start Playback")
        val eis1 = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS:1,60,a,b,c,d")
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
        val eis1 = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS:1,60,a,b,c,d")
        val end = CgmRecord.Marker(MarkerKind.END, "Playback all done")
        val records = listOf(start, eis1, end) + listOf(start, eis1, end)   // 两遍完整推送

        assertEquals(listOf(start, eis1, end), CacheBoundaryTrimmer.trim(records))
    }

    // ── ③ 去重 ──

    @Test
    fun `deduper drops adjacent duplicates and markers`() {
        val eis = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS:1,60,a,b,c,d")
        val eisDup = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS:1,60,a,b,c,d")  // 相邻重发(字节块重发)
        val start = CgmRecord.Marker(MarkerKind.START, "Start Playback")
        val end = CgmRecord.Marker(MarkerKind.END, "Playback all done")

        val deduped = CacheRecordDeduper.dedupe(listOf(start, eis, eisDup, end))
        assertEquals(listOf(eis), deduped)   // marker 剔除,相邻重复收拢为一条
    }

    @Test
    fun `deduper drops non-adjacent duplicates inside the same segment`() {
        val log = log("LOG:1,1,3,2026-06-23 14:31:27")
        val eisA = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS:1,60,a,b,c,d")
        val eisB = CgmRecord.Eis(2, 70, "m", "n", "o", "p", "EIS:2,70,m,n,o,p")

        val deduped = CacheRecordDeduper.dedupe(listOf(log, eisA, eisB, eisA))
        assertEquals(listOf(log, eisA, eisB), deduped)
    }

    @Test
    fun `deduper keeps identical text across segments`() {
        // 实测特征:不同快照段中某点的值可能恰巧相同(EIS:18 同时出现在 LOG:1 与 LOG:3 段)
        // 不同段是合法数据,不能被去重误删
        val eisA = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS:1,60,a,b,c,d")
        val shared = CgmRecord.Eis(2, 70, "x", "y", "z", "w", "EIS:2,70,x,y,z,w")
        val eisB = CgmRecord.Eis(3, 80, "m", "n", "o", "p", "EIS:3,80,m,n,o,p")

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
        val eisA = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS:1,60,a,b,c,d")
        val eisB = CgmRecord.Eis(2, 70, "m", "n", "o", "p", "EIS:2,70,m,n,o,p")

        // 整块重发:段头相同 → 段内集合不重置,重复行全部收拢
        val deduped = CacheRecordDeduper.dedupe(listOf(log, eisA, eisB, log, eisA, eisB))
        assertEquals(listOf(log, eisA, eisB), deduped)
    }

    // ── ④ 结构校验 ──

    @Test
    fun `structure validator accepts EIS and CA segments with declared counts`() {
        val records = buildString {
            appendLine("LOG:1,1,95,2026-06-23 14:31:27")
            for (i in 1..95) appendLine("EIS:$i,${60 + (i - 1) * 10},-1.0,2.0,3.0,4.0")
            appendLine("LOG:2,2,266,2026-06-23 14:32:02")
            for (i in 1..266) appendLine("CA:$i,15.5")
            appendLine("$patchId:2026-06-23 14:31:27 15.16 11505196.18")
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
            appendLine("LOG:1,2,266,2026-06-23 14:32:02")
            for (i in 1..200) appendLine("CA:$i,15.5")   // 声明 266,实际 200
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
    fun `95 EIS points pass only with seq 1 through 95 in order`() {
        val result = validatePlayback(eisSegment(95, (1..95).toList()) + caSegment + summaryLine())
        assertTrue(result.reason, result.complete)
        assertEquals(95, result.records.filterIsInstance<CgmRecord.Eis>().size)
        assertEquals(95, result.records.filterIsInstance<CgmRecord.Eis>().last().seq)
    }

    @Test
    fun `EIS declaration 95 rejects missing last point`() {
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
    fun `95 EIS rows ending at 95 still reject a middle gap`() {
        val sequences = (1..95).map { if (it == 48) 49 else it }
        val result = validatePlayback(eisSegment(95, sequences))
        assertFalse(result.complete)
        assertEquals("LOG:1 EIS 段第 48 点 seq 应为 48，实际 49", result.reason)
    }

    @Test
    fun `95 EIS rows reject a wrong first or last seq and wrong order`() {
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
    fun `EIS declaration 95 rejects an extra point`() {
        val result = validatePlayback(eisSegment(95, (1..96).toList()))
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("实际 96 点"))
    }

    @Test
    fun `identical adjacent retransmission does not inflate declared count`() {
        val lines = eisSegment(95, (1..95).toList()).toMutableList()
        lines.add(49, lines[48])
        lines += caSegment
        lines += summaryLine()
        val result = validatePlayback(lines)
        assertTrue(result.reason, result.complete)
        assertEquals(95, result.records.filterIsInstance<CgmRecord.Eis>().size)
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
        val lines = eisSegment(95, (1..94).toList()) +
            listOf("LOG:2,2,1,2026-06-23 14:32:02", "CA:1,15.5")
        val result = validatePlayback(lines)
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().startsWith("LOG:1 EIS 段"))
    }

    @Test
    fun `CA also checks declared count and consecutive seq`() {
        val eis = eisSegment(1, listOf(1))
        val invalid = listOf(
            listOf("CA:1,10", "CA:2,20"),
            listOf("CA:1,10", "CA:3,20", "CA:3,30")
        )
        for (points in invalid) {
            assertFalse(validatePlayback(
                eis + listOf("LOG:2,2,3,2026-06-23 14:32:02") + points + summaryLine()
            ).complete)
        }
        assertTrue(validatePlayback(
            eis + listOf("LOG:2,2,3,2026-06-23 14:32:02", "CA:1,10", "CA:2,20", "CA:3,30") +
                summaryLine()
        ).complete)
    }

    @Test
    fun `an EIS group without a CA segment is rejected`() {
        val result = validatePlayback(eisSegment(1, listOf(1)) + summaryLine())
        assertFalse(result.complete)
        assertTrue(result.reason.orEmpty().contains("缺少 CA"))
    }

    @Test
    fun `a CA only group is rejected`() {
        val result = validatePlayback(listOf(
            "LOG:2,2,1,2026-06-23 14:32:02", "CA:1,10", summaryLine()
        ))
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("缺少 EIS"))
    }

    @Test
    fun `version two rows are rejected by the version one app`() {
        val result = validatePlayback(listOf(
            "LOG:1,1,1,2026-06-23 14:31:27", "EIS1:1,60,-1.0,2.0,3.0,4.0"
        ))
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("无法识别"))
    }

    @Test
    fun `summary is retained but does not count as a data point`() {
        val result = validatePlayback(eisSegment(95, (1..95).toList()) + caSegment + summaryLine())
        assertTrue(result.reason, result.complete)
        assertEquals(95, result.records.filterIsInstance<CgmRecord.Eis>().size)
        assertTrue(result.records.last() is CgmRecord.Summarize)
    }

    @Test
    fun `a summarize prefix is rejected as firmware not upgraded`() {
        val result = validatePlayback(
            eisSegment(95, (1..95).toList()) +
                "summarize:2026-06-23 14:31:27 15.16 11505196.18"
        )
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("固件未升级"))
    }

    @Test
    fun `a group without a summary is rejected`() {
        val result = validatePlayback(eisSegment(95, (1..95).toList()))
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("缺少摘要"))
    }

    @Test
    fun `version one summary parses ca before eis`() {
        // 75:A1 实测摘要：CA 约 15，EIS 约 1.15e7
        val result = validatePlayback(
            eisSegment(95, (1..95).toList()) + caSegment +
                "$patchId:2026-06-23 14:31:27 15.16 11505196.18"
        )
        assertTrue(result.reason, result.complete)
        val summary = result.groups.single().summary
        assertEquals("15.16", summary.ca)
        assertEquals("11505196.18", summary.eis)
    }

    @Test
    fun `old format summary time must match the type 1 segment`() {
        val result = validatePlayback(
            eisSegment(1, listOf(1)) +
                "$patchId:2026-06-23 14:32:02 15.16 11505196.18"
        )
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("不一致"))
    }

    @Test
    fun `old format summary with too few values is rejected`() {
        // 单个值不是任何版本的合法摘要形状；2 值才是旧格式
        val result = validatePlayback(
            eisSegment(1, listOf(1)) +
                "$patchId:2026-06-23 14:31:27 1"
        )
        assertFalse(result.complete)
        assertTrue(result.reason, result.reason.orEmpty().contains("2 个值"))
    }

    @Test
    fun `validated groups carry the lowercase patch id and time`() {
        val upper = "550E8400-E29B-41D4-A716-446655440000"
        val result = validatePlayback(
            eisSegment(1, listOf(1)) + caSegment + "$upper:2026-06-23 14:31:27 1 2"
        )
        assertTrue(result.reason, result.complete)
        val group = result.groups.single()
        assertEquals(patchId, group.patchId)
        assertEquals("2026-06-23 14:31:27", group.measuredAt)
        assertEquals("旧格式摘要顺序是 CA、EIS", "1", group.summary.ca)
        assertEquals("2", group.summary.eis)
    }

    @Test
    fun `EIS timestamp rule and segment type are still checked`() {
        val badTs = eisSegment(1, listOf(1)).map { it.replace("EIS:1,60,", "EIS:1,70,") }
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
            appendLine("EIS:1,60,-1.0,2.0,3.0,4.0")
            appendLine("Playback all done")
        })
        val result = CgmGroups.parse(parsed)
        assertTrue(result is GroupParseResult.Failed)
    }

    // ── ⑤ 链式校验(全流程) ──

    @Test
    fun `validate rejects when no markers present`() {
        val eis1 = CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS:1,60,a,b,c,d")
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
            "EIS:2,70,-809339.11,-329705.55,873919.65,-157.84")
        val start = CgmRecord.Marker(MarkerKind.START, "Start Playback")
        val end = CgmRecord.Marker(MarkerKind.END, "Playback all done")

        val conclusion = CacheValidators.validate(listOf(stray, start, end))
        assertTrue(conclusion.complete)
        assertTrue(conclusion.records.isEmpty())
    }

    // ── ⑥ 真实样本集成(与解析管道对接) ──

    @Test
    fun `upgraded samples pass only when every EIS group has a CA segment`() = runBlocking {
        for (sample in samples) {
            val file = File(sample)
            assertTrue("样本文件应存在: ${file.absolutePath}", file.exists())

            val bytes = upgradedFirstPush(file)
                .joinToString("\n", postfix = "\n")
                .toByteArray(Charsets.ISO_8859_1)
            val pipeline = SequentialCgmParsePipeline()
            val records = mutableListOf<CgmRecord>()
            var offset = 0
            while (offset < bytes.size) {
                val chunk = bytes.copyOfRange(offset, minOf(offset + 100, bytes.size))
                records += pipeline.parse(chunk)
                offset += 100
            }

            // 完整链路:首个 START..END → 段内去重 → 按 LOG 校验各段 → 组识别
            val conclusion = CacheValidators.validate(records)
            if (file.name.startsWith("2026-07-21")) {
                assertFalse(conclusion.complete)
                assertTrue(conclusion.reason.orEmpty().contains("缺少 CA"))
                continue
            }
            assertTrue("样本 ${file.name} 应校验通过,实际: ${conclusion.reason}", conclusion.complete)
            assertTrue("结论记录应含 EIS", conclusion.records.any { it is CgmRecord.Eis })
            assertTrue("结论记录应含 CA", conclusion.records.any { it is CgmRecord.Ca })
            assertTrue("结论记录应无 marker(render 补齐边界)", conclusion.records.none { it is CgmRecord.Marker })
            assertTrue("每个测量组都要有摘要", conclusion.groups.isNotEmpty())
            assertTrue(conclusion.groups.all { it.patchId == patchId })
        }
    }

    @Test
    fun `raw old firmware samples are rejected until the firmware is upgraded`() = runBlocking {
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
            assertFalse("旧固件样本 ${File(sample).name} 应被拒绝", conclusion.complete)
            assertTrue(
                "应提示升级固件,实际: ${conclusion.reason}",
                conclusion.reason.orEmpty().contains("固件未升级")
            )
        }
    }

    @Test
    fun `real samples trim captures first push and dedupe keeps segment skeleton`() = runBlocking {
        val file = File("../docs/02-支持信息/数据样例/2026-07-21CGM_Cache_data.txt")
        val bytes = file.readBytes()
        val pipeline = SequentialCgmParsePipeline()
        val records = mutableListOf<CgmRecord>()
        var offset = 0
        while (offset < bytes.size) {
            val chunk = bytes.copyOfRange(offset, minOf(offset + 100, bytes.size))
            records += pipeline.parse(chunk)
            offset += 100
        }

        // 状态机语义:首个 END 触发校验,trim 输出 = 首份推送(缓存 3 段: EIS95 + CA268 + EIS95)
        val bounded = CacheBoundaryTrimmer.trim(records)
        val dataRows = bounded.count { it is CgmRecord.Eis || it is CgmRecord.Ca }
        assertEquals("trim 应只含首份推送的完整缓存", 95 + 268 + 95, dataRows)

        val deduped = CacheRecordDeduper.dedupe(bounded)
        assertEquals("首份推送内无重复快照,去重后点数不变", dataRows,
            deduped.count { it is CgmRecord.Eis || it is CgmRecord.Ca })
    }

    // ── 工具 ──

    private val samples = listOf(
        "../docs/02-支持信息/数据样例/2026-07-15CGM_Cache_data.txt",
        "../docs/02-支持信息/数据样例/2026-07-20CGM_Cache_data.txt",
        "../docs/02-支持信息/数据样例/2026-07-21CGM_Cache_data.txt"
    )

    private val caSegment = listOf("LOG:2,2,1,2026-06-23 14:32:02", "CA:1,15.16")

    private fun summaryLine(time: String = "2026-06-23 14:31:27"): String =
        "$patchId:$time 15.16 11505196.18"

    /**
     * 真实样本来自旧固件：摘要前缀是 `summarize:`，最后一组还可能没摘要。
     * 只看第一份回放（trim 的输入），把摘要前缀换成 UUID，缺摘要的组补一条。
     */
    private fun upgradedFirstPush(file: File): List<String> {
        val output = mutableListOf<String>()
        var currentType1Time: String? = null
        var summarySinceType1 = true
        for (line in file.readLines()) {
            val log = CgmRecordParser.parse(line) as? CgmRecord.Log
            if (log != null && log.type == 1) {
                if (currentType1Time != null && !summarySinceType1) {
                    output += "$patchId:$currentType1Time 0 0"
                }
                currentType1Time = log.measuredAt
                summarySinceType1 = false
                output += line
                continue
            }
            if (line.startsWith("summarize:")) {
                output += line.replaceFirst("summarize:", "$patchId:")
                summarySinceType1 = true
                continue
            }
            if (line == "Playback all done") {
                if (currentType1Time != null && !summarySinceType1) {
                    output += "$patchId:$currentType1Time 0 0"
                }
                output += line
                break   // 只为校验第一份回放准备输入
            }
            output += line
        }
        return output
    }

    private fun eisSegment(count: Int, sequences: List<Int>): List<String> =
        listOf("LOG:1,1,$count,2026-06-23 14:31:27") + sequences.mapIndexed { index, seq ->
            "EIS:$seq,${60 + index * 10},-1.0,2.0,3.0,4.0"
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
