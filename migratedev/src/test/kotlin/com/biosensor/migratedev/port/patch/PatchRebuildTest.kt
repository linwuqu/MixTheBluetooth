package com.biosensor.migratedev.port.patch

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.biosensor.migratedev.database.LocalDatabase
import com.biosensor.migratedev.decisioncore.cgm.CgmRecordParser
import com.biosensor.migratedev.decisioncore.patch.ArchiveBaseline
import com.biosensor.migratedev.decisioncore.patch.PatchArchive
import com.biosensor.migratedev.decisioncore.patch.PatchEffect
import com.biosensor.migratedev.decisioncore.patch.PatchEvent
import com.biosensor.migratedev.decisioncore.patch.patchArchivePath
import com.biosensor.migratedev.port.adapter.localport.FileSpace
import com.biosensor.migratedev.port.adapter.localport.file.OkioFileStore
import com.biosensor.migratedev.port.adapter.localport.sql.SqliteStore
import com.biosensor.migratedev.port.cgm.cgmCachePath
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toPath
import okio.buffer
import okio.fakefilesystem.FakeFileSystem
import okio.use
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 归档适配器的集成测试：真 SQLDelight（内存库）+ Okio FakeFileSystem。
 *
 * 只验三件事：设备文件按周期切开、重复整理不多写、分不清的组如实报告。
 */
class PatchRebuildTest {

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var fileSystem: FakeFileSystem
    private lateinit var store: SqliteStore
    private lateinit var fileStore: OkioFileStore
    private lateinit var adapter: PatchPortAdapter

    @Before
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        LocalDatabase.Schema.create(driver)
        store = SqliteStore(LocalDatabase(driver))
        fileSystem = FakeFileSystem()
        fileStore = OkioFileStore(
            fileSystem = fileSystem,
            roots = mapOf(
                FileSpace.LOGS to "/logs".toPath(),
                FileSpace.RECEIVED to "/received".toPath(),
                FileSpace.OUTGOING to "/outgoing".toPath(),
                FileSpace.CACHE to "/cache".toPath(),
            ),
        )
        adapter = PatchPortAdapter(store, fileStore, nowMillis = { NOW })
    }

    @After
    fun tearDown() {
        fileSystem.checkNoOpenFiles()
        fileSystem.close()
        driver.close()
    }

    private fun newGroup(at: String): List<String> = listOf(
        "LOG:1,1,2,$at",
        "EIS1:1,60,a,b,c,d",
        "EIS1:2,70,a,b,c,d",
        "LOG:2,4,2,$at",
        "EIS2:1,61,a,b,c,d",
        "EIS2:2,71,a,b,c,d",
        "LOG:3,2,2,$at",
        "CA:1,100",
        "CA:2,101",
        "summarize:$at 1 2 3",
    )

    private fun writeDevice(lines: List<String>) {
        fileStore.write(FileSpace.RECEIVED, cgmCachePath(DEVICE)).buffer().use {
            it.writeUtf8(lines.joinToString("\n", postfix = "\n"))
        }
    }

    private fun appendDevice(lines: List<String>) {
        fileStore.write(FileSpace.RECEIVED, cgmCachePath(DEVICE), append = true)
            .buffer().use { it.writeUtf8(lines.joinToString("\n", postfix = "\n")) }
    }

    private fun insertUse(
        useId: String,
        patchId: String,
        boundAtText: String,
        firstSyncText: String? = null,
        state: String = "ENDED",
        activeKey: String? = null,
        baseline: ArchiveBaseline = ArchiveBaseline.Empty,
    ) {
        val boundAt = PatchArchive.parseTime(boundAtText)!!
        store.patchUse.insert(
            useId = useId,
            patchId = patchId,
            userId = USER,
            deviceId = DEVICE,
            boundAtMillis = boundAt,
            firstSyncAtMillis = firstSyncText?.let { PatchArchive.parseTime(it) },
            lastDataPointAtMillis = null,
            lastMeasuredAtText = null,
            endedAtMillis = null,
            state = state,
            activeKey = activeKey,
            archivePath = patchArchivePath(patchId, boundAt),
            archivedSegments = 0,
            archivedMeasurements = 0,
            archivedPoints = 0,
            lastUploadAtMillis = null,
            lastUploadResultId = null,
            baselineDeviceBytes = 0,
            baselineSegmentCount = baseline.segmentCount.toLong(),
            baselineTailSha256 = baseline.tailSha256,
            lastSummaryAtText = null,
            lastSummaryEis1 = null,
            lastSummaryEis2 = null,
            lastSummaryCa = null,
            createdAtMillis = boundAt,
        )
    }

    private fun rebuild(): PatchEvent.RebuildFinished = runBlocking {
        adapter.execute(PatchEffect.RebuildArchive(USER, DEVICE)).toList()
            .single() as PatchEvent.RebuildFinished
    }

    private fun archiveRead(useId: String): PatchEvent = runBlocking {
        adapter.execute(
            PatchEffect.ArchiveRead(useId, cgmCachePath(DEVICE), NOW)
        ).toList().single()
    }

    private fun archiveText(patchId: String, boundAtText: String): String {
        val path = patchArchivePath(patchId, PatchArchive.parseTime(boundAtText)!!)
        return fileStore.read(FileSpace.RECEIVED, path).buffer().use { it.readUtf8() }
    }

    private fun row(useId: String) = store.patchUse.selectById(useId).executeAsOne()

    @Test
    fun `rebuild splits the device file into per patch archives by window`() {
        writeDevice(newGroup("2026-10-01 10:00:00") + newGroup("2026-10-01 11:00:00"))
        insertUse(
            "use-1", "patch-a", "2026-10-01 09:00:00",
            firstSyncText = "2026-10-01 09:30:00",
        )
        insertUse(
            "use-2", "patch-b", "2026-10-01 10:30:00",
            state = "ACTIVE", activeKey = "$USER:$DEVICE",
        )

        val event = rebuild()

        assertNull(event.reason)
        val first = archiveText("patch-a", "2026-10-01 09:00:00")
        assertTrue(first.contains("patch-a:2026-10-01 10:00:00 1 2 3"))
        assertFalse("不能把下一枚贴片的数据带进来", first.contains("11:00:00"))

        val second = archiveText("patch-b", "2026-10-01 10:30:00")
        assertTrue(second.contains("patch-b:2026-10-01 11:00:00 1 2 3"))
        assertFalse(second.contains("10:00:00"))

        val use1 = row("use-1")
        assertEquals(3, use1.archivedSegments.toInt())
        assertEquals(1, use1.archivedMeasurements.toInt())
        assertEquals(6, use1.archivedPoints.toInt())
        assertEquals(PatchArchive.parseTime("2026-10-01 10:00:00"), use1.lastDataPointAtMillis)
        assertEquals("2026-10-01 10:00:00", use1.lastSummaryAtText)

        val use2 = row("use-2")
        assertEquals(3, use2.archivedSegments.toInt())
        assertEquals(6, use2.archivedPoints.toInt())
        assertEquals(PatchArchive.parseTime("2026-10-01 11:00:00"), use2.lastDataPointAtMillis)
    }

    @Test
    fun `running rebuild twice does not duplicate archive lines`() {
        writeDevice(newGroup("2026-10-01 10:00:00"))
        insertUse(
            "use-1", "patch-a", "2026-10-01 09:00:00",
            state = "ACTIVE", activeKey = "$USER:$DEVICE",
        )

        assertNull(rebuild().reason)
        val before = archiveText("patch-a", "2026-10-01 09:00:00")
        val statsBefore = row("use-1").archivedPoints

        assertNull(rebuild().reason)

        assertEquals(before, archiveText("patch-a", "2026-10-01 09:00:00"))
        assertEquals(statsBefore, row("use-1").archivedPoints)
        assertEquals(4, store.patchDataSegment.selectByDevice(USER, DEVICE).executeAsList().size)
    }

    @Test
    fun `an incomplete measurement group is reported and not archived`() {
        writeDevice(
            listOf(
                "LOG:1,1,2,2026-10-01 10:00:00",
                "EIS1:1,60,a,b,c,d",
                "EIS1:2,70,a,b,c,d",
                "LOG:2,4,2,2026-10-01 10:00:00",
                "EIS2:1,61,a,b,c,d",
                "EIS2:2,71,a,b,c,d",
            )
        )
        insertUse(
            "use-1", "patch-a", "2026-10-01 09:00:00",
            state = "ACTIVE", activeKey = "$USER:$DEVICE",
        )

        val event = rebuild()

        assertEquals("1 个测量组不完整，未归档", event.reason)
        assertEquals(0, row("use-1").archivedSegments.toInt())
        assertTrue(store.patchDataSegment.selectByUse("use-1").executeAsList().isEmpty())
    }

    @Test
    fun `a group without time is counted once even with two cycles`() {
        writeDevice(
            listOf(
                "LOG:1,1,2,",
                "EIS1:1,60,a,b,c,d",
                "LOG:2,4,2,",
                "EIS2:1,61,a,b,c,d",
                "LOG:3,2,2,",
                "CA:1,100",
            )
        )
        insertUse("use-1", "patch-a", "2026-10-01 09:00:00")
        insertUse(
            "use-2", "patch-b", "2026-10-01 10:30:00",
            state = "ACTIVE", activeKey = "$USER:$DEVICE",
        )

        val event = rebuild()

        assertEquals("1 个测量组没有可解析时间，未归档", event.reason)
        assertEquals(0, row("use-1").archivedSegments.toInt())
        assertEquals(0, row("use-2").archivedSegments.toInt())
    }

    @Test
    fun `a group outside every use window is reported separately`() {
        writeDevice(newGroup("2026-10-01 08:00:00"))
        insertUse(
            "use-1", "patch-a", "2026-10-01 09:00:00",
            state = "ACTIVE", activeKey = "$USER:$DEVICE",
        )

        val event = rebuild()

        assertEquals("1 个测量组不在任何使用周期内，未归档", event.reason)
        assertEquals(0, row("use-1").archivedSegments.toInt())
    }

    @Test
    fun `a read archives only segments added after the binding baseline`() {
        val before = newGroup("2026-10-01 09:00:00")
        writeDevice(before)
        val baseline = ArchiveBaseline.of(
            PatchArchive.segments(before.mapNotNull(CgmRecordParser::parse))
        )
        insertUse(
            "use-1", "patch-a", "2026-10-01 09:30:00",
            firstSyncText = "2026-10-01 09:45:00",
            state = "ACTIVE", activeKey = "$USER:$DEVICE",
            baseline = baseline,
        )
        appendDevice(newGroup("2026-10-01 10:00:00"))

        val event = archiveRead("use-1")

        assertTrue(event is PatchEvent.ArchiveCompleted)
        val text = archiveText("patch-a", "2026-10-01 09:30:00")
        assertTrue(text.contains("patch-a:2026-10-01 10:00:00 1 2 3"))
        assertFalse("绑定前已有的段不属于这枚贴片", text.contains("09:00:00"))
        assertEquals(3, row("use-1").archivedSegments.toInt())
        assertEquals(6, row("use-1").archivedPoints.toInt())
        assertEquals("最后数据点应按收到时刻算", NOW, row("use-1").lastDataPointAtMillis)

        val again = archiveRead("use-1")
        assertTrue(again is PatchEvent.ArchiveCompleted)
        assertEquals(text, archiveText("patch-a", "2026-10-01 09:30:00"))
    }

    private companion object {
        const val USER = "user-1"
        const val DEVICE = "AA:01"
        const val NOW = 9_999_000L
    }
}
