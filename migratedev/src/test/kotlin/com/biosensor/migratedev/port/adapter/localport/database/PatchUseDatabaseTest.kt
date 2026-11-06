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

/**
 * 使用周期的落库规矩：一台设备一个 ACTIVE、同片只能用一次、周期按时间倒排；
 * 贴片静态信息重扫不覆盖首次创建时间。
 */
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
        userId: String = "user-1",
        deviceId: String = "AA:01",
        patchId: String = "patch-a",
        createdAtMillis: Long = 10L,
        active: Boolean = true,
    ) = store.patchUse.insert(
        userId = userId,
        deviceId = deviceId,
        patchId = patchId,
        activeKey = if (active) "$userId:$deviceId" else null,
        createdAtMillis = createdAtMillis,
        endedAtMillis = if (active) null else createdAtMillis + 1,
    )

    private fun insertPatch(patchId: String = "patch-a") = store.sensorPatch.insertIgnore(
        patchId = patchId,
        modelId = 1L,
        lotNo = "LOT-1",
        manufacturedOn = "2026-07-01",
        expiresOn = "2027-07-01",
        maxUseMinutes = 120L,
        manufacturer = "VENDOR-A",
        traceabilityId = "TRACE",
        createdAtMillis = 10L,
    )

    private fun row(
        userId: String = "user-1",
        deviceId: String = "AA:01",
        patchId: String = "patch-a",
    ) = store.patchUse.selectByPatch(userId, deviceId, patchId).executeAsOne()

    @Test
    fun `the active cycle belongs to exactly one device`() {
        insertUse(patchId = "patch-a")
        insertUse(userId = "user-2", patchId = "patch-b", active = false)

        assertEquals(
            "patch-a",
            store.patchUse.selectActive("user-1:AA:01").executeAsOneOrNull()?.patchId
        )
        assertNull(store.patchUse.selectActive("user-2:AA:01").executeAsOneOrNull())
        assertNull(store.patchUse.selectActive("user-1:BB:02").executeAsOneOrNull())
    }

    @Test
    fun `a second active cycle cannot steal the slot`() {
        insertUse(patchId = "patch-a")

        val failure = runCatching { insertUse(patchId = "patch-b") }
            .exceptionOrNull()

        assertTrue("activeKey 唯一索引应拦住第二个 ACTIVE", failure != null)
    }

    @Test
    fun `the same patch cannot be used twice on one device`() {
        insertUse(patchId = "patch-a")
        store.patchUse.endActive(20L, "user-1:AA:01")

        val failure = runCatching {
            insertUse(patchId = "patch-a", active = false)
        }.exceptionOrNull()

        assertTrue("同设备同贴片只允许一个周期", failure != null)
    }

    @Test
    fun `cycles are listed newest first`() {
        insertUse(patchId = "patch-a", createdAtMillis = 10L, active = false)
        insertUse(patchId = "patch-c", createdAtMillis = 30L, active = false)
        insertUse(patchId = "patch-b", createdAtMillis = 20L, active = false)

        assertEquals(
            listOf("patch-c", "patch-b", "patch-a"),
            store.patchUse.selectByDevice("user-1", "AA:01")
                .executeAsList().map { it.patchId }
        )
    }

    @Test
    fun `ending a cycle frees the slot for the next patch`() {
        insertUse(patchId = "patch-a")

        store.patchUse.endActive(99L, "user-1:AA:01")
        insertUse(patchId = "patch-b", createdAtMillis = 100L)

        val ended = row(patchId = "patch-a")
        assertNull(ended.activeKey)
        assertEquals(99L, ended.endedAtMillis)
        assertEquals(
            "patch-b",
            store.patchUse.selectActive("user-1:AA:01").executeAsOneOrNull()?.patchId
        )
    }

    @Test
    fun `the first sync timestamp is written only once`() {
        insertPatch()

        store.sensorPatch.recordFirstSync(5_000L, "patch-a")
        store.sensorPatch.recordFirstSync(9_000L, "patch-a")

        assertEquals(
            5_000L,
            store.sensorPatch.selectById("patch-a").executeAsOne().firstSyncAtMillis,
        )
    }

    @Test
    fun `the last data point only moves forward`() {
        insertPatch()

        store.sensorPatch.recordLastDataPointIfGreater(2_000L, "patch-a", 2_000L)
        store.sensorPatch.recordLastDataPointIfGreater(1_000L, "patch-a", 1_000L)
        assertEquals(
            2_000L,
            store.sensorPatch.selectById("patch-a").executeAsOne().lastDataPointAtMillis,
        )

        store.sensorPatch.recordLastDataPointIfGreater(3_000L, "patch-a", 3_000L)
        assertEquals(
            3_000L,
            store.sensorPatch.selectById("patch-a").executeAsOne().lastDataPointAtMillis,
        )
    }

    @Test
    fun `patch static info keeps the first creation time`() {
        store.sensorPatch.insertIgnore(
            patchId = "patch-a",
            modelId = 1L,
            lotNo = "LOT-1",
            manufacturedOn = "2026-07-01",
            expiresOn = "2027-07-01",
            maxUseMinutes = 120L,
            manufacturer = "VENDOR-A",
            traceabilityId = "TRACE",
            createdAtMillis = 10L,
        )
        // 重扫同一枚：静态字段刷新，首次写入时刻不动（端口先 insertIgnore 再 updateStatic）
        store.sensorPatch.insertIgnore(
            patchId = "patch-a",
            modelId = 1L,
            lotNo = "LOT-1",
            manufacturedOn = "2026-07-01",
            expiresOn = "2027-07-01",
            maxUseMinutes = 120L,
            manufacturer = "VENDOR-B",
            traceabilityId = "TRACE",
            createdAtMillis = 20L,
        )
        store.sensorPatch.updateStatic(
            modelId = 1L,
            lotNo = "LOT-1",
            manufacturedOn = "2026-07-01",
            expiresOn = "2027-07-01",
            maxUseMinutes = 120L,
            manufacturer = "VENDOR-B",
            traceabilityId = "TRACE",
            patchId = "patch-a",
        )

        val stored = store.sensorPatch.selectById("patch-a").executeAsOne()
        assertEquals("VENDOR-B", stored.manufacturer)
        assertEquals(10L, stored.createdAtMillis)
    }
}
