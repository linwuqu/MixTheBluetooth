package com.biosensor.migratedev.ui.design.home.route

import com.biosensor.migratedev.decisioncore.cgm.CgmCommandPurpose
import com.biosensor.migratedev.decisioncore.cgm.CgmReadPhase
import com.biosensor.migratedev.decisioncore.patch.PatchInfo
import com.biosensor.migratedev.decisioncore.patch.PatchUse
import com.biosensor.migratedev.decisioncore.patch.PatchUseSnapshot
import com.biosensor.migratedev.decisioncore.upload.CgmResult
import com.biosensor.migratedev.decisioncore.upload.ResultPoint
import com.biosensor.migratedev.decisioncore.upload.ResultUnit
import com.biosensor.migratedev.decisioncore.upload.UploadPhase
import com.biosensor.migratedev.translation.cgm.CgmConnectionStatus
import com.biosensor.migratedev.translation.cgm.CgmShortResult
import com.biosensor.migratedev.translation.cgm.CgmUiState
import com.biosensor.migratedev.translation.patch.PatchUiState
import com.biosensor.migratedev.ui.design.component.item.button.ActionButtonState
import com.biosensor.migratedev.ui.design.component.item.feedback.PatchBannerState
import com.biosensor.migratedev.ui.design.home.model.DeviceState
import com.biosensor.migratedev.ui.design.home.model.HomeActionKind
import com.biosensor.migratedev.ui.design.home.model.HomeBannerUi
import com.biosensor.migratedev.ui.design.home.model.HomeHeaderContent
import com.biosensor.migratedev.ui.design.home.model.HomePermissionKind
import com.biosensor.migratedev.ui.design.home.model.PatchProgressState
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeUiStateMapperTest {
    private val today = LocalDate.of(2026, 7, 15)
    private val noon = today.atTime(12, 0)
        .atZone(java.time.ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()

    private fun cgm(
        status: CgmConnectionStatus = CgmConnectionStatus.Connected,
        readPhase: CgmReadPhase = CgmReadPhase.IDLE,
        uploadPhase: UploadPhase = UploadPhase.IDLE,
        result: CgmResult? = null,
        shortRunning: Boolean = false,
        awaitingMeasurement: Boolean = false,
    ) = CgmUiState(
        readPhase = readPhase,
        readMessage = null,
        progressPoints = 0,
        roundCount = 0,
        dataLines = emptyList(),
        shortResult = null,
        shortRunning = shortRunning,
        connectionStatus = status,
        uploadPhase = uploadPhase,
        result = result,
        deviceId = "HIB592NU5415",
        awaitingMeasurement = awaitingMeasurement,
    )

    private fun patch(
        firstSyncAtMillis: Long? = noon - 60 * 60 * 1000L,
        expired: Boolean = false,
        overLimit: Boolean = false,
    ): PatchUiState {
        val info = PatchInfo(
            patchId = "PATCH123456",
            firstSyncAtMillis = firstSyncAtMillis,
            lastDataPointAtMillis = firstSyncAtMillis,
        )
        val use = PatchUse(
            info = info,
            userId = "user",
            deviceId = "HIB592NU5415",
            createdAtMillis = firstSyncAtMillis ?: noon,
        )
        val snapshot = PatchUseSnapshot(
            patchId = info.patchId,
            active = true,
            firstSyncAtMillis = info.firstSyncAtMillis,
            lastDataPointAtMillis = info.lastDataPointAtMillis,
            expired = expired,
            overLimit = overLimit,
        )
        return PatchUiState(
            activeUse = use,
            loaded = true,
            snapshot = snapshot,
        )
    }

    private fun result(vararg values: Double): CgmResult = CgmResult(
        resultId = 1,
        jobId = 1,
        datasetId = 1,
        unitCount = 1,
        pointCount = values.size,
        units = listOf(
            ResultUnit(
                unit = 1,
                title = null,
                pointCount = values.size,
                mard = 0.0,
                points = values.mapIndexed { index, value ->
                    ResultPoint(
                        index = index + 1,
                        time = index * 60,
                        rawTime = "2026-07-15 08:${"%02d".format(index * 15)}:00",
                        predicted = value,
                    )
                },
            )
        ),
    )

    @Test
    fun noPatchShowsScanPatchAction() {
        val state = HomeUiStateMapper.map(
            cgm = cgm(),
            patch = PatchUiState(loaded = true),
            nowMillis = noon,
            today = today,
        )

        assertEquals(HomeActionKind.ScanPatch, state.action.kind)
        assertEquals("扫描贴片二维码", state.action.label)
        assertEquals("设备已连接", (state.header as HomeHeaderContent.Stage).title)
        assertEquals("未绑定贴片", state.patch.statusText)
        assertEquals(DeviceState.Connected, state.device.state)
    }

    @Test
    fun boundPatchShowsUpdateWithoutFakeStartCommand() {
        val state = HomeUiStateMapper.map(
            cgm = cgm(),
            patch = patch(),
            nowMillis = noon,
            today = today,
        )

        assertEquals(HomeActionKind.Update, state.action.kind)
        assertEquals("更新数据", state.action.label)
        assertEquals("准备就绪", (state.header as HomeHeaderContent.Stage).title)
        assertTrue(state.patch.statusText.contains("使用中"))
        assertEquals(1f / 12f, state.patch.usedFraction!!, 0.001f)
        assertEquals("尚未获取读数", state.timeText)
    }

    @Test
    fun readingBuildsReadoutTrendAndUnapprovedStats() {
        val state = HomeUiStateMapper.map(
            cgm = cgm(result = result(6.2, 7.8, 6.8)),
            patch = patch(),
            nowMillis = noon,
            today = today,
        )

        val header = state.header as HomeHeaderContent.Reading
        assertEquals("6.8", header.value)
        assertEquals(3, state.trend.points.size)
        assertEquals(7.8, state.statistics.highest!!, 0.001)
        assertEquals(6.2, state.statistics.lowest!!, 0.001)
        assertNull(state.statistics.inRangePercent)
        assertNull(state.statistics.highPercent)
        assertNull(state.statistics.lowPercent)
        assertTrue(state.timeText.contains("监测时间"))
        assertEquals(HomeActionKind.Update, state.action.kind)
    }

    @Test
    fun disconnectionKeepsLastReadingAndOffersReconnect() {
        val state = HomeUiStateMapper.map(
            cgm = cgm(
                status = CgmConnectionStatus.Disconnected,
                result = result(6.2, 6.8),
            ),
            patch = patch(),
            nowMillis = noon,
            today = today,
        )

        assertEquals("6.8", (state.header as HomeHeaderContent.Reading).value)
        assertEquals(HomeActionKind.Reconnect, state.action.kind)
        assertEquals(DeviceState.Disconnected, state.device.state)
        assertTrue(state.banners.any { it is HomeBannerUi.Connection })
    }

    @Test
    fun readingInProgressShowsLoadingUpdate() {
        val state = HomeUiStateMapper.map(
            cgm = cgm(readPhase = CgmReadPhase.RECEIVING),
            patch = patch(),
            nowMillis = noon,
            today = today,
        )

        assertEquals(HomeActionKind.Update, state.action.kind)
        assertEquals(ActionButtonState.Loading, state.action.state)
        assertEquals("更新中…", state.action.label)
        assertEquals("正在获取数据", (state.header as HomeHeaderContent.Stage).title)
    }

    @Test
    fun expiredPatchOffersRescanAndBanner() {
        val state = HomeUiStateMapper.map(
            cgm = cgm(result = result(6.8)),
            patch = patch(expired = true),
            nowMillis = noon,
            today = today,
        )

        assertEquals(HomeActionKind.ScanNewPatch, state.action.kind)
        assertEquals(PatchProgressState.Expired, state.patch.state)
        assertTrue(
            state.banners.any {
                it is HomeBannerUi.Patch && it.state == PatchBannerState.Expired
            }
        )
    }

    @Test
    fun unsyncedPatchShowsTimeSyncAsTheStartAction() {
        val state = HomeUiStateMapper.map(
            cgm = cgm(),
            patch = patch(firstSyncAtMillis = null),
            nowMillis = noon,
            today = today,
        )

        assertEquals(HomeActionKind.SyncTime, state.action.kind)
        assertEquals("开始检测", state.action.label)
        assertEquals("准备就绪", (state.header as HomeHeaderContent.Stage).title)
        assertEquals("尚未开始检测", state.timeText)
    }

    @Test
    fun afterTimeSyncWaitsForMeasurementBeforeReadingCache() {
        val state = HomeUiStateMapper.map(
            cgm = cgm(awaitingMeasurement = true),
            patch = patch(),
            nowMillis = noon,
            today = today,
        )

        assertEquals(HomeActionKind.None, state.action.kind)
        assertEquals("等待测量", state.action.label)
        assertEquals(ActionButtonState.Disabled, state.action.state)
        assertEquals("对时完成", (state.header as HomeHeaderContent.Stage).title)
        assertEquals("对时完成 · 等待测量", state.timeText)
    }

    @Test
    fun failedTimeSyncOffersRetryInsteadOfSilentNothing() {
        val state = HomeUiStateMapper.map(
            cgm = cgm().copy(
                shortResult = CgmShortResult(
                    CgmCommandPurpose.SYNC_TIME, ok = false, message = "命令超时"
                )
            ),
            patch = patch(firstSyncAtMillis = null),
            nowMillis = noon,
            today = today,
        )

        assertEquals("开始检测失败", state.dialog?.title)
        assertEquals("重新对时", state.dialog?.primaryLabel)
    }

    @Test
    fun firmwareHelpTextIsNotShownAsIfItWereOurCommand() {
        val state = HomeUiStateMapper.map(
            cgm = cgm().copy(
                shortResult = CgmShortResult(
                    CgmCommandPurpose.SYNC_TIME,
                    ok = false,
                    message = "Error! Use: TIME,年,月,日,时,分,秒 / ALL / EIS / EIS2 / CA / SUMMARY / DELETE",
                )
            ),
            patch = patch(firstSyncAtMillis = null),
            nowMillis = noon,
            today = today,
        )

        val body = state.dialog?.body.orEmpty()
        assertTrue(body.contains("旧固件"))
        assertTrue("不能把设备帮助文本当命令展示", !body.contains("/ ALL"))
        assertEquals("知道了", state.dialog?.primaryLabel)
        assertNull(state.dialog?.secondaryLabel)
    }

    @Test
    fun missingCameraPermissionBecomesAnActionableBanner() {
        val state = HomeUiStateMapper.map(
            cgm = cgm(),
            patch = PatchUiState(loaded = true),
            nowMillis = noon,
            today = today,
            cameraPermissionGranted = false,
        )

        val banner = state.banners.filterIsInstance<HomeBannerUi.Permission>().single()
        assertEquals(HomePermissionKind.Camera, banner.kind)
        assertEquals("去开启", banner.actionLabel)
    }

    @Test
    fun tenOfTwelveHoursIsNearExpiry() {
        val state = HomeUiStateMapper.map(
            cgm = cgm(),
            patch = patch(firstSyncAtMillis = noon - 10 * 60 * 60 * 1000L),
            nowMillis = noon,
            today = today,
        )

        assertEquals(PatchProgressState.NearExpiry, state.patch.state)
        assertTrue(
            state.banners.any {
                it is HomeBannerUi.Patch && it.state == PatchBannerState.NearExpiry
            }
        )
    }
}
