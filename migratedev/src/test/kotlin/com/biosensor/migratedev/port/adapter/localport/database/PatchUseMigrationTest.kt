package com.biosensor.migratedev.port.adapter.localport.database

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.biosensor.migratedev.database.LocalDatabase
import com.biosensor.migratedev.port.adapter.localport.sql.SqliteStore
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * v2 → v3 迁移：贴片绑定流水升级为「使用周期 + 归档段」。
 *
 * 老库只跑 `migrate()`，新装跑 `create()`；两条路必须落到同一张表结构，
 * 而且旧文本码行要能读回来（schemaVersion=0，不能冒充 V1）。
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

    private fun tables(driver: JdbcSqliteDriver): List<String> = driver.executeQuery(
        null,
        "SELECT name FROM sqlite_master WHERE type = 'table' " +
            "AND name NOT LIKE 'sqlite_%' ORDER BY name",
        { cursor ->
            app.cash.sqldelight.db.QueryResult.Value(
                buildList {
                    while (cursor.next().value) add(cursor.getString(0).orEmpty())
                }
            )
        },
        0
    ).value

    @Test
    fun `the schema knows about version three`() {
        assertEquals(3L, LocalDatabase.Schema.version)
    }

    @Test
    fun `migrating from v2 creates cycles, drops bindings and keeps device rows`() {
        v2Database()
        bind("patch-a", 10L)

        LocalDatabase.Schema.migrate(driver, 2, 3).value

        val tables = tables(driver)
        assertTrue(tables.contains("sensorPatch"))
        assertTrue(tables.contains("patchUse"))
        assertTrue(tables.contains("patchDataSegment"))
        assertTrue("旧表应在迁移后删除", !tables.contains("patchBinding"))

        val store = SqliteStore(LocalDatabase(driver))
        assertEquals(
            "AA:01",
            store.deviceBinding.findByUserId("user-1").executeAsOne().deviceId
        )
    }

    @Test
    fun `old text rows become legacy static info, never V1`() {
        v2Database()
        bind("patch-a", 10L, lotNo = "DEMO-260701", rawCode = "CGPATCH/1|patchId=patch-a")

        LocalDatabase.Schema.migrate(driver, 2, 3).value

        val store = SqliteStore(LocalDatabase(driver))
        val patch = store.sensorPatch.selectById("patch-a").executeAsOne()
        assertEquals(0L, patch.schemaVersion)
        assertNull("旧文本码没有厂商信息", patch.manufacturer)
        assertEquals("DEMO-260701", patch.lotNo)
        assertArrayEquals(
            "CGPATCH/1|patchId=patch-a".toByteArray(),
            patch.rawPayload,
        )
    }

    @Test
    fun `only the newest binding per device stays active`() {
        v2Database()
        bind("patch-a", 10L)
        bind("patch-b", 30L)
        bind("patch-c", 20L)

        LocalDatabase.Schema.migrate(driver, 2, 3).value

        val store = SqliteStore(LocalDatabase(driver))
        val rows = store.patchUse.selectByDevice("user-1", "AA:01").executeAsList()
        val byPatch = rows.associateBy { it.patchId }

        assertEquals(3, rows.size)
        assertEquals("patch-b", rows.first().patchId)
        assertEquals("ACTIVE", byPatch.getValue("patch-b").state)
        assertEquals("user-1:AA:01", byPatch.getValue("patch-b").activeKey)
        assertNull(byPatch.getValue("patch-b").endedAtMillis)

        assertEquals("ENDED", byPatch.getValue("patch-a").state)
        assertNull(byPatch.getValue("patch-a").activeKey)
        assertEquals(20L, byPatch.getValue("patch-a").endedAtMillis)

        assertEquals("ENDED", byPatch.getValue("patch-c").state)
        assertEquals(30L, byPatch.getValue("patch-c").endedAtMillis)
    }

    @Test
    fun `same millisecond bindings use rowid as the tie breaker`() {
        v2Database()
        bind("patch-a", 10L)
        bind("patch-b", 10L)

        LocalDatabase.Schema.migrate(driver, 2, 3).value

        val store = SqliteStore(LocalDatabase(driver))
        val rows = store.patchUse.selectByDevice("user-1", "AA:01")
            .executeAsList().associateBy { it.patchId }
        assertEquals("ENDED", rows.getValue("patch-a").state)
        assertEquals("ACTIVE", rows.getValue("patch-b").state)
    }

    @Test
    fun `migrated cycles point at the per patch archive name`() {
        v2Database()
        bind("patch-a", 10L)

        LocalDatabase.Schema.migrate(driver, 2, 3).value

        val store = SqliteStore(LocalDatabase(driver))
        val use = store.patchUse.selectActive("user-1", "AA:01").executeAsOne()
        assertEquals("cgm/patches/patch-a_10.txt", use.archivePath)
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

        LocalDatabase.Schema.migrate(driver, 1, 3).value

        val tables = tables(driver)
        assertTrue(tables.contains("patchUse"))
        assertTrue(!tables.contains("patchBinding"))
        val store = SqliteStore(LocalDatabase(driver))
        assertEquals(
            "AA:01",
            store.deviceBinding.findByUserId("user-1").executeAsOne().deviceId
        )
    }

    @Test
    fun `a fresh install and an upgrade end up with the same tables`() {
        v2Database()
        LocalDatabase.Schema.migrate(driver, 2, 3).value

        val freshDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LocalDatabase.Schema.create(freshDriver)
            assertEquals(tables(freshDriver), tables(driver))
        } finally {
            freshDriver.close()
        }
    }
}
