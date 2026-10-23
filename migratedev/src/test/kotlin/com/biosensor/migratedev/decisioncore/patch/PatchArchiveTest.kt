package com.biosensor.migratedev.decisioncore.patch

import com.biosensor.migratedev.decisioncore.cgm.CgmRecord
import com.biosensor.migratedev.decisioncore.cgm.CgmRecordParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 归档纯规则：切段、成组、基线、时间窗口、摘要前缀。 */
class PatchArchiveTest {

    private val uuid = "550e8400-e29b-41d4-a716-446655440000"

    private fun record(line: String): CgmRecord =
        requireNotNull(CgmRecordParser.parse(line)) { "测试行不可解析: $line" }

    private fun summary(at: String, prefix: String = "summarize") =
        record("$prefix:$at 1 2 3")

    private fun newGroup(at: String, withSummary: Boolean = true): List<CgmRecord> = buildList {
        add(record("LOG:1,1,2,$at"))
        add(record("EIS1:1,60,a,b,c,d"))
        add(record("EIS1:2,70,a,b,c,d"))
        add(record("LOG:2,4,2,$at"))
        add(record("EIS2:1,61,a,b,c,d"))
        add(record("EIS2:2,71,a,b,c,d"))
        add(record("LOG:3,2,2,$at"))
        add(record("CA:1,100"))
        add(record("CA:2,101"))
        if (withSummary) add(summary(at))
    }

    private fun oldGroup(at: String, withCa: Boolean = true): List<CgmRecord> = buildList {
        add(record("LOG:1,1,1,$at"))
        add(record("EIS:1,60,a,b,c,d"))
        if (withCa) {
            add(record("LOG:2,2,1,$at"))
            add(record("CA:1,100"))
        }
    }

    @Test
    fun `segments start at LOG, keep summary alone and drop markers`() {
        val records = listOf(
            record("Start Playback"),
            record("LOG:1,1,2,2026-10-01 08:00:00"),
            record("EIS1:1,60,a,b,c,d"),
            record("EIS1:2,70,a,b,c,d"),
            record("LOG:2,4,1,2026-10-01 08:00:00"),
            record("EIS2:1,61,a,b,c,d"),
            record("LOG:3,2,1,2026-10-01 08:00:00"),
            record("CA:1,100"),
            summary("2026-10-01 08:00:00"),
            record("Playback all done"),
        )

        val segments = PatchArchive.segments(records)

        assertEquals(
            listOf(
                PatchSegmentKind.EIS1, PatchSegmentKind.EIS2,
                PatchSegmentKind.CA, PatchSegmentKind.SUMMARY,
            ),
            segments.map { it.kind }
        )
        assertEquals(listOf(2, 1, 1, 0), segments.map { it.pointCount })
        assertEquals("2026-10-01 08:00:00", segments.first().logAtText)
        assertEquals(
            PatchArchive.parseTime("2026-10-01 08:00:00"),
            segments.first().logAtMillis,
        )
    }

    @Test
    fun `lines before the first LOG form an unattached segment`() {
        val segments = PatchArchive.segments(
            listOf(record("CA:9,42"), record("LOG:1,1,0,2026-10-01 08:00:00"))
        )

        assertEquals(PatchSegmentKind.OTHER, segments.first().kind)
        assertEquals(PatchSegmentKind.EIS1, segments.last().kind)
    }

    @Test
    fun `new firmware groups need EIS1, EIS2 and CA`() {
        val complete = PatchArchive.groups(
            PatchArchive.segments(newGroup("2026-10-01 08:00:00"))
        ).single()

        assertTrue(complete.complete)
        assertEquals(listOf(PatchSegmentKind.EIS1, PatchSegmentKind.EIS2, PatchSegmentKind.CA,
            PatchSegmentKind.SUMMARY), complete.segments.map { it.kind })
        assertEquals("2026-10-01 08:00:00", complete.keySuffix)
        assertEquals(6, complete.pointCount)

        val missingCa = PatchArchive.groups(
            PatchArchive.segments(newGroup("2026-10-01 08:00:00").dropLast(4))
        ).single()

        assertFalse(missingCa.complete)
        assertTrue(missingCa.warning!!.contains("不完整"))
    }

    @Test
    fun `a summary is optional for a new firmware group`() {
        val group = PatchArchive.groups(
            PatchArchive.segments(newGroup("2026-10-01 08:00:00", withSummary = false))
        ).single()

        assertTrue(group.complete)
        assertEquals("2026-10-01 08:00:00", group.keySuffix)
        assertEquals(6, group.pointCount)
    }

    @Test
    fun `old firmware groups accept EIS1 alone or with CA`() {
        val eisOnly = PatchArchive.groups(
            PatchArchive.segments(oldGroup("2026-10-01 08:00:00", withCa = false))
        ).single()
        assertTrue(eisOnly.complete)

        val withCa = PatchArchive.groups(
            PatchArchive.segments(oldGroup("2026-10-01 09:00:00"))
        ).single()
        assertTrue(withCa.complete)
        assertEquals("2026-10-01 09:00:00", withCa.keySuffix)

        val badOrder = PatchArchive.groups(
            PatchArchive.segments(
                listOf(
                    record("LOG:2,2,1,2026-10-01 09:00:00"),
                    record("CA:1,100"),
                    record("LOG:1,1,1,2026-10-01 09:00:00"),
                    record("EIS:1,60,a,b,c,d"),
                )
            )
        )
        assertEquals(2, badOrder.size)
    }

    @Test
    fun `the baseline drops segments that existed before binding`() {
        val before = PatchArchive.segments(oldGroup("2026-10-01 08:00:00"))
        val all = PatchArchive.segments(
            oldGroup("2026-10-01 08:00:00") + oldGroup("2026-10-01 09:00:00")
        )

        val candidates = PatchArchive.candidates(
            allSegments = all,
            baseline = ArchiveBaseline.of(before),
            firstSyncAtMillis = null,
        )

        assertTrue(candidates.baselineValid)
        assertNull(candidates.warning)
        assertEquals(1, candidates.groups.size)
        assertEquals("2026-10-01 09:00:00", candidates.groups.single().keySuffix)
    }

    @Test
    fun `a stale baseline falls back to all segments with a warning`() {
        val all = PatchArchive.segments(
            oldGroup("2026-10-01 08:00:00") + oldGroup("2026-10-01 09:00:00")
        )

        val candidates = PatchArchive.candidates(
            allSegments = all,
            baseline = ArchiveBaseline(1, "deadbeef"),
            firstSyncAtMillis = null,
        )

        assertFalse(candidates.baselineValid)
        assertEquals(2, candidates.groups.size)
        assertTrue(candidates.warning!!.contains("基线失效"))
    }

    @Test
    fun `the first sync time filters out older groups with one minute tolerance`() {
        val all = PatchArchive.segments(
            oldGroup("2026-10-01 08:00:00") + oldGroup("2026-10-01 09:00:00")
        )
        val firstSync = PatchArchive.parseTime("2026-10-01 09:00:30")!!

        val candidates = PatchArchive.candidates(
            allSegments = all,
            baseline = ArchiveBaseline.Empty,
            firstSyncAtMillis = firstSync,
        )

        assertEquals(1, candidates.groups.size)
        assertEquals("2026-10-01 09:00:00", candidates.groups.single().keySuffix)
    }

    @Test
    fun `a group without a parsable time is dropped once the clock is known`() {
        val segments = PatchArchive.segments(
            listOf(
                record("LOG:1,1,1,"),
                record("EIS:1,60,a,b,c,d"),
            )
        )

        val candidates = PatchArchive.candidates(
            allSegments = segments,
            baseline = ArchiveBaseline.Empty,
            firstSyncAtMillis = 1_000L,
        )

        assertEquals(emptyList<MeasurementGroup>(), candidates.groups)
    }

    @Test
    fun `summary hashing ignores the patch prefix but keeps the values`() {
        val device = summary("2026-10-01 08:00:00")
        val archived = summary("2026-10-01 08:00:00", prefix = uuid)

        assertEquals(
            PatchArchive.canonicalSummaryText(device.text),
            PatchArchive.canonicalSummaryText(archived.text)
        )
        assertEquals(
            PatchArchive.segmentHash(PatchArchive.segments(listOf(device)).single()),
            PatchArchive.segmentHash(PatchArchive.segments(listOf(archived)).single())
        )

        val stamped = PatchArchive.stampSummary(device.text, uuid)
        assertEquals("$uuid:2026-10-01 08:00:00 1 2 3", stamped)
        assertEquals(device.text, PatchArchive.stampSummary(stamped, "summarize"))
    }

    @Test
    fun `data segment hashes follow the raw text`() {
        val a = PatchArchive.segments(oldGroup("2026-10-01 08:00:00")).first()
        val b = PatchArchive.segments(oldGroup("2026-10-01 09:00:00")).first()

        assertEquals(PatchArchive.segmentHash(a), PatchArchive.segmentHash(a))
        assertFalse(PatchArchive.segmentHash(a) == PatchArchive.segmentHash(b))
    }

    @Test
    fun `time parsing is strict and round trips`() {
        val millis = PatchArchive.parseTime("2026-10-01 08:09:10")!!
        assertEquals("2026-10-01 08:09:10", PatchArchive.formatTime(millis))
        assertNull(PatchArchive.parseTime("2026/10/01 08:09:10"))
        assertNull(PatchArchive.parseTime(""))
        assertNull(PatchArchive.parseTime(null))
    }

    @Test
    fun `archive file names are safe and stable`() {
        assertEquals(
            "cgm/patches/a_b_123.txt",
            patchArchivePath("a:b", 123L)
        )
        assertEquals("a_b_c.d-e", safePatchFileName("a:b/c.d-e"))
        assertEquals(uuid, safePatchFileName(uuid))
    }
}
