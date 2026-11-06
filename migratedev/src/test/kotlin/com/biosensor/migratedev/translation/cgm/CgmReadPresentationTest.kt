package com.biosensor.migratedev.translation.cgm

import com.biosensor.migratedev.decisioncore.cgm.*
import org.junit.Assert.*
import org.junit.Test

class CgmReadPresentationTest {
    private val session = CgmSession("s1", "AA:01")
    private val raw = listOf(
        CgmRecord.Marker(MarkerKind.START, "Start Playback"),
        CgmRecord.Log(1, 1, 1, "2026-06-23 14:31:27", "LOG:1,1,1,2026-06-23 14:31:27"),
        CgmRecord.Eis(1, 60, "a", "b", "c", "d", "EIS1:1,60,a,b,c,d", channel = 1),
        CgmRecord.Log(2, 4, 1, "2026-06-23 14:31:37", "LOG:2,4,1,2026-06-23 14:31:37"),
        CgmRecord.Eis(1, 60, "e", "f", "g", "h", "EIS2:1,60,e,f,g,h", channel = 2),
        CgmRecord.Log(3, 2, 2, "2026-06-23 14:32:02", "LOG:3,2,2,2026-06-23 14:32:02"),
        CgmRecord.Ca(1, "10", "CA:1,10"),
        CgmRecord.Ca(2, "20", "CA:2,20"),
        CgmRecord.Summarize(
            "550e8400-e29b-41d4-a716-446655440000", "2026-06-23 14:31:27",
            listOf("1.0", "2.0", "3.0"),
            "550e8400-e29b-41d4-a716-446655440000:2026-06-23 14:31:27 1.0 2.0 3.0"),
        CgmRecord.Marker(MarkerKind.END, "Playback all done")
    )

    /** 端口在收到 END 时做收集校验,结论随这批记录送回状态机。 */
    private fun concluded(records: List<CgmRecord>) =
        CgmReadDecision.reduce(
            CgmReadState(phase = CgmReadPhase.RECEIVING, session = session),
            CgmReadEvent.RecordsProduced(session.id, records, CacheValidators.validate(records))
        ).newState

    @Test
    fun `completed save retains raw data and detailed reports for display`() {
        val writing = concluded(raw)
        assertEquals(CgmReadPhase.WRITING, writing.phase)
        // 看板显示本次收到的原始记录(含边界标记),不去重不裁剪
        assertEquals(raw, writing.displayRecords)
        // 逐段检查合并成一条汇总结论；首轮不加次数前缀
        assertTrue(writing.report!!.checks.any { it.name == "缓存结构" && it.passed })
        assertTrue(writing.report!!.checks.none { it.name.startsWith("第 ") })

        val saved = CgmFileAppendResult("cgm/AA_01.txt", 2, 0, 3, 0, 3)
        val stopped = CgmReadDecision.reduce(
            writing, CgmReadEvent.FileWritten(session.id, saved.path, saved)
        ).newState

        assertEquals(CgmReadPhase.STOPPED, stopped.phase)
        assertEquals(raw, stopped.displayRecords)
        assertEquals(saved, stopped.report!!.storage)
        assertTrue(stopped.report!!.checks.last().passed)
        val summary = summarizeRecords(stopped.displayRecords)
        assertEquals(10, summary.recordCount)
        assertEquals(1, summary.eis1Points)
        assertEquals(1, summary.eis2Points)
        assertEquals(2, summary.eisPoints)
        assertEquals(2, summary.caPoints)
        assertEquals(3, summary.segments)
        assertEquals("2026-06-23 14:31:27", summary.firstTime)
        assertEquals("2026-06-23 14:32:02", summary.lastTime)
        assertEquals("1.0", summary.lastSummaryEis1)
        assertEquals("2.0", summary.lastSummaryEis2)
        assertEquals("3.0", summary.lastSummaryCa)
    }

    @Test
    fun `save failure keeps received data instead of clearing the board`() {
        val writing = concluded(raw)
        val error = CgmReadDecision.reduce(writing,
            CgmReadEvent.FileWriteFailed(session.id, "磁盘满")).newState

        assertEquals(CgmReadPhase.ERROR, error.phase)
        assertEquals(raw, error.displayRecords)
        assertEquals(session, error.session)
        assertFalse(error.report!!.checks.last().passed)
    }

    @Test
    fun `retry preserves earlier failure checks and adds new passing checks`() {
        val incomplete = raw.filterNot { it is CgmRecord.Ca && it.seq == 2 }
        val failed = concluded(incomplete)
        assertEquals(CgmReadPhase.FAILED, failed.phase)

        val receiving = CgmReadDecision.reduce(
            failed, CgmReadEvent.CommandAccepted(session.id)).newState
        val writing = CgmReadDecision.reduce(
            receiving,
            CgmReadEvent.RecordsProduced(session.id, raw, CacheValidators.validate(raw))
        ).newState

        // 首轮失败项不带前缀，重读轮的结论才标次数
        assertTrue(writing.report!!.checks.any { !it.name.startsWith("第 ") && !it.passed })
        assertTrue(writing.report!!.checks.any { it.name.startsWith("第 2 次") && it.passed })
        assertEquals(raw, writing.displayRecords)
    }

    @Test
    fun `receiving exposes all records rather than only the final ten`() {
        val points = (1..95).map { CgmRecord.Ca(it, "10", "CA:$it,10") }
        val state = CgmReadState(
            phase = CgmReadPhase.RECEIVING, session = session, records = points)
        assertEquals(95, state.displayRecords.size)
        assertEquals(95, summarizeRecords(state.displayRecords).caPoints)
    }
}
