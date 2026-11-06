package com.biosensor.migratedev.port.patch

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.biosensor.migratedev.database.LocalDatabase
import com.biosensor.migratedev.decisioncore.patch.PatchCode
import com.biosensor.migratedev.decisioncore.patch.PatchDataPoint
import com.biosensor.migratedev.decisioncore.patch.PatchEffect
import com.biosensor.migratedev.decisioncore.patch.PatchEvent
import com.biosensor.migratedev.port.adapter.localport.sql.SqliteStore
import java.time.LocalDate
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * 07 §10 绑定三条的落库编排：合法新片写入、重复扫拒绝、换片结束旧周期。
 * SQL 本身的约束在 PatchUseDatabaseTest；这里验适配器把三条写按正确顺序放进一个事务。
 */
class PatchPortAdapterTest {

    private companion object {
        const val PATCH_A = "550e8400-e29b-41d4-a716-446655440000"
        const val PATCH_B = "6ba7b810-9dad-11d1-80b4-00c04fd430c8"
    }

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var store: SqliteStore
    private lateinit var port: PatchPortAdapter

    @Before
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        LocalDatabase.Schema.create(driver)
        store = SqliteStore(LocalDatabase(driver))
        port = PatchPortAdapter(store)
    }

    @After
    fun tearDown() {
        driver.close()
    }

    private fun code(patchId: String) = PatchCode(
        patchId = patchId,
        lotNo = "LOT-260701",
        manufacturedOn = LocalDate.parse("2026-07-01"),
        expiresOn = LocalDate.parse("2027-07-01"),
        maxUseMinutes = 120,
        manufacturer = "DEMO-VENDOR",
    )

    private suspend fun bind(patchId: String, atMillis: Long): PatchEvent =
        port.execute(PatchEffect.Bind("user-1", "AA:01", code(patchId), atMillis))
            .toList().single()

    private fun cycles() = store.patchUse.selectByDevice("user-1", "AA:01").executeAsList()

    @Test
    fun `a valid scan writes the static info and an unsynced cycle`() = runTest {
        assertEquals(PatchEvent.Bound, bind(PATCH_A, 1_000L))

        val patch = store.sensorPatch.selectById(PATCH_A).executeAsOne()
        assertEquals("LOT-260701", patch.lotNo)
        assertEquals("2027-07-01", patch.expiresOn)
        assertEquals(120L, patch.maxUseMinutes)
        assertNull("首次对时之前为空", patch.firstSyncAtMillis)
        assertNull(patch.lastDataPointAtMillis)

        val cycle = cycles().single()
        assertEquals(PATCH_A, cycle.patchId)
        assertNull(cycle.endedAtMillis)
        assertEquals("user-1:AA:01", cycle.activeKey)
    }

    @Test
    fun `scanning an active patch again is refused`() = runTest {
        bind(PATCH_A, 1_000L)

        val result = bind(PATCH_A, 2_000L)

        assertEquals(PatchEvent.BindFailed("该贴片正在使用中"), result)
        assertEquals("不新增周期", 1, cycles().size)
    }

    @Test
    fun `scanning a used patch is refused`() = runTest {
        bind(PATCH_A, 1_000L)
        bind(PATCH_B, 2_000L)

        val result = bind(PATCH_A, 3_000L)

        assertEquals(PatchEvent.BindFailed("该贴片已使用过，请更换新贴片"), result)
        assertEquals(2, cycles().size)
    }

    @Test
    fun `replacing ends the old cycle and starts the new one`() = runTest {
        bind(PATCH_A, 1_000L)
        assertEquals(PatchEvent.Bound, bind(PATCH_B, 2_000L))

        val byPatch = cycles().associateBy { it.patchId }
        assertEquals(2_000L, byPatch.getValue(PATCH_A).endedAtMillis)
        assertNull("结束的周期要让出 activeKey", byPatch.getValue(PATCH_A).activeKey)
        assertNull(byPatch.getValue(PATCH_B).endedAtMillis)
        assertEquals(
            PATCH_B,
            store.patchUse.selectActive("user-1:AA:01").executeAsOne().patchId
        )
    }

    @Test
    fun `data points update every matching cycle and ignore unknown ids`() = runTest {
        bind(PATCH_A, 1_000L)
        bind(PATCH_B, 2_000L)   // A 已结束，B 在用

        port.execute(
            PatchEffect.RecordDataPoints(
                points = listOf(
                    PatchDataPoint(PATCH_A, 9_000L),
                    PatchDataPoint("00000000-0000-0000-0000-000000000000", 9_500L),
                ),
            )
        ).toList()

        assertEquals(
            "已结束周期对应的贴片也更新",
            9_000L,
            store.sensorPatch.selectById(PATCH_A).executeAsOne().lastDataPointAtMillis,
        )
        assertNull(
            "未知编号更新 0 行",
            store.sensorPatch.selectById(PATCH_B).executeAsOne().lastDataPointAtMillis,
        )
    }
}
