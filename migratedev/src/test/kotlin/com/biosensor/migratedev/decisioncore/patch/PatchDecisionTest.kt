package com.biosensor.migratedev.decisioncore.patch

import com.biosensor.migratedev.decisioncore.Transition
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 使用周期状态机：读周期 → 扫码 → 绑定 → 对时 → 历史。 */
class PatchDecisionTest {

    private val patchId = "550e8400-e29b-41d4-a716-446655440000"
    private val otherPatchId = "6ba7b810-9dad-11d1-80b4-00c04fd430c8"

    private fun code(): PatchCode = PatchCode(
        patchId = patchId,
        modelId = 1,
        lotNo = "DEMO-260701",
        manufacturedOn = LocalDate.parse("2026-07-01"),
        expiresOn = LocalDate.parse("2027-07-01"),
        maxUseMinutes = 120,
        manufacturer = "DEMO-VENDOR",
    )

    private fun codeText(): String =
        String(PatchCodec.encode(code()), Charsets.ISO_8859_1)

    private fun use(
        id: String = patchId,
        active: Boolean = true,
        firstSyncAtMillis: Long? = null,
        lastDataPointAtMillis: Long? = null,
    ) = PatchUse(
        info = PatchInfo(
            patchId = id,
            lotNo = "DEMO-260701",
            expiresOn = LocalDate.parse("2027-07-01"),
            maxUseMinutes = 120,
            manufacturer = "DEMO-VENDOR",
            createdAtMillis = 1_000L,
            firstSyncAtMillis = firstSyncAtMillis,
            lastDataPointAtMillis = lastDataPointAtMillis,
        ),
        userId = "user-1",
        deviceId = "AA:01",
        createdAtMillis = 1_000L,
        endedAtMillis = if (active) null else 2_000L,
    )

    private fun reduce(
        state: PatchState,
        event: PatchEvent,
    ): Transition<PatchState, PatchEffect> = PatchDecisionCore.reduce(state, event)

    /** 会话已建立、库已读回的状态。 */
    private fun session(active: PatchUse? = null): PatchState =
        reduce(PatchState(), PatchEvent.SessionRequested("user-1", "AA:01"))
            .newState
            .let { reduce(it, PatchEvent.UsesLoaded(active, listOfNotNull(active))).newState }

    private fun scanning(active: PatchUse? = null): PatchState =
        reduce(session(active), PatchEvent.ScanRequested).newState

    @Test
    fun `session start loads uses`() {
        val transition = reduce(
            PatchState(), PatchEvent.SessionRequested("user-1", "AA:01")
        )

        assertEquals("user-1", transition.newState.userId)
        assertEquals("AA:01", transition.newState.deviceId)
        assertEquals(
            listOf(PatchEffect.LoadUses("user-1", "AA:01")),
            transition.effects
        )
    }

    @Test
    fun `loaded uses pick the active cycle newest first`() {
        val active = use()
        val ended = use(id = otherPatchId, active = false)

        val loaded = reduce(
            reduce(PatchState(), PatchEvent.SessionRequested("user-1", "AA:01")).newState,
            PatchEvent.UsesLoaded(active, listOf(active, ended))
        ).newState

        assertEquals(active, loaded.activeUse)
        assertEquals(listOf(active, ended), loaded.recentUses)
        assertTrue(loaded.loaded)
        assertNull(loaded.sessionError)
    }

    @Test
    fun `a failed load is not an unbound device`() {
        val loaded = reduce(
            reduce(PatchState(), PatchEvent.SessionRequested("user-1", "AA:01")).newState,
            PatchEvent.LoadFailed("数据库打不开")
        ).newState

        assertTrue(loaded.loaded)
        assertEquals("数据库打不开", loaded.sessionError)
        assertNull(loaded.activeUse)
        assertEquals(
            "读不到不等于没绑过；绑定提醒由翻译层在 sessionError 为空时才给",
            PatchPhase.IDLE, loaded.phase
        )
    }

    @Test
    fun `a late uses list does not close a scanner the user opened`() {
        val opened = scanning()

        val loaded = reduce(opened, PatchEvent.UsesLoaded(use(), listOf(use()))).newState

        assertEquals(PatchPhase.SCANNING, loaded.phase)
        assertTrue(loaded.activeUse != null)
    }

    @Test
    fun `a finished bind lets the reloaded list close the scanner`() {
        val binding = reduce(scanning(), PatchEvent.CodeScanned(codeText(), null, 5_000L))
            .newState
        assertEquals(PatchPhase.BINDING, binding.phase)

        val loaded = reduce(
            binding, PatchEvent.UsesLoaded(use(), listOf(use()))
        ).newState

        assertEquals(PatchPhase.IDLE, loaded.phase)
        assertNull("成功后旧的扫码错误要清掉", loaded.message)
    }

    @Test
    fun `opening the scanner twice does not restart it`() {
        val opened = scanning()

        val again = reduce(opened, PatchEvent.ScanRequested)

        assertEquals(opened, again.newState)
        assertEquals(emptyList<PatchEffect>(), again.effects)
    }

    @Test
    fun `dismissing with a reason leaves the reason on the cgm page`() {
        val closed = reduce(
            scanning(), PatchEvent.ScanDismissed("没有相机权限，无法扫码")
        ).newState

        assertEquals(PatchPhase.IDLE, closed.phase)
        assertEquals("没有相机权限，无法扫码", closed.message)
    }

    @Test
    fun `back is ignored while the bind is being written`() {
        val binding = reduce(
            scanning(), PatchEvent.CodeScanned(codeText(), null, 5_000L)
        ).newState

        val dismissed = reduce(binding, PatchEvent.ScanDismissed())

        assertEquals(PatchPhase.BINDING, dismissed.newState.phase)
        assertEquals(emptyList<PatchEffect>(), dismissed.effects)
    }

    @Test
    fun `a well formed V1 code goes to the database with the scan time`() {
        val transition = reduce(
            scanning(), PatchEvent.CodeScanned(codeText(), null, 5_000L)
        )

        assertEquals(PatchPhase.BINDING, transition.newState.phase)
        val bind = transition.effects.single() as PatchEffect.Bind
        assertEquals("user-1", bind.userId)
        assertEquals("AA:01", bind.deviceId)
        assertEquals(patchId, bind.code.patchId)
        assertEquals(5_000L, bind.atMillis)
    }

    @Test
    fun `raw bytes are enough when the camera gives no usable text`() {
        val transition = reduce(
            scanning(),
            PatchEvent.CodeScanned(null, PatchCodec.encode(code()), 5_000L)
        )

        assertEquals(PatchPhase.BINDING, transition.newState.phase)
        assertTrue(transition.effects.single() is PatchEffect.Bind)
    }

    @Test
    fun `a rejected code keeps the scanner open without touching the database`() {
        val transition = reduce(
            scanning(), PatchEvent.CodeScanned("https://example.com", null, 5_000L)
        )

        assertEquals(PatchPhase.SCANNING, transition.newState.phase)
        assertEquals("这不是贴片码", transition.newState.message)
        assertEquals(emptyList<PatchEffect>(), transition.effects)
    }

    @Test
    fun `a late scan result is ignored once the page has closed`() {
        val idle = session()

        val transition = reduce(idle, PatchEvent.CodeScanned(codeText(), null, 5_000L))

        assertEquals(idle, transition.newState)
        assertEquals(emptyList<PatchEffect>(), transition.effects)
    }

    @Test
    fun `a finished bind reloads uses`() {
        val binding = reduce(
            scanning(), PatchEvent.CodeScanned(codeText(), null, 5_000L)
        ).newState

        val transition = reduce(binding, PatchEvent.Bound)

        assertEquals(PatchPhase.IDLE, transition.newState.phase)
        assertEquals(
            listOf(PatchEffect.LoadUses("user-1", "AA:01")),
            transition.effects
        )
    }

    @Test
    fun `a failed write stays on the scanner so the user can retry`() {
        val binding = reduce(
            scanning(), PatchEvent.CodeScanned(codeText(), null, 5_000L)
        ).newState

        val transition = reduce(binding, PatchEvent.BindFailed("磁盘已满"))

        assertEquals(PatchPhase.SCANNING, transition.newState.phase)
        assertEquals("磁盘已满", transition.newState.message)
    }

    @Test
    fun `only the first time sync is recorded`() {
        val state = session(use())
        val first = reduce(state, PatchEvent.SyncSucceeded(patchId, 5_000L))

        assertEquals(5_000L, first.newState.activeUse?.firstSyncAtMillis)
        assertEquals(
            listOf(
                PatchEffect.RecordFirstSync(
                    patchId = patchId,
                    atMillis = 5_000L,
                )
            ),
            first.effects
        )

        val second = reduce(first.newState, PatchEvent.SyncSucceeded(patchId, 9_000L))

        assertEquals(
            "首次对时是使用时长起点，后面对时不能改写",
            5_000L, second.newState.activeUse?.firstSyncAtMillis
        )
        assertEquals(emptyList<PatchEffect>(), second.effects)
    }

    @Test
    fun `a time sync without an active cycle is ignored`() {
        val transition = reduce(session(), PatchEvent.SyncSucceeded(patchId, 5_000L))

        assertEquals(emptyList<PatchEffect>(), transition.effects)
        assertNull(transition.newState.activeUse)
    }

    @Test
    fun `a time sync for a patch that is no longer active is ignored`() {
        val state = session(use())
        val transition = reduce(
            state, PatchEvent.SyncSucceeded(otherPatchId, 5_000L)
        )

        assertEquals(
            "命令途中换片：迟到的成功不能记到新片上",
            emptyList<PatchEffect>(), transition.effects
        )
        assertNull(transition.newState.activeUse?.firstSyncAtMillis)
    }

    @Test
    fun `data points advance the active cycle to the latest measurement`() {
        val state = session(use(firstSyncAtMillis = 1_000L))

        val transition = reduce(
            state,
            PatchEvent.DataPointsRecorded(
                listOf(
                    PatchDataPoint(patchId, 5_000L),
                    PatchDataPoint(patchId, 4_000L),
                )
            )
        )

        assertEquals(5_000L, transition.newState.activeUse?.lastDataPointAtMillis)
        assertEquals(
            listOf(
                PatchEffect.RecordDataPoints(
                    points = listOf(
                        PatchDataPoint(patchId, 5_000L),
                        PatchDataPoint(patchId, 4_000L),
                    ),
                )
            ),
            transition.effects,
        )
    }

    @Test
    fun `older data points never move the last data point backwards`() {
        val state = session(use(firstSyncAtMillis = 1_000L, lastDataPointAtMillis = 9_000L))

        val transition = reduce(
            state, PatchEvent.DataPointsRecorded(listOf(PatchDataPoint(patchId, 5_000L)))
        )

        assertEquals(9_000L, transition.newState.activeUse?.lastDataPointAtMillis)
        assertEquals("仍交给端口，由 SQL 判断不倒退", 1, transition.effects.size)
    }

    @Test
    fun `data points also update ended cycles`() {
        val active = use()
        val ended = use(id = otherPatchId, active = false)
        val loaded = reduce(
            reduce(PatchState(), PatchEvent.SessionRequested("user-1", "AA:01")).newState,
            PatchEvent.UsesLoaded(active, listOf(active, ended))
        ).newState

        val transition = reduce(
            loaded, PatchEvent.DataPointsRecorded(listOf(PatchDataPoint(otherPatchId, 7_000L)))
        )

        assertEquals(
            "已结束的周期同样更新最后数据点",
            7_000L,
            transition.newState.recentUses.single { it.patchId == otherPatchId }.lastDataPointAtMillis,
        )
    }

    @Test
    fun `unknown patch ids do not change state but are still handed to the port`() {
        val state = session(use())

        val transition = reduce(
            state,
            PatchEvent.DataPointsRecorded(
                listOf(PatchDataPoint("00000000-0000-0000-0000-000000000000", 5_000L))
            )
        )

        assertEquals(state.activeUse, transition.newState.activeUse)
        assertEquals("未知编号更新 0 行，不影响已加载周期", 1, transition.effects.size)
    }

    @Test
    fun `expiry is strictly after the expires date`() {
        val use = use()

        assertFalse(use.expiredAt(LocalDate.parse("2027-07-01")))
        assertTrue(use.expiredAt(LocalDate.parse("2027-07-02")))
    }

    @Test
    fun `usage is the last data point minus the first sync`() {
        // 07 §10：首对 10:00、末数据 12:30 → 150 分钟。
        val use = use(
            firstSyncAtMillis = (10 * 60) * 60_000L,
            lastDataPointAtMillis = (12 * 60 + 30) * 60_000L,
        )

        assertEquals(150 * 60_000L, use.usageMillis)
        assertEquals("没同步过就没有计时起点", null, use().usageMillis)
    }

    @Test
    fun `over limit uses first sync to last data point`() {
        val atLimit = use(
            firstSyncAtMillis = 0L,
            lastDataPointAtMillis = 120 * 60_000L,
        )
        val overLimit = atLimit.copy(
            info = atLimit.info.copy(lastDataPointAtMillis = 120 * 60_000L + 1)
        )

        assertFalse(atLimit.overLimit())
        assertTrue(overLimit.overLimit())
        assertFalse(
            "未对时不算超限，计时还没开始",
            use().overLimit()
        )
    }

    @Test
    fun `history request carries the device window and shows loading`() {
        val transition = reduce(
            session(), PatchEvent.HistoryRequested("2026-10-01 00:00:00", "2026-10-02 00:00:00")
        )

        assertEquals(PatchHistoryState.Loading, transition.newState.history)
        val effect = transition.effects.single() as PatchEffect.LoadHistory
        assertEquals("user-1", effect.query.userId)
        assertEquals("AA:01", effect.query.deviceId)
        assertEquals("2026-10-01 00:00:00", effect.query.fromText)
        assertEquals("2026-10-02 00:00:00", effect.query.toText)
    }

    @Test
    fun `history result maps every backend outcome`() {
        val state = session()
        val item = PatchHistoryItem(
            patchId = patchId,
            lotNo = "LOT",
            manufacturer = "VENDOR",
            createdAtMillis = 1_000L,
            firstSyncAtMillis = 2_000L,
            lastDataPointAtMillis = 3_000L,
            endedAtMillis = null,
        )

        val loaded = reduce(
            state,
            PatchEvent.HistoryLoaded(PatchHistoryResult.Ok(listOf(item)), "甲", "乙")
        ).newState
        assertEquals(
            PatchHistoryState.Loaded("甲", "乙", listOf(item)), loaded.history
        )

        assertEquals(
            PatchHistoryState.NotConfigured,
            reduce(state, PatchEvent.HistoryLoaded(PatchHistoryResult.NotConfigured)).newState.history
        )
        assertEquals(
            PatchHistoryState.Failed("后端 500"),
            reduce(
                state, PatchEvent.HistoryLoaded(PatchHistoryResult.Failed("后端 500"))
            ).newState.history
        )
    }

    @Test
    fun `measurement results are kept per patch`() {
        val transition = reduce(
            session(), PatchEvent.MeasurementsRequested(patchId, "甲", "乙")
        )

        assertEquals(
            listOf(PatchEffect.LoadMeasurements(patchId, "甲", "乙")),
            transition.effects
        )

        val result = PatchHistoryResult.NotConfigured
        val loaded = reduce(
            transition.newState,
            PatchEvent.MeasurementsLoaded(patchId, result, "甲", "乙")
        ).newState

        assertEquals(mapOf(patchId to result), loaded.measurements)
    }

    @Test
    fun `a late uses list does not clear an error message`() {
        val failed = reduce(
            reduce(PatchState(), PatchEvent.SessionRequested("user-1", "AA:01")).newState,
            PatchEvent.LoadFailed("数据库打不开")
        ).newState

        val loaded = reduce(
            failed, PatchEvent.UsesLoaded(use(), listOf(use()))
        ).newState

        assertEquals("重读成功应清掉读库错误", null, loaded.sessionError)
    }
}
