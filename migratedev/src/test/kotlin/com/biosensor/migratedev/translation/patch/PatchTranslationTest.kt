package com.biosensor.migratedev.translation.patch

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.biosensor.migratedev.decisioncore.patch.PatchCode
import com.biosensor.migratedev.decisioncore.patch.PatchCodec
import com.biosensor.migratedev.decisioncore.patch.PatchEffect
import com.biosensor.migratedev.decisioncore.patch.PatchEvent
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryItem
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryResult
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryState
import com.biosensor.migratedev.decisioncore.patch.PatchInfo
import com.biosensor.migratedev.decisioncore.patch.PatchUse
import com.biosensor.migratedev.decisioncore.patch.PatchUseState
import com.biosensor.migratedev.decisioncore.patch.patchArchivePath
import com.biosensor.migratedev.port.patch.PatchPort
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 贴片翻译层：读周期、强制绑定、门禁租约、过期提醒、归档与后端历史。 */
@OptIn(ExperimentalCoroutinesApi::class)
class PatchTranslationTest {

    private val patchId = "550e8400-e29b-41d4-a716-446655440000"

    private fun patchCode() = PatchCode(
        patchId = patchId,
        lotNo = "DEMO-260701",
        manufacturedOn = LocalDate.parse("2026-07-01"),
        expiresOn = LocalDate.parse("2027-07-01"),
        maxUseMinutes = 120,
        manufacturer = "DEMO-VENDOR",
    )

    private fun scanText(): String =
        String(PatchCodec.encode(patchCode()), Charsets.ISO_8859_1)

    private fun use(
        useId: String = "use-1",
        firstSyncAtMillis: Long? = null,
        lastDataPointAtMillis: Long? = null,
        expiresOn: LocalDate? = LocalDate.parse("2027-07-01"),
        maxUseMinutes: Int? = 120,
    ) = PatchUse(
        useId = useId,
        info = PatchInfo(
            patchId = patchId,
            schemaVersion = 1,
            lotNo = "DEMO-260701",
            expiresOn = expiresOn,
            maxUseMinutes = maxUseMinutes,
            manufacturer = "DEMO-VENDOR",
        ),
        userId = "user-1",
        deviceId = "AA:01",
        boundAtMillis = 1_000L,
        firstSyncAtMillis = firstSyncAtMillis,
        lastDataPointAtMillis = lastDataPointAtMillis,
        archivePath = patchArchivePath(patchId, 1_000L),
    )

    private fun historyItem() = PatchHistoryItem(
        useId = "use-1", patchId = patchId, lotNo = "DEMO-260701",
        manufacturer = "DEMO-VENDOR", boundAtMillis = 1_000L,
        firstSyncAtMillis = 2_000L, lastDataPointAtMillis = 3_000L,
        measurementCount = 1, segmentCount = 4, pointCount = 95,
        summaryAtText = "2026-10-01 08:00:00",
        summaryEis1 = "1", summaryEis2 = "2", summaryCa = "3",
    )

    /**
     * 假端口：按真库的行为记账——绑定后旧周期结束、新周期成为 ACTIVE。
     * 归档默认把新段记到对应周期上；测试要观察「整理中」时把 [holdArchive] 打开。
     */
    private class RecordingPatchPort : PatchPort {
        val effects = mutableListOf<PatchEffect>()
        var uses: List<PatchUse> = emptyList()
        var loadFailure: String? = null
        var bindFailure: String? = null
        var archiveFailure: String? = null
        var holdArchive = false
        var rebuildReason: String? = null
        var historyResult: PatchHistoryResult = PatchHistoryResult.NotConfigured
        var measurementsResult: PatchHistoryResult = PatchHistoryResult.NotConfigured

        override fun execute(effect: PatchEffect): Flow<PatchEvent> = flow {
            effects += effect
            when (effect) {
                is PatchEffect.LoadUses -> emit(
                    loadFailure?.let { PatchEvent.LoadFailed(it) }
                        ?: PatchEvent.UsesLoaded(
                            uses.firstOrNull { it.state == PatchUseState.ACTIVE },
                            uses,
                        )
                )

                is PatchEffect.Bind -> {
                    val failure = bindFailure
                    if (failure != null) {
                        emit(PatchEvent.BindFailed(failure))
                    } else {
                        val code = effect.code
                        val use = PatchUse(
                            useId = "use-bound",
                            info = PatchInfo(
                                patchId = code.patchId,
                                schemaVersion = code.schemaVersion,
                                modelId = code.modelId,
                                lotNo = code.lotNo,
                                manufacturedOn = code.manufacturedOn,
                                expiresOn = code.expiresOn,
                                maxUseMinutes = code.maxUseMinutes,
                                calibrationRef = code.calibrationRef,
                                manufacturer = code.manufacturer,
                                traceabilityId = code.traceabilityId,
                            ),
                            userId = effect.userId,
                            deviceId = effect.deviceId,
                            boundAtMillis = effect.atMillis,
                            archivePath = patchArchivePath(code.patchId, effect.atMillis),
                        )
                        uses = listOf(use) + uses.map {
                            if (it.state == PatchUseState.ACTIVE) {
                                it.copy(state = PatchUseState.ENDED)
                            } else {
                                it
                            }
                        }
                        emit(PatchEvent.Bound)
                    }
                }

                is PatchEffect.RecordFirstSync -> Unit

                is PatchEffect.ArchiveRead -> if (!holdArchive) {
                    val target = uses.firstOrNull { it.useId == effect.useId }
                    val failure = archiveFailure
                    when {
                        failure != null -> emit(PatchEvent.ArchiveFailed(failure))
                        target != null -> {
                            val updated = target.copy(
                                archivedSegments = target.archivedSegments + 3,
                                archivedMeasurements = target.archivedMeasurements + 1,
                                archivedPoints = target.archivedPoints + 95,
                            )
                            uses = uses.map {
                                if (it.useId == updated.useId) updated else it
                            }
                            emit(PatchEvent.ArchiveCompleted(updated))
                        }
                    }
                }

                is PatchEffect.RebuildArchive ->
                    emit(PatchEvent.RebuildFinished(rebuildReason))

                is PatchEffect.LoadHistory -> emit(
                    PatchEvent.HistoryLoaded(
                        historyResult, effect.query.fromText, effect.query.toText
                    )
                )

                is PatchEffect.LoadMeasurements -> emit(
                    PatchEvent.MeasurementsLoaded(
                        effect.useId, measurementsResult, effect.fromText, effect.toText
                    )
                )
            }
        }
    }

    private fun patchTest(
        port: RecordingPatchPort = RecordingPatchPort(),
        today: LocalDate = LocalDate.parse("2026-10-23"),
        block: suspend TestScope.(PatchTranslation) -> Unit,
    ) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val translation = ViewModelProvider(
                store,
                PatchTranslation.factory(
                    userId = "user-1",
                    deviceId = "AA:01",
                    port = port,
                    clock = { 777L },
                    today = { today },
                )
            )[PatchTranslation::class.java]
            advanceUntilIdle()
            block(translation)
        } finally {
            store.clear()
            advanceUntilIdle()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `session start reads the cycles of this device`() {
        val active = use()
        val port = RecordingPatchPort().apply { uses = listOf(active) }

        patchTest(port) { translation ->
            assertEquals(active, translation.uiState.value.activeUse)
            assertEquals(listOf(active), translation.uiState.value.recentUses)
            assertTrue(translation.uiState.value.loaded)
            assertFalse(translation.uiState.value.bindingRequired)
            assertTrue(
                port.effects.any {
                    it is PatchEffect.LoadUses &&
                        it.userId == "user-1" && it.deviceId == "AA:01"
                }
            )
        }
    }

    @Test
    fun `a device without an active cycle requires binding`() {
        patchTest { translation ->
            val state = translation.uiState.value
            assertTrue(state.loaded)
            assertNull(state.activeUse)
            assertTrue("库读过了且没有活动周期，弹窗应出现", state.bindingRequired)
            assertNull(state.sessionError)
        }
    }

    @Test
    fun `a failed read reports the error instead of asking for a patch`() {
        val port = RecordingPatchPort().apply { loadFailure = "本地库打不开" }

        patchTest(port) { translation ->
            val state = translation.uiState.value
            assertEquals("本地库打不开", state.sessionError)
            assertFalse(
                "读不到不等于没绑过，别骗用户去绑一枚可能已经绑过的",
                state.bindingRequired
            )
            assertFalse(state.scanning)
        }
    }

    @Test
    fun `scanner lifecycle keeps a rejected reason until reopened`() {
        patchTest { translation ->
            translation.submit(PatchIntent.OpenScanner)
            advanceUntilIdle()
            assertTrue(translation.uiState.value.scanning)

            translation.submit(PatchIntent.CodeScanned("https://example.com", null))
            advanceUntilIdle()
            assertTrue("扫错码不关页，换个码接着扫", translation.uiState.value.scanning)
            assertEquals("这不是贴片码", translation.uiState.value.message)

            translation.submit(PatchIntent.CloseScanner("没有相机权限，无法扫码"))
            advanceUntilIdle()
            assertFalse(translation.uiState.value.scanning)
            assertEquals("没有相机权限，无法扫码", translation.uiState.value.message)

            translation.submit(PatchIntent.OpenScanner)
            advanceUntilIdle()
            assertTrue(translation.uiState.value.scanning)
            assertNull("下次开扫码页时旧原因要清掉", translation.uiState.value.message)
        }
    }

    @Test
    fun `a good code binds then closes the scanner with the cycle loaded`() {
        val port = RecordingPatchPort()

        patchTest(port) { translation ->
            translation.submit(PatchIntent.OpenScanner)
            advanceUntilIdle()

            translation.submit(PatchIntent.CodeScanned(scanText(), null))
            advanceUntilIdle()

            val bind = port.effects.filterIsInstance<PatchEffect.Bind>().single()
            assertEquals("user-1", bind.userId)
            assertEquals("AA:01", bind.deviceId)
            assertEquals(patchId, bind.code.patchId)
            assertEquals(777L, bind.atMillis)

            val state = translation.uiState.value
            assertFalse("写成功了页面自己关", state.scanning)
            assertNull(state.message)
            assertEquals(patchId, state.activeUse?.info?.patchId)
            assertFalse(state.bindingRequired)
        }
    }

    @Test
    fun `raw bytes carry a code the camera could not turn into text`() {
        val port = RecordingPatchPort()

        patchTest(port) { translation ->
            translation.submit(PatchIntent.OpenScanner)
            advanceUntilIdle()

            translation.submit(
                PatchIntent.CodeScanned(null, PatchCodec.encode(patchCode()))
            )
            advanceUntilIdle()

            assertEquals(1, port.effects.filterIsInstance<PatchEffect.Bind>().size)
            assertFalse(translation.uiState.value.scanning)
            assertEquals(patchId, translation.uiState.value.activeUse?.info?.patchId)
        }
    }

    @Test
    fun `a failed write stays on the scanner so the user can retry`() {
        val port = RecordingPatchPort().apply { bindFailure = "磁盘已满" }

        patchTest(port) { translation ->
            translation.submit(PatchIntent.OpenScanner)
            advanceUntilIdle()

            translation.submit(PatchIntent.CodeScanned(scanText(), null))
            advanceUntilIdle()

            assertTrue(translation.uiState.value.scanning)
            assertEquals("磁盘已满", translation.uiState.value.message)
            assertNull(translation.uiState.value.activeUse)
        }
    }

    @Test
    fun `the gate hands out the active cycle and its archive path`() {
        val active = use()
        val port = RecordingPatchPort().apply { uses = listOf(active) }

        patchTest(port) { translation ->
            val snapshot = requireNotNull(translation.snapshot())
            assertEquals("use-1", snapshot.useId)
            assertEquals(patchId, snapshot.patchId)
            assertEquals(PatchUseState.ACTIVE, snapshot.state)
            assertFalse(snapshot.archiving)

            val lease = requireNotNull(translation.acquireLease())
            assertEquals("use-1", lease.useId)
            assertEquals(patchId, lease.patchId)
            assertEquals(active.archivePath, lease.archivePath)
        }
    }

    @Test
    fun `the gate refuses commands without an active cycle`() {
        patchTest { translation ->
            assertNull(translation.snapshot())
            assertNull(translation.acquireLease())
        }
    }

    @Test
    fun `an expired patch warns but still allows commands`() {
        val active = use(expiresOn = LocalDate.parse("2026-10-01"))
        val port = RecordingPatchPort().apply { uses = listOf(active) }

        patchTest(port) { translation ->
            assertEquals("贴片已过期，建议更换", translation.uiState.value.warning)
            assertTrue(requireNotNull(translation.snapshot()).expired)
            assertTrue(
                "产品口径：过期只提醒，不硬阻断",
                translation.acquireLease() != null
            )
        }
    }

    @Test
    fun `usage over the limit warns but still allows commands`() {
        val active = use(
            firstSyncAtMillis = 1_000_000L,
            lastDataPointAtMillis = 1_000_000L + 2 * 60 * 60_000L,
            maxUseMinutes = 60,
        )
        val port = RecordingPatchPort().apply { uses = listOf(active) }

        patchTest(port) { translation ->
            assertEquals("使用时长已超过上限，建议更换", translation.uiState.value.warning)
            assertTrue(requireNotNull(translation.snapshot()).overLimit)
            assertTrue(translation.acquireLease() != null)
        }
    }

    @Test
    fun `only the first successful time sync starts the usage clock`() {
        val port = RecordingPatchPort().apply { uses = listOf(use()) }

        patchTest(port) { translation ->
            translation.onSyncSucceeded(5_000L)
            advanceUntilIdle()
            assertEquals(5_000L, translation.uiState.value.activeUse?.firstSyncAtMillis)

            translation.onSyncSucceeded(9_000L)
            advanceUntilIdle()

            assertEquals(
                "后面对时不能改写起点",
                5_000L, translation.uiState.value.activeUse?.firstSyncAtMillis
            )
            assertEquals(
                1, port.effects.filterIsInstance<PatchEffect.RecordFirstSync>().size
            )
        }
    }

    @Test
    fun `a finished read archives into the leased cycle and refreshes the card`() {
        val port = RecordingPatchPort().apply { uses = listOf(use()) }

        patchTest(port) { translation ->
            val lease = requireNotNull(translation.acquireLease())
            translation.onDataArchived("cgm/AA_01.txt", lease, 6_000L)
            advanceUntilIdle()

            val effect = port.effects.filterIsInstance<PatchEffect.ArchiveRead>().single()
            assertEquals("use-1", effect.useId)
            assertEquals("cgm/AA_01.txt", effect.devicePath)
            assertEquals(6_000L, effect.writtenAtMillis)

            val state = translation.uiState.value
            assertFalse(state.archiving)
            assertEquals(95, state.activeUse?.archivedPoints)
        }
    }

    @Test
    fun `commands are blocked while a read is being archived`() {
        val port = RecordingPatchPort().apply {
            uses = listOf(use())
            holdArchive = true
        }

        patchTest(port) { translation ->
            val lease = requireNotNull(translation.acquireLease())
            translation.onDataArchived("cgm/AA_01.txt", lease, 6_000L)
            advanceUntilIdle()

            assertTrue(translation.uiState.value.archiving)
            assertTrue(requireNotNull(translation.snapshot()).archiving)
            assertNull("整理期间不能再取租约", translation.acquireLease())
        }
    }

    @Test
    fun `history is a backend result, not local storage`() {
        val item = historyItem()
        val port = RecordingPatchPort().apply {
            historyResult = PatchHistoryResult.Ok(listOf(item))
        }

        patchTest(port) { translation ->
            translation.submit(PatchIntent.QueryHistory("甲", "乙"))
            advanceUntilIdle()

            val effect = port.effects.filterIsInstance<PatchEffect.LoadHistory>().single()
            assertEquals("user-1", effect.query.userId)
            assertEquals("AA:01", effect.query.deviceId)
            assertEquals("甲", effect.query.fromText)
            assertEquals("乙", effect.query.toText)

            assertEquals(
                PatchHistoryState.Loaded("甲", "乙", listOf(item)),
                translation.uiState.value.history
            )
        }
    }

    @Test
    fun `an unconfigured history backend is shown as such`() {
        val port = RecordingPatchPort().apply {
            historyResult = PatchHistoryResult.NotConfigured
        }

        patchTest(port) { translation ->
            translation.submit(PatchIntent.QueryHistory("甲", "乙"))
            advanceUntilIdle()

            assertEquals(
                PatchHistoryState.NotConfigured, translation.uiState.value.history
            )
        }
    }

    @Test
    fun `expanding a cycle stores its measurement result`() {
        val result = PatchHistoryResult.Ok(emptyList())
        val port = RecordingPatchPort().apply { measurementsResult = result }

        patchTest(port) { translation ->
            translation.submit(PatchIntent.ExpandUse("use-1", "甲", "乙"))
            advanceUntilIdle()

            val effect = port.effects
                .filterIsInstance<PatchEffect.LoadMeasurements>().single()
            assertEquals("use-1", effect.useId)
            assertEquals(mapOf("use-1" to result), translation.uiState.value.measurements)
        }
    }

    @Test
    fun `manual rebuild reports partial results and reloads the cycles`() {
        val port = RecordingPatchPort().apply { uses = listOf(use()) }

        patchTest(port) { translation ->
            port.rebuildReason = "2 个测量组不完整"
            val before = port.effects.filterIsInstance<PatchEffect.RebuildArchive>().size

            translation.submit(PatchIntent.Rebuild)
            advanceUntilIdle()

            assertEquals(
                before + 1,
                port.effects.filterIsInstance<PatchEffect.RebuildArchive>().size
            )
            assertFalse(translation.uiState.value.rebuilding)
            assertEquals("2 个测量组不完整", translation.uiState.value.message)
        }
    }
}
