package com.biosensor.migratedev.ui.connection

import com.biosensor.migratedev.translation.connection.ConnectionPhase
import com.biosensor.migratedev.translation.connection.ConnectionUiState
import com.biosensor.migratedev.ui.design.home.model.HomeBannerUi
import com.biosensor.migratedev.ui.design.home.model.HomeGuideAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionHomeMapperTest {

    private fun state(
        phase: ConnectionPhase = ConnectionPhase.Scanning,
        remembered: String? = "AA:01",
        bindingLoaded: Boolean = true,
        autoConnect: Boolean = true,
        refreshing: Boolean = false,
    ) = ConnectionUiState(
        phase = phase,
        devices = emptyList(),
        rememberedDeviceId = remembered,
        bindingLoaded = bindingLoaded,
        autoConnect = autoConnect,
        isRefreshing = refreshing,
        message = null,
    )

    @Test
    fun missingBluetoothPermissionAsksForAccess() {
        val mapped = ConnectionHomeMapper.map(
            state(phase = ConnectionPhase.AwaitingBluetoothAccess),
            bluetoothReady = false,
        )

        assertEquals(ConnectionHomeAction.RequestAccess, mapped.action)
        val banner = mapped.home.banners.filterIsInstance<HomeBannerUi.Permission>().single()
        assertEquals("去开启", banner.actionLabel)
    }

    @Test
    fun rememberedDeviceScansAutomatically() {
        val mapped = ConnectionHomeMapper.map(
            state(phase = ConnectionPhase.Scanning, refreshing = true),
            bluetoothReady = true,
        )

        assertEquals(ConnectionHomeAction.None, mapped.action)
        assertTrue(mapped.home.banners.any { it is HomeBannerUi.Connection })
    }

    @Test
    fun firstBindingOpensTheDeviceList() {
        val mapped = ConnectionHomeMapper.map(
            state(phase = ConnectionPhase.Scanning, remembered = null),
            bluetoothReady = true,
        )

        assertEquals(ConnectionHomeAction.OpenDeviceList, mapped.action)
    }

    @Test
    fun manualModeNeverAutoConnectsTheRememberedDevice() {
        val mapped = ConnectionHomeMapper.map(
            state(
                phase = ConnectionPhase.Scanning,
                remembered = "AA:01",
                autoConnect = false,
            ),
            bluetoothReady = true,
        )

        assertEquals(ConnectionHomeAction.OpenDeviceList, mapped.action)
        val guide = mapped.home.banners.filterIsInstance<HomeBannerUi.Guide>().single()
        assertEquals(HomeGuideAction.OpenDeviceList, guide.action)
    }
}
