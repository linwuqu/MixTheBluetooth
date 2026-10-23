package com.biosensor.migratedev.port.adapter.localport.database

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.biosensor.migratedev.database.LocalDatabase
import com.biosensor.migratedev.port.adapter.localport.sql.SqliteStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 使用周期的落库规矩：一台设备一个 ACTIVE、同片只能用一次、周期按时间倒排。 */
class PatchUseDatabaseTest {

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var store: SqliteStore

    @Before
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        LocalDatabase.Schema.create(driver)
        store = SqliteStore(LocalDatabase(driver))
    }

    @After
    fun tearDown() {
        driver.close()
    }

    private fun insertUse(
        useId: String = "use-1",
        patchId: String = "patch-a",
        userId: String = "user-1",
        deviceId: String = "AA:01",
        boundAtMillis: Long = 10L,
        state: String = "ACTIVE",
        activeKey: String? = if (state == "ACTIVE") "$userId:$deviceId" else null,
        firstSyncAtMillis: Long? = null,
    ) = store.patchUse.insert(
        useId = useId,
        patchId = patchId,
        userId = userId,
        deviceId = deviceId,
        boundAtMillis = boundAtMillis,
        firstSyncAtMillis = firstSyncAtMillis,
        lastDataPointAtMillis = null,
        lastMeasuredAtText = null,
        endedAtMillis = null,
        state = state,
        activeKey = activeKey,
        archivePath = "cgm/patches/${patchId}_$boundAtMillis.txt",
        archivedSegments = 0,
        archivedMeasurements = 0,
        archivedPoints = 0,
        lastUploadAtMillis = null,
        lastUploadResultId = null,
        baselineDeviceBytes = 0,
        baselineSegmentCount = 0,
        baselineTailSha256 = null,
        lastSummaryAtText = null,
        lastSummaryEis1 = null,
        lastSummaryEis2 = null,
        lastSummaryCa = null,
        createdAtMillis = boundAtMillis,
    )

    private fun row(useId: String = "use-1") =
        store.patchUse.selectById(useId).executeAsOne()

    @Test
    fun `the active cycle belongs to exactly one device`() {
        insertUse(useId = "use-1", patchId = "patch-a", state = "ACTIVE")
        insertUse(
            useId = "use-2", patchId = "patch-b", userId = "user-2", state = "ENDED"
        )

        assertEquals(
            "use-1",
            store.patchUse.selectActive("user-1", "AA:01").executeAsOneOrNull()?.useId
        )
        assertNull(store.patchUse.selectActive("user-2", "AA:01").executeAsOneOrNull())
        assertNull(store.patchUse.selectActive("user-1", "BB:02").executeAsOneOrNull())
    }

    @Test
    fun `a second active cycle cannot steal the slot`() {
        insertUse(useId = "use-1", patchId = "patch-a")

        val failure = runCatching {
            insertUse(useId = "use-2", patchId = "patch-b")
        }.exceptionOrNull()

        assertTrue("activeKey 唯一索引应拦住第二个 ACTIVE", failure != null)
    }

    @Test
    fun `the same patch cannot be used twice on one device`() {
        insertUse(useId = "use-1", patchId = "patch-a", state = "ACTIVE")
        store.patchUse.endActive(20L, "use-1")

        val failure = runCatching {
            insertUse(
                useId = "use-2", patchId = "patch-a", boundAtMillis = 30L, state = "ENDED"
            )
        }.exceptionOrNull()

        assertTrue("同设备同贴片只允许一个周期", failure != null)
    }

    @Test
    fun `cycles are listed newest first`() {
        insertUse(useId = "use-a", patchId = "patch-a", boundAtMillis = 10L, state = "ENDED", activeKey = null)
        insertUse(useId = "use-c", patchId = "patch-c", boundAtMillis = 30L)
        store.patchUse.endActive(40L, "use-c")
        insertUse(useId = "use-b", patchId = "patch-b", boundAtMillis = 20L, state = "ENDED", activeKey = null)

        assertEquals(
            listOf("use-c", "use-b", "use-a"),
            store.patchUse.selectByDevice("user-1", "AA:01")
                .executeAsList().map { it.useId }
        )
    }

    @Test
    fun `ending a cycle frees the slot for the next patch`() {
        insertUse(useId = "use-1", patchId = "patch-a")

        store.patchUse.endActive(99L, "use-1")
        insertUse(useId = "use-2", patchId = "patch-b", boundAtMillis = 100L)

        val ended = row("use-1")
        assertEquals("ENDED", ended.state)
        assertNull(ended.activeKey)
        assertEquals(99L, ended.endedAtMillis)
        assertEquals(
            "use-2",
            store.patchUse.selectActive("user-1", "AA:01").executeAsOneOrNull()?.useId
        )
    }

    @Test
    fun `the first sync timestamp is written only once`() {
        insertUse(firstSyncAtMillis = null)

        store.patchUse.recordFirstSync(5_000L, "use-1")
        store.patchUse.recordFirstSync(9_000L, "use-1")

        assertEquals(5_000L, row().firstSyncAtMillis)
    }

    @Test
    fun `stats, last point, summary and upload all land on the cycle`() {
        insertUse()

        store.patchUse.updateStats(3L, 1L, 95L, "use-1")
        store.patchUse.recordLastDataPoint(2_000L, "2026-10-01 08:00:00", "use-1")
        store.patchUse.recordSummary(
            "2026-10-01 08:00:00", "1", "2", "3", "use-1"
        )
        store.patchUse.recordUpload(3_000L, 42L, "use-1")

        val stored = row()
        assertEquals(3L, stored.archivedSegments)
        assertEquals(1L, stored.archivedMeasurements)
        assertEquals(95L, stored.archivedPoints)
        assertEquals(2_000L, stored.lastDataPointAtMillis)
        assertEquals("2026-10-01 08:00:00", stored.lastMeasuredAtText)
        assertEquals("2026-10-01 08:00:00", stored.lastSummaryAtText)
        assertEquals("1", stored.lastSummaryEis1)
        assertEquals("2", stored.lastSummaryEis2)
        assertEquals("3", stored.lastSummaryCa)
        assertEquals(3_000L, stored.lastUploadAtMillis)
        assertEquals(42L, stored.lastUploadResultId)
    }

    @Test
    fun `a segment hash can only be booked once`() {
        val insert = { useId: String ->
            store.patchDataSegment.insert(
                segmentHash = "hash-1",
                useId = useId,
                userId = "user-1",
                deviceId = "AA:01",
                patchId = "patch-a",
                measurementKey = "AA:01:patch-a:2026-10-01 08:00:00",
                kind = "EIS1",
                logAtText = "2026-10-01 08:00:00",
                logAtMillis = 1_000L,
                pointCount = 95L,
                eis1Summary = null,
                eis2Summary = null,
                caSummary = null,
                createdAtMillis = 2_000L,
            )
        }
        insert("use-1")
        insert("use-2")

        assertEquals(
            listOf("hash-1"),
            store.patchDataSegment.selectHashesByUse("use-1").executeAsList()
        )
        assertEquals(
            emptyList<String>(),
            store.patchDataSegment.selectHashesByUse("use-2").executeAsList()
        )
        assertEquals(1, store.patchDataSegment.selectByDevice("user-1", "AA:01")
            .executeAsList().size)
    }

    @Test
    fun `patch static info is upserted by patch id`() {
        fun upsert(vendor: String) = store.sensorPatch.upsert(
            patchId = "patch-a",
            schemaVersion = 1L,
            modelId = 1L,
            lotNo = "LOT-1",
            manufacturedOn = "2026-07-01",
            expiresOn = "2027-07-01",
            maxUseMinutes = 120L,
            calibrationRef = "CAL",
            manufacturer = vendor,
            traceabilityId = "TRACE",
            rawPayload = byteArrayOf(1, 2),
            parsedAtMillis = 10L,
        )

        upsert("VENDOR-A")
        upsert("VENDOR-B")

        val stored = store.sensorPatch.selectById("patch-a").executeAsOne()
        assertEquals("VENDOR-B", stored.manufacturer)
        assertEquals(1L, stored.schemaVersion)
    }

    @Test
    fun `the archive path can be corrected in place`() {
        insertUse()

        store.patchUse.updateArchivePath("cgm/patches/patch-a_10.txt", "use-1")

        assertEquals("cgm/patches/patch-a_10.txt", row().archivePath)
    }
}
