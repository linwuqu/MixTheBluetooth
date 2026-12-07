package com.biosensor.migratedev.translation.connection

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.biosensor.migratedev.decisioncore.connection.ConnectionEffect
import com.biosensor.migratedev.decisioncore.connection.ConnectionEvent
import com.biosensor.migratedev.decisioncore.connection.DEFAULT_CONNECT_TIMEOUT_MILLIS
import com.biosensor.migratedev.port.adapter.bluetoothport.BluetoothDeviceInfo
import com.biosensor.migratedev.port.connection.BindingSnapshot
import com.biosensor.migratedev.port.connection.ConnectionPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionTranslationTest {

    @Test
    fun `logout reports request before resources are stopped`() =
        runTest {
            Dispatchers.setMain(
                StandardTestDispatcher(testScheduler)
            )
            val store = ViewModelStore()
            val outputs = mutableListOf<ConnectionOutput>()
            val port = RecordingConnectionPort()
            try {
                val translation = ViewModelProvider(
                    store,
                    ConnectionTranslation.factory(
                        userId = "user-1",
                        port = port,
                        report = outputs::add
                    )
                )[ConnectionTranslation::class.java]
                advanceTimeBy(200)

                translation.submit(ConnectionIntent.BecameVisible)
                translation.submit(
                    ConnectionIntent.BluetoothAccessGranted
                )
                advanceTimeBy(200)

                translation.submit(ConnectionIntent.Logout)
                advanceTimeBy(200)

                assertEquals(
                    listOf(
                        ConnectionOutput.LogoutRequested,
                        ConnectionOutput.Stopped
                    ),
                    outputs
                )
                assertEquals(1, port.scanStops)
            } finally {
                store.clear()
                advanceTimeBy(200)
                Dispatchers.resetMain()
            }
        }

    @Test
    fun `access starts binding and visible scan collection`() =
        runTest {
            Dispatchers.setMain(
                StandardTestDispatcher(testScheduler)
            )
            val store = ViewModelStore()
            val port = RecordingConnectionPort()
            try {
                val translation = ViewModelProvider(
                    store,
                    ConnectionTranslation.factory(
                        userId = "user-1",
                        port = port
                    )
                )[ConnectionTranslation::class.java]
                advanceTimeBy(200)

                assertEquals(
                    ConnectionPhase.AwaitingBluetoothAccess,
                    translation.uiState.value.phase
                )
                assertEquals(emptyList<ConnectionEffect>(), port.commands)
                assertEquals(listOf("user-1"), port.bindingUsers)

                translation.submit(
                    ConnectionIntent.BecameVisible
                )
                translation.submit(
                    ConnectionIntent.BluetoothAccessGranted
                )
                advanceTimeBy(200)

                assertEquals(
                    ConnectionPhase.Scanning,
                    translation.uiState.value.phase
                )
                assertEquals(emptyList<ConnectionEffect>(), port.commands)
                assertEquals(1, port.scanCollections)
            } finally {
                store.clear()
                advanceTimeBy(200)
                Dispatchers.resetMain()
            }
        }

    /** 绑定记忆后,扫描到上次设备即自动连接;不再让用户从列表里再选一次。 */
    @Test
    fun `binding and scan streams auto connect the remembered device`() =
        runTest {
            Dispatchers.setMain(
                StandardTestDispatcher(testScheduler)
            )
            val store = ViewModelStore()
            val port = RecordingConnectionPort()
            val device = BluetoothDeviceInfo(
                id = "AA:BB:CC:DD:EE:FF",
                name = "BT24-S",
                isBle = true,
                rssi = -40
            )
            try {
                val translation = ViewModelProvider(
                    store,
                    ConnectionTranslation.factory(
                        userId = "user-1",
                        port = port
                    )
                )[ConnectionTranslation::class.java]

                translation.submit(ConnectionIntent.BecameVisible)
                translation.submit(
                    ConnectionIntent.BluetoothAccessGranted
                )
                advanceTimeBy(200)

                port.devices.emit(device)
                advanceTimeBy(200)
                port.binding.value = BindingSnapshot.Found(device.id)
                advanceTimeBy(200)

                assertEquals(
                    listOf(ConnectionEffect.ConnectDevice(device.id)),
                    port.commands
                )
                assertEquals(
                    ConnectionPhase.Connecting,
                    translation.uiState.value.phase
                )
            } finally {
                store.clear()
                advanceTimeBy(200)
                Dispatchers.resetMain()
            }
        }

    @Test
    fun `auto connect waits for the remembered device, not the first BT24`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val store = ViewModelStore()
            val port = RecordingConnectionPort()
            val remembered = BluetoothDeviceInfo(
                id = "AA:BB:CC:DD:EE:FF", name = "BT24-S", isBle = true, rssi = -40
            )
            val other = BluetoothDeviceInfo(
                id = "11:22:33:44:55:66", name = "BT24-M", isBle = true, rssi = -30
            )
            try {
                val translation = ViewModelProvider(
                    store,
                    ConnectionTranslation.factory(userId = "user-1", port = port)
                )[ConnectionTranslation::class.java]
                translation.submit(ConnectionIntent.BecameVisible)
                translation.submit(ConnectionIntent.BluetoothAccessGranted)
                advanceTimeBy(200)
                port.binding.value = BindingSnapshot.Found(remembered.id)
                advanceTimeBy(200)

                port.devices.emit(other)
                advanceTimeBy(200)
                assertEquals(emptyList<ConnectionEffect>(), port.commands)

                port.devices.emit(remembered)
                advanceTimeBy(200)
                assertEquals(
                    listOf(ConnectionEffect.ConnectDevice(remembered.id)),
                    port.commands
                )
            } finally {
                store.clear()
                advanceTimeBy(200)
                Dispatchers.resetMain()
            }
        }

    @Test
    fun `remembered device is listed first and marked as last connected`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        val port = RecordingConnectionPort()
        val remembered = BluetoothDeviceInfo(
            id = "AA:BB:CC:DD:EE:FF", name = "BT24-S", isBle = true, rssi = -80
        )
        val other = BluetoothDeviceInfo(
            id = "11:22:33:44:55:66", name = "BT24-M", isBle = true, rssi = -40
        )
        try {
            val translation = ViewModelProvider(
                store,
                ConnectionTranslation.factory(userId = "user-1", port = port)
            )[ConnectionTranslation::class.java]

            translation.submit(ConnectionIntent.BecameVisible)
            translation.submit(ConnectionIntent.BluetoothAccessGranted)
            advanceTimeBy(200)
            port.binding.value = BindingSnapshot.Found(remembered.id)
            advanceTimeBy(200)

            // 信号更弱也排第一:上次连接是主排序键,信号强度只在其后
            port.devices.emit(remembered)
            port.devices.emit(other)
            advanceTimeBy(200)

            val devices = translation.uiState.value.devices
            assertEquals(
                listOf(remembered.id, other.id),
                devices.map { it.id }
            )
            assertEquals(true, devices[0].isRemembered)
            assertEquals(false, devices[1].isRemembered)
            assertEquals(
                listOf(ConnectionEffect.ConnectDevice(remembered.id)),
                port.commands
            )
        } finally {
            store.clear()
            advanceTimeBy(200)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `manual selection uses the same connection command`() = runTest {
        Dispatchers.setMain(
            StandardTestDispatcher(testScheduler)
        )
        val store = ViewModelStore()
        val port = RecordingConnectionPort()
        val device = BluetoothDeviceInfo(
            id = "AA:BB:CC:DD:EE:FF",
            name = "BT24-S",
            isBle = true,
            rssi = -40
        )
        try {
            val translation = ViewModelProvider(
                store,
                ConnectionTranslation.factory(
                    userId = "user-1",
                    port = port
                )
            )[ConnectionTranslation::class.java]

            translation.submit(ConnectionIntent.BecameVisible)
            translation.submit(ConnectionIntent.BluetoothAccessGranted)
            advanceTimeBy(200)
            port.devices.emit(device)
            advanceTimeBy(200)

            translation.submit(ConnectionIntent.SelectDevice(device.id))
            advanceTimeBy(200)

            assertEquals(
                listOf(ConnectionEffect.ConnectDevice(device.id)),
                port.commands
            )
        } finally {
            store.clear()
            advanceTimeBy(200)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `hidden cancels scan and visible starts one new collection`() =
        runTest {
            Dispatchers.setMain(
                StandardTestDispatcher(testScheduler)
            )
            val store = ViewModelStore()
            val port = RecordingConnectionPort()
            try {
                val translation = ViewModelProvider(
                    store,
                    ConnectionTranslation.factory(
                        userId = "user-1",
                        port = port
                    )
                )[ConnectionTranslation::class.java]

                translation.submit(ConnectionIntent.BecameVisible)
                translation.submit(
                    ConnectionIntent.BluetoothAccessGranted
                )
                advanceTimeBy(200)
                assertEquals(1, port.scanCollections)

                port.devices.emit(
                    BluetoothDeviceInfo(
                        id = "AA:BB:CC:DD:EE:FF",
                        name = "BT24-S",
                        isBle = true,
                        rssi = -40
                    )
                )
                advanceTimeBy(200)
                assertEquals(1, translation.uiState.value.devices.size)

                translation.submit(ConnectionIntent.BecameHidden)
                advanceTimeBy(200)
                assertEquals(1, port.scanStops)

                translation.submit(ConnectionIntent.BecameVisible)
                advanceTimeBy(200)
                assertEquals(2, port.scanCollections)
                // 回前台补扫时保留上一轮设备,避免列表闪烁/选中项丢失
                assertEquals(1, translation.uiState.value.devices.size)
            } finally {
                store.clear()
                advanceTimeBy(200)
                Dispatchers.resetMain()
            }
        }

    @Test
    fun `connection success reports Connected with device id`() = runTest {
        Dispatchers.setMain(
            StandardTestDispatcher(testScheduler)
        )
        val store = ViewModelStore()
        val outputs = mutableListOf<ConnectionOutput>()
        val port = RecordingConnectionPort()
        val device = BluetoothDeviceInfo(
            id = "AA:BB:CC:DD:EE:FF",
            name = "BT24-S",
            isBle = true,
            rssi = -40
        )
        port.executeResults = { effect ->
            when (effect) {
                is ConnectionEffect.ConnectDevice ->
                    flowOf(ConnectionEvent.DeviceConnected(device))

                else -> emptyFlow()
            }
        }
        try {
            val translation = ViewModelProvider(
                store,
                ConnectionTranslation.factory(
                    userId = "user-1",
                    port = port,
                    report = outputs::add
                )
            )[ConnectionTranslation::class.java]

            translation.submit(ConnectionIntent.BecameVisible)
            translation.submit(ConnectionIntent.BluetoothAccessGranted)
            advanceTimeBy(200)
            port.devices.emit(device)
            advanceTimeBy(200)

            translation.submit(ConnectionIntent.SelectDevice(device.id))
            advanceTimeBy(200)

            assertEquals(
                ConnectionPhase.Connected,
                translation.uiState.value.phase
            )
            assertEquals(
                listOf(ConnectionOutput.Connected(device.id)),
                outputs
            )
        } finally {
            store.clear()
            advanceTimeBy(200)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `reconnect retries while device is restarting and eventually succeeds`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        val outputs = mutableListOf<ConnectionOutput>()
        val port = RecordingConnectionPort()
        val device = BluetoothDeviceInfo(
            id = "AA:BB:CC:DD:EE:FF", name = "BT24-S", isBle = true, rssi = -40
        )
        var connectCount = 0
        port.executeResults = { effect ->
            when (effect) {
                is ConnectionEffect.ConnectDevice -> {
                    connectCount += 1
                    // 初次连接成功；掉线后前两次设备尚未恢复广播，第三次重连成功。
                    if (connectCount == 1 || connectCount == 4) {
                        flowOf(ConnectionEvent.DeviceConnected(device))
                    } else {
                        flowOf(ConnectionEvent.DeviceConnectFailed("设备尚未就绪"))
                    }
                }
                else -> emptyFlow()
            }
        }
        try {
            val translation = ViewModelProvider(
                store,
                ConnectionTranslation.factory("user-1", port, outputs::add)
            )[ConnectionTranslation::class.java]
            translation.submit(ConnectionIntent.BecameVisible)
            translation.submit(ConnectionIntent.BluetoothAccessGranted)
            advanceTimeBy(200)
            port.devices.emit(device)
            advanceTimeBy(200)
            translation.submit(ConnectionIntent.SelectDevice(device.id))
            advanceTimeBy(200)

            translation.submit(ConnectionIntent.Reconnect)
            advanceUntilIdle()

            assertEquals(4, connectCount)
            assertEquals(ConnectionPhase.Connected, translation.uiState.value.phase)
            assertEquals(
                listOf(
                    ConnectionOutput.Connected(device.id),
                    ConnectionOutput.Connected(device.id)
                ),
                outputs
            )
        } finally {
            store.clear()
            advanceTimeBy(200)
            Dispatchers.resetMain()
        }
    }

    /**
     * 重连用短超时。实测:掉线后第一次重连常落在设备还没恢复广播的窗口里,
     * 若沿用首次连接的 15s 上限,一轮就会白等 15s,整个阶梯慢三倍(180928 → 8s)。
     */
    @Test
    fun `reconnect uses a shorter connect timeout than the first connect`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        val port = RecordingConnectionPort()
        val device = BluetoothDeviceInfo(
            id = "AA:BB:CC:DD:EE:FF", name = "BT24-S", isBle = true, rssi = -40
        )
        val timeouts = mutableListOf<Long>()
        port.executeResults = { effect ->
            when (effect) {
                is ConnectionEffect.ConnectDevice -> {
                    timeouts += effect.timeoutMillis
                    flowOf(ConnectionEvent.DeviceConnected(device))
                }
                else -> emptyFlow()
            }
        }
        try {
            val translation = ViewModelProvider(
                store,
                ConnectionTranslation.factory("user-1", port, {})
            )[ConnectionTranslation::class.java]
            translation.submit(ConnectionIntent.BecameVisible)
            translation.submit(ConnectionIntent.BluetoothAccessGranted)
            advanceTimeBy(200)
            port.devices.emit(device)
            advanceTimeBy(200)
            translation.submit(ConnectionIntent.SelectDevice(device.id))
            advanceTimeBy(200)

            translation.submit(ConnectionIntent.Reconnect)
            advanceUntilIdle()

            assertEquals(2, timeouts.size)
            assertEquals(DEFAULT_CONNECT_TIMEOUT_MILLIS, timeouts[0])
            assertTrue(
                "重连应短于首次连接,实际 ${timeouts[1]}ms",
                timeouts[1] < DEFAULT_CONNECT_TIMEOUT_MILLIS
            )
        } finally {
            store.clear()
            advanceTimeBy(200)
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `scan keeps devices across refreshes and expires them after thirty seconds`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val store = ViewModelStore()
            val port = RecordingConnectionPort()
            val first = BluetoothDeviceInfo("AA:01", "BT24-S", isBle = true, rssi = -40)
            val late = BluetoothDeviceInfo("BB:02", "BT24-M", isBle = true, rssi = -60)
            try {
                val translation = ViewModelProvider(
                    store,
                    ConnectionTranslation.factory("user-1", port, {}) { testScheduler.currentTime }
                )[ConnectionTranslation::class.java]

                translation.submit(ConnectionIntent.BecameVisible)
                translation.submit(ConnectionIntent.BluetoothAccessGranted)
                runCurrent()
                assertTrue(translation.uiState.value.isRefreshing)
                port.devices.emit(first)
                advanceTimeBy(200)
                assertEquals(-40, translation.uiState.value.devices.single().rssi)

                translation.submit(ConnectionIntent.Refresh)
                port.devices.emit(first.copy(rssi = -72))
                advanceTimeBy(200)
                assertEquals(-72, translation.uiState.value.devices.single().rssi)
                assertEquals(1, port.scanCollections)

                advanceTimeBy(6_000)
                assertEquals(first.id, translation.uiState.value.devices.single().id)
                port.devices.emit(late)
                advanceTimeBy(200)
                assertEquals(
                    setOf(first.id, late.id),
                    translation.uiState.value.devices.map { it.id }.toSet()
                )

                advanceTimeBy(8_800)
                runCurrent()
                assertTrue(testScheduler.currentTime >= 15_000L)
                assertEquals(false, translation.uiState.value.isRefreshing)
                assertEquals(1, port.scanStops)
                assertEquals(
                    setOf(first.id, late.id),
                    translation.uiState.value.devices.map { it.id }.toSet()
                )

                advanceTimeBy(10_000)
                assertEquals(1, port.scanCollections)
                translation.submit(ConnectionIntent.Refresh)
                runCurrent()
                assertEquals(2, port.scanCollections)
                assertTrue(translation.uiState.value.isRefreshing)
                assertEquals(
                    "补扫不能清空已展示的设备",
                    setOf(first.id, late.id),
                    translation.uiState.value.devices.map { it.id }.toSet()
                )

                advanceTimeBy(6_000)
                assertEquals("超过 30s 未见应移除", late.id, translation.uiState.value.devices.single().id)
            } finally {
                store.clear()
                runCurrent()
                Dispatchers.resetMain()
            }
        }

    private class RecordingConnectionPort : ConnectionPort {
        val commands = mutableListOf<ConnectionEffect>()
        val binding = MutableStateFlow<BindingSnapshot>(BindingSnapshot.Missing)
        val bindingUsers = mutableListOf<String>()
        val devices =
            MutableSharedFlow<BluetoothDeviceInfo>(
                extraBufferCapacity = 8
            )
        var scanCollections = 0
        var scanStops = 0
        var executeResults: (ConnectionEffect) -> Flow<ConnectionEvent> = { emptyFlow() }

        override fun readBinding(
            userId: String
        ): Flow<BindingSnapshot> = flow {
            bindingUsers += userId
            emitAll(binding)
        }

        override fun scanDevices():
            Flow<BluetoothDeviceInfo> = flow {
            scanCollections += 1
            try {
                emitAll(devices)
            } finally {
                scanStops += 1
            }
        }

        override fun execute(
            effect: ConnectionEffect
        ): Flow<ConnectionEvent> {
            commands += effect
            return executeResults(effect)
        }
    }
}
