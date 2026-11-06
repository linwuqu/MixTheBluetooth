package com.biosensor.migratedev.port.adapter.localport.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.biosensor.migratedev.database.LocalDatabase
import com.biosensor.migratedev.port.adapter.localport.sql.SqliteStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 迁移到 v5：贴片使用事实（首次同步时间、最后数据点）从 patchUse 搬到 sensorPatch。
 *
 * v2 → v5 走三步（2.sqm + 3.sqm + 4.sqm），v3 → v5 两步，v4 → v5 一步；新装跑 create()。
 * 三条路必须落到同一张表结构，旧行的时间字段要搬到 createdAtMillis。
 */
class PatchUseMigrationTest {

    private lateinit var driver: JdbcSqliteDriver

    @Before
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
    }

    @After
    fun tearDown() {
        driver.close()
    }

    /** 造一个 v2 老库：deviceBinding + patchBinding。 */
    private fun v2Database() {
        driver.execute(
            null,
            """
            CREATE TABLE deviceBinding (
                userId TEXT NOT NULL PRIMARY KEY,
                deviceId TEXT NOT NULL,
                updatedAtMillis INTEGER NOT NULL
            )
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            "INSERT INTO deviceBinding(userId, deviceId, updatedAtMillis) " +
                "VALUES ('user-1', 'AA:01', 10)",
            0
        )
        driver.execute(
            null,
            """
            CREATE TABLE patchBinding (
                userId TEXT NOT NULL,
                deviceId TEXT NOT NULL,
                patchId TEXT NOT NULL,
                modelId INTEGER,
                lotNo TEXT,
                manufacturedOn TEXT,
                expiresOn TEXT,
                maxUseMinutes INTEGER,
                calibrationRef TEXT,
                rawCode TEXT NOT NULL,
                boundAtMillis INTEGER NOT NULL,
                PRIMARY KEY (userId, deviceId, patchId)
            )
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            "CREATE INDEX patchBindingByDevice ON patchBinding(userId, deviceId, boundAtMillis)",
            0
        )
        driver.execute(null, "PRAGMA user_version = 2", 0)
    }

    private fun bind(
        patchId: String,
        boundAtMillis: Long,
        userId: String = "user-1",
        deviceId: String = "AA:01",
        lotNo: String? = "LOT-$patchId",
        rawCode: String = "CGPATCH/1|patchId=$patchId",
    ) = driver.execute(
        null,
        "INSERT INTO patchBinding(userId, deviceId, patchId, modelId, lotNo, " +
            "manufacturedOn, expiresOn, maxUseMinutes, calibrationRef, rawCode, " +
            "boundAtMillis) VALUES ('$userId', '$deviceId', '$patchId', 1, " +
            "${lotNo?.let { "'$it'" } ?: "NULL"}, '2026-07-01', '2027-07-01', 120, " +
            "'CAL', '$rawCode', $boundAtMillis)",
        0
    )

    /** 造一个 v3 老库：静态信息 + 使用周期 + 归档账本（2.sqm 落地后的形状）。 */
    private fun v3Database() {
        driver.execute(
            null,
            """
            CREATE TABLE sensorPatch (
                patchId TEXT NOT NULL PRIMARY KEY,
                schemaVersion INTEGER NOT NULL,
                modelId INTEGER,
                lotNo TEXT,
                manufacturedOn TEXT,
                expiresOn TEXT,
                maxUseMinutes INTEGER,
                calibrationRef TEXT,
                manufacturer TEXT,
                traceabilityId TEXT,
                rawPayload BLOB NOT NULL,
                parsedAtMillis INTEGER NOT NULL
            )
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            """
            CREATE TABLE patchUse (
                useId TEXT NOT NULL PRIMARY KEY,
                patchId TEXT NOT NULL,
                userId TEXT NOT NULL,
                deviceId TEXT NOT NULL,
                boundAtMillis INTEGER NOT NULL,
                firstSyncAtMillis INTEGER,
                lastDataPointAtMillis INTEGER,
                lastMeasuredAtText TEXT,
                endedAtMillis INTEGER,
                state TEXT NOT NULL CHECK (state IN ('ACTIVE', 'ENDED')),
                activeKey TEXT,
                archivePath TEXT NOT NULL,
                archivedSegments INTEGER NOT NULL DEFAULT 0,
                archivedMeasurements INTEGER NOT NULL DEFAULT 0,
                archivedPoints INTEGER NOT NULL DEFAULT 0,
                lastUploadAtMillis INTEGER,
                lastUploadResultId INTEGER,
                baselineDeviceBytes INTEGER NOT NULL DEFAULT 0,
                baselineSegmentCount INTEGER NOT NULL DEFAULT 0,
                baselineTailSha256 TEXT,
                lastSummaryAtText TEXT,
                lastSummaryEis1 TEXT,
                lastSummaryEis2 TEXT,
                lastSummaryCa TEXT,
                createdAtMillis INTEGER NOT NULL
            )
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            """
            CREATE TABLE patchDataSegment (
                segmentHash TEXT NOT NULL PRIMARY KEY,
                useId TEXT NOT NULL,
                userId TEXT NOT NULL,
                deviceId TEXT NOT NULL,
                patchId TEXT NOT NULL,
                measurementKey TEXT NOT NULL,
                kind TEXT NOT NULL,
                logAtText TEXT,
                logAtMillis INTEGER,
                pointCount INTEGER NOT NULL,
                eis1Summary TEXT,
                eis2Summary TEXT,
                caSummary TEXT,
                createdAtMillis INTEGER NOT NULL
            )
            """.trimIndent(),
            0
        )
        driver.execute(null, "CREATE UNIQUE INDEX patchUseActiveKey ON patchUse(activeKey)", 0)
        driver.execute(
            null,
            "CREATE UNIQUE INDEX patchUseOncePerDevice ON patchUse(userId, deviceId, patchId)",
            0
        )
        driver.execute(
            null,
            "CREATE INDEX patchUseByTime ON patchUse(userId, deviceId, boundAtMillis)",
            0
        )
        driver.execute(
            null,
            "CREATE INDEX patchDataSegmentByUse ON patchDataSegment(useId, measurementKey, logAtText)",
            0
        )
        driver.execute(
            null,
            "CREATE INDEX patchDataSegmentByDevice ON patchDataSegment(userId, deviceId, logAtText)",
            0
        )
        driver.execute(null, "PRAGMA user_version = 3", 0)
    }

    /** v3 库里已有的行：所有旧字段都填上，迁移后只该留下新字段。 */
    private fun v3Rows() {
        driver.execute(
            null,
            """
            INSERT INTO sensorPatch(
                patchId, schemaVersion, modelId, lotNo, manufacturedOn, expiresOn,
                maxUseMinutes, calibrationRef, manufacturer, traceabilityId,
                rawPayload, parsedAtMillis
            ) VALUES ('patch-a', 1, 1, 'LOT-1', '2026-07-01', '2027-07-01', 120,
                      'CAL', 'VENDOR', 'TRACE', x'0102', 15)
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            """
            INSERT INTO patchUse(
                useId, patchId, userId, deviceId, boundAtMillis, firstSyncAtMillis,
                lastDataPointAtMillis, lastMeasuredAtText, endedAtMillis, state,
                activeKey, archivePath, archivedSegments, archivedMeasurements,
                archivedPoints, lastUploadAtMillis, lastUploadResultId,
                baselineDeviceBytes, baselineSegmentCount, baselineTailSha256,
                lastSummaryAtText, lastSummaryEis1, lastSummaryEis2, lastSummaryCa,
                createdAtMillis
            ) VALUES ('use-1', 'patch-a', 'user-1', 'AA:01', 10, 20, 30,
                      '2026-10-01 08:00:00', NULL, 'ACTIVE', 'user-1:AA:01',
                      'cgm/patches/patch-a_10.txt', 1, 1, 95, NULL, NULL,
                      0, 0, NULL, NULL, NULL, NULL, NULL, 10)
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            """
            INSERT INTO patchDataSegment(
                segmentHash, useId, userId, deviceId, patchId, measurementKey,
                kind, logAtText, logAtMillis, pointCount,
                eis1Summary, eis2Summary, caSummary, createdAtMillis
            ) VALUES ('hash-1', 'use-1', 'user-1', 'AA:01', 'patch-a',
                      'AA:01:patch-a:2026-10-01 08:00:00', 'EIS1',
                      '2026-10-01 08:00:00', 1, 95, NULL, NULL, NULL, 2)
            """.trimIndent(),
            0
        )
    }

    /** 造一个 v4 老库：使用事实还在 patchUse 上（4.sqm 落地前的形状）。 */
    private fun v4Database() {
        driver.execute(
            null,
            """
            CREATE TABLE sensorPatch (
                patchId TEXT NOT NULL PRIMARY KEY,
                modelId INTEGER,
                lotNo TEXT,
                manufacturedOn TEXT,
                expiresOn TEXT,
                maxUseMinutes INTEGER,
                manufacturer TEXT,
                traceabilityId TEXT,
                createdAtMillis INTEGER NOT NULL
            )
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            """
            CREATE TABLE patchUse (
                userId TEXT NOT NULL,
                deviceId TEXT NOT NULL,
                patchId TEXT NOT NULL,
                activeKey TEXT,
                createdAtMillis INTEGER NOT NULL,
                firstSyncAtMillis INTEGER,
                lastDataPointAtMillis INTEGER,
                endedAtMillis INTEGER,
                PRIMARY KEY (userId, deviceId, patchId)
            )
            """.trimIndent(),
            0
        )
        driver.execute(null, "CREATE UNIQUE INDEX patchUseActiveKey ON patchUse(activeKey)", 0)
        driver.execute(
            null,
            "CREATE INDEX patchUseByTime ON patchUse(userId, deviceId, createdAtMillis)",
            0
        )
        driver.execute(null, "PRAGMA user_version = 4", 0)
    }

    private fun tables(driver: JdbcSqliteDriver): List<String> = driver.executeQuery(
        null,
        "SELECT name FROM sqlite_master WHERE type = 'table' " +
            "AND name NOT LIKE 'sqlite_%' ORDER BY name",
        { cursor ->
            QueryResult.Value(
                buildList {
                    while (cursor.next().value) add(cursor.getString(0).orEmpty())
                }
            )
        },
        0
    ).value

    private fun columns(driver: JdbcSqliteDriver, table: String): List<String> =
        driver.executeQuery(
            null,
            "PRAGMA table_info($table)",
            { cursor ->
                QueryResult.Value(
                    buildList {
                        while (cursor.next().value) add(cursor.getString(1).orEmpty())
                    }
                )
            },
            0
        ).value

    @Test
    fun `the schema knows about version five`() {
        assertEquals(5L, LocalDatabase.Schema.version)
    }

    @Test
    fun `migrating from v2 creates cycles, drops bindings and keeps device rows`() {
        v2Database()
        bind("patch-a", 10L)

        LocalDatabase.Schema.migrate(driver, 2, 5).value

        val tables = tables(driver)
        assertTrue(tables.contains("sensorPatch"))
        assertTrue(tables.contains("patchUse"))
        assertTrue("账本表不再存在", !tables.contains("patchDataSegment"))
        assertTrue("旧表应在迁移后删除", !tables.contains("patchBinding"))

        val store = SqliteStore(LocalDatabase(driver))
        assertEquals(
            "AA:01",
            store.deviceBinding.findByUserId("user-1").executeAsOne().deviceId
        )
    }

    @Test
    fun `v2 rows keep the binding time as their creation time`() {
        v2Database()
        bind("patch-a", 10L, lotNo = "DEMO-260701", rawCode = "CGPATCH/1|patchId=patch-a")

        LocalDatabase.Schema.migrate(driver, 2, 5).value

        val store = SqliteStore(LocalDatabase(driver))
        val patch = store.sensorPatch.selectById("patch-a").executeAsOne()
        assertNull("旧文本码没有厂商信息", patch.manufacturer)
        assertEquals("DEMO-260701", patch.lotNo)
        assertEquals("parsedAtMillis -> createdAtMillis", 10L, patch.createdAtMillis)

        assertNull("旧文本码没有使用事实", patch.firstSyncAtMillis)
        assertNull(patch.lastDataPointAtMillis)

        val use = store.patchUse.selectActive("user-1:AA:01").executeAsOne()
        assertEquals("boundAtMillis -> createdAtMillis", 10L, use.createdAtMillis)
    }

    @Test
    fun `only the newest binding per device stays active`() {
        v2Database()
        bind("patch-a", 10L)
        bind("patch-b", 30L)
        bind("patch-c", 20L)

        LocalDatabase.Schema.migrate(driver, 2, 5).value

        val store = SqliteStore(LocalDatabase(driver))
        val rows = store.patchUse.selectByDevice("user-1", "AA:01").executeAsList()
        val byPatch = rows.associateBy { it.patchId }

        assertEquals(3, rows.size)
        assertEquals("patch-b", rows.first().patchId)
        assertEquals("user-1:AA:01", byPatch.getValue("patch-b").activeKey)
        assertNull(byPatch.getValue("patch-b").endedAtMillis)

        assertNull(byPatch.getValue("patch-a").activeKey)
        assertEquals(20L, byPatch.getValue("patch-a").endedAtMillis)

        assertEquals(30L, byPatch.getValue("patch-c").endedAtMillis)
    }

    @Test
    fun `same millisecond bindings use rowid as the tie breaker`() {
        v2Database()
        bind("patch-a", 10L)
        bind("patch-b", 10L)

        LocalDatabase.Schema.migrate(driver, 2, 5).value

        val store = SqliteStore(LocalDatabase(driver))
        val rows = store.patchUse.selectByDevice("user-1", "AA:01")
            .executeAsList().associateBy { it.patchId }
        assertEquals(10L, rows.getValue("patch-a").endedAtMillis)
        assertEquals("user-1:AA:01", rows.getValue("patch-b").activeKey)
    }

    @Test
    fun `migrating from v3 moves timestamps and drops the ledger`() {
        v3Database()
        v3Rows()

        LocalDatabase.Schema.migrate(driver, 3, 5).value

        val tables = tables(driver)
        assertTrue("账本表不再存在", !tables.contains("patchDataSegment"))

        val store = SqliteStore(LocalDatabase(driver))
        val patch = store.sensorPatch.selectById("patch-a").executeAsOne()
        assertEquals("VENDOR", patch.manufacturer)
        assertEquals("parsedAtMillis -> createdAtMillis", 15L, patch.createdAtMillis)
        assertEquals("旧周期的首次对时搬到贴片", 20L, patch.firstSyncAtMillis)
        assertEquals("旧周期的最后数据点搬到贴片", 30L, patch.lastDataPointAtMillis)
        assertEquals(
            listOf(
                "patchId", "modelId", "lotNo", "manufacturedOn", "expiresOn",
                "maxUseMinutes", "manufacturer", "traceabilityId", "createdAtMillis",
                "firstSyncAtMillis", "lastDataPointAtMillis",
            ),
            columns(driver, "sensorPatch")
        )

        val use = store.patchUse.selectByPatch("user-1", "AA:01", "patch-a").executeAsOne()
        assertEquals(10L, use.createdAtMillis)
        assertEquals("user-1:AA:01", use.activeKey)
        assertNull(use.endedAtMillis)
        assertEquals(
            "旧 state/统计/摘要/上传/基线字段全部丢弃，使用事实搬到贴片",
            listOf(
                "userId", "deviceId", "patchId", "activeKey", "createdAtMillis",
                "endedAtMillis",
            ),
            columns(driver, "patchUse")
        )
    }

    @Test
    fun `migrating from v4 moves usage facts to the patch`() {
        v4Database()
        driver.execute(
            null,
            """
            INSERT INTO sensorPatch(
                patchId, modelId, lotNo, manufacturedOn, expiresOn,
                maxUseMinutes, manufacturer, traceabilityId, createdAtMillis
            ) VALUES ('patch-a', 1, 'LOT-1', '2026-07-01', '2027-07-01', 120,
                      'VENDOR', 'TRACE', 15)
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            "INSERT INTO patchUse VALUES ('user-1', 'AA:01', 'patch-a', 'user-1:AA:01', " +
                "10, 20, 30, NULL)",
            0
        )
        driver.execute(
            null,
            "INSERT INTO patchUse VALUES ('user-2', 'BB:02', 'patch-a', NULL, " +
                "11, 10, 40, 50)",
            0
        )

        LocalDatabase.Schema.migrate(driver, 4, 5).value

        val store = SqliteStore(LocalDatabase(driver))
        val patch = store.sensorPatch.selectById("patch-a").executeAsOne()
        assertEquals("最早一次同步是使用开始", 10L, patch.firstSyncAtMillis)
        assertEquals("最新一条数据点", 40L, patch.lastDataPointAtMillis)
        assertEquals(
            "周期行保留，只去掉使用事实",
            listOf(
                "userId", "deviceId", "patchId", "activeKey", "createdAtMillis",
                "endedAtMillis",
            ),
            columns(driver, "patchUse")
        )
        assertEquals(
            2,
            store.patchUse.selectByDevice("user-1", "AA:01").executeAsList().size +
                store.patchUse.selectByDevice("user-2", "BB:02").executeAsList().size
        )
    }

    @Test
    fun `migrating from v1 runs every step`() {
        driver.execute(
            null,
            """
            CREATE TABLE deviceBinding (
                userId TEXT NOT NULL PRIMARY KEY,
                deviceId TEXT NOT NULL,
                updatedAtMillis INTEGER NOT NULL
            )
            """.trimIndent(),
            0
        )
        driver.execute(
            null,
            "INSERT INTO deviceBinding(userId, deviceId, updatedAtMillis) " +
                "VALUES ('user-1', 'AA:01', 10)",
            0
        )
        driver.execute(null, "PRAGMA user_version = 1", 0)

        LocalDatabase.Schema.migrate(driver, 1, 5).value

        val tables = tables(driver)
        assertTrue(tables.contains("patchUse"))
        assertTrue(tables.contains("sensorPatch"))
        assertTrue(!tables.contains("patchBinding"))
        val store = SqliteStore(LocalDatabase(driver))
        assertEquals(
            "AA:01",
            store.deviceBinding.findByUserId("user-1").executeAsOne().deviceId
        )
    }

    @Test
    fun `a fresh install and an upgrade end up with the same shape`() {
        v2Database()
        LocalDatabase.Schema.migrate(driver, 2, 5).value

        val freshDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LocalDatabase.Schema.create(freshDriver)
            assertEquals(tables(freshDriver), tables(driver))
            assertEquals(
                columns(freshDriver, "sensorPatch"),
                columns(driver, "sensorPatch")
            )
            assertEquals(
                columns(freshDriver, "patchUse"),
                columns(driver, "patchUse")
            )
        } finally {
            freshDriver.close()
        }
    }
}
