package com.biosensor.migratedev.translation.connection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.biosensor.migratedev.decisioncore.connection.ConnectionDecisionCore
import com.biosensor.migratedev.decisioncore.connection.ConnectionEvent
import com.biosensor.migratedev.decisioncore.connection.ConnectionState
import com.biosensor.migratedev.orchestrator.WorkflowOrchestrator
import com.biosensor.migratedev.port.adapter.bluetoothport.BluetoothDeviceInfo
import com.biosensor.migratedev.port.connection.BindingSnapshot
import com.biosensor.migratedev.port.connection.ConnectionPort
import com.biosensor.migratedev.translation.Translation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ConnectionIntent {
    data object BluetoothAccessGranted : ConnectionIntent
    data object Refresh : ConnectionIntent
    data class SelectDevice(
        val deviceId: String
    ) : ConnectionIntent

    data object BecameVisible : ConnectionIntent
    data object BecameHidden : ConnectionIntent
    data object Logout : ConnectionIntent
    data object Reconnect : ConnectionIntent

    /** 从首页更换设备:断开当前设备并回到手动选择。 */
    data object ChangeDevice : ConnectionIntent

    /** 打开设备列表:停止自动连接,只认用户点选。 */
    data object OpenDeviceList : ConnectionIntent
}

enum class ConnectionPhase {
    AwaitingBluetoothAccess, Scanning, Connecting, Connected, Failed, EndingSession, LogoutReady
}

data class DeviceItemUi(
    val id: String, val name: String, val rssi: Int?, val isRemembered: Boolean
)

data class ConnectionUiState(
    val phase: ConnectionPhase,
    val devices: List<DeviceItemUi>,
    val rememberedDeviceId: String?,
    val bindingLoaded: Boolean = true,
    val autoConnect: Boolean = true,
    val failedDeviceId: String? = null,
    val isRefreshing: Boolean,
    val message: String?
)

sealed interface ConnectionOutput {
    data class Connected(val deviceId: String) : ConnectionOutput
    data class ReconnectFailed(val message: String) : ConnectionOutput
    data object LogoutRequested : ConnectionOutput
    data object Stopped : ConnectionOutput
}

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionTranslation private constructor(
    private val userId: String,
    private val port: ConnectionPort,
    private val report: (ConnectionOutput) -> Unit,
    private val monotonicMillis: () -> Long,
) : ViewModel(), Translation<ConnectionIntent, ConnectionUiState> {

    private val bluetoothAccessGranted = MutableStateFlow(false)
    private val visible = MutableStateFlow(false)
    private val scanRestart = MutableStateFlow(0)
    private val binding = MutableStateFlow<BindingSnapshot>(BindingSnapshot.Loading)
    private val devices = MutableStateFlow<List<BluetoothDeviceInfo>>(emptyList())
    private val discovered = linkedMapOf<String, SeenDevice>()
    private val scanActive = MutableStateFlow(false)
    private var logoutStarted = false
    private var reconnecting = false
    private var reconnectAttempt = 0
    private var reconnectRetryJob: Job? = null
    private val autoConnectEnabled = MutableStateFlow(true)
    private var autoConnectAttemptedFor: String? = null
    private var lastAutoConnectAtMillis = 0L

    private val orchestrator = WorkflowOrchestrator(
        initialState = ConnectionState.Idle,
        decisionCore = ConnectionDecisionCore,
        effectExecutor = port::execute,
        scope = viewModelScope,
        logTag = "Connection.Workflow",
        onTransition = ::onTransition
    )

    override val uiState: StateFlow<ConnectionUiState> = combine(
        orchestrator.state, binding, devices, scanActive, autoConnectEnabled
    ) { state, currentBinding, currentDevices, scanning, autoConnect ->
        state.toUiState(currentBinding, currentDevices, scanning, autoConnect)
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        ConnectionState.Idle.toUiState(BindingSnapshot.Loading, emptyList())
    )

    private val bindingCollection: Job = viewModelScope.launch {
        port.readBinding(userId).catch { error ->
            emit(
                BindingSnapshot.Failed(
                    error.message?.takeIf(String::isNotBlank) ?: "读取设备绑定失败"
                )
            )
        }.collect { binding.value = it }
    }

    private val scanCollection: Job = viewModelScope.launch {
        combine(
            bluetoothAccessGranted, visible, orchestrator.state, scanRestart
        ) { access, isVisible, state, restart ->
            ScanRequest(
                enabled = access && isVisible && state is ConnectionState.Scanning,
                restart = restart
            )
        }.distinctUntilChanged().collectLatest { request ->
            if (request.enabled) scanWindow()
        }
    }

    // 记住上次设备后自动连接;用户手动选设备/更换设备时退出手动模式
    private val autoConnectCollection: Job = viewModelScope.launch {
        combine(
            binding, devices, orchestrator.state
        ) { currentBinding, currentDevices, state ->
            Triple(currentBinding, currentDevices, state)
        }.collect { (currentBinding, currentDevices, state) ->
            if (!autoConnectEnabled.value || state !is ConnectionState.Scanning) return@collect
            val target = (currentBinding as? BindingSnapshot.Found)?.deviceId ?: return@collect
            if (autoConnectAttemptedFor == target) return@collect
            if (currentDevices.none { it.id == target }) return@collect
            autoConnectAttemptedFor = target
            lastAutoConnectAtMillis = monotonicMillis()
            // 自动连接只试一次;失败后停在页面上由用户手动重试,不循环轰炸
            reconnecting = false
            reconnectAttempt = 0
            orchestrator.dispatch(ConnectionEvent.ConnectRequested(target))
        }
    }

    init {
        orchestrator.dispatch(ConnectionEvent.ConnectionCreated(userId))
    }

    override fun submit(intent: ConnectionIntent) {
        when (intent) {
            ConnectionIntent.BluetoothAccessGranted -> {
                bluetoothAccessGranted.value = true
                maybeResetAutoConnect()
                orchestrator.dispatch(ConnectionEvent.BluetoothAccessGranted)
            }

            ConnectionIntent.Refresh -> {
                autoConnectAttemptedFor = null
                if (!scanActive.value) {
                    orchestrator.dispatch(ConnectionEvent.RefreshRequested)
                    scanRestart.value += 1
                }
            }

            is ConnectionIntent.SelectDevice -> {
                autoConnectEnabled.value = false
                autoConnectAttemptedFor = null
                requestConnection(intent.deviceId)
            }

            ConnectionIntent.BecameVisible -> {
                visible.value = true
                maybeResetAutoConnect()
            }
            ConnectionIntent.BecameHidden -> visible.value = false
            ConnectionIntent.Logout -> beginLogout()

            ConnectionIntent.Reconnect -> {
                if (logoutStarted) return
                when (val current = orchestrator.state.value) {
                    is ConnectionState.Connected -> {
                        reconnecting = true
                        reconnectAttempt = 0
                        reconnectRetryJob?.cancel()
                        orchestrator.dispatch(ConnectionEvent.DeviceDisconnected)
                    }
                    is ConnectionState.ConnectionFailed -> {
                        reconnecting = true
                        reconnectAttempt = 0
                        requestReconnect(current.deviceId)
                    }
                    else -> Unit
                }
            }

            ConnectionIntent.ChangeDevice -> {
                autoConnectEnabled.value = false
                autoConnectAttemptedFor = null
                reconnecting = false
                reconnectAttempt = 0
                reconnectRetryJob?.cancel()
                orchestrator.dispatch(ConnectionEvent.ChangeDeviceRequested)
            }

            ConnectionIntent.OpenDeviceList -> {
                autoConnectEnabled.value = false
                autoConnectAttemptedFor = null
                // 进入设备页立即补一轮扫描(上一轮 15s 窗口可能已经结束)
                if (!scanActive.value) {
                    orchestrator.dispatch(ConnectionEvent.RefreshRequested)
                    scanRestart.value += 1
                }
            }
        }
    }

    override fun onCleared() {
        bindingCollection.cancel()
        scanCollection.cancel()
        autoConnectCollection.cancel()
        reconnectRetryJob?.cancel()
        orchestrator.close()
    }

    private suspend fun scanWindow() {
        // 保留上一轮结果直到本轮刷新,避免选中设备在补扫瞬间消失
        scanActive.value = true
        try {
            withTimeoutOrNull(SCAN_WINDOW_MILLIS) {
                val publishJob = launch {
                    while (true) {
                        delay(SCAN_UI_REFRESH_INTERVAL_MILLIS)
                        publishDevices()
                    }
                }
                try {
                    port.scanDevices().catch { error ->
                        orchestrator.dispatch(ConnectionEvent.ScanFailed(
                            error.message?.takeIf(String::isNotBlank) ?: "蓝牙扫描失败"
                        ))
                    }.collect { device ->
                        discovered[device.id] = SeenDevice(device, monotonicMillis())
                    }
                } finally {
                    publishJob.cancel()
                }
            }
        } finally {
            publishDevices()
            scanActive.value = false
        }
    }

    private fun publishDevices() {
        val cutoff = monotonicMillis() - DEVICE_STALE_MILLIS
        discovered.values.removeAll { it.seenAtMillis <= cutoff }
        devices.value = discovered.values.map { it.device }
    }

    private fun requestConnection(deviceId: String) {
        if (logoutStarted) return
        if (deviceId !in discovered) return
        orchestrator.dispatch(ConnectionEvent.ConnectRequested(deviceId))
    }

    private fun beginLogout() {
        if (logoutStarted) return
        logoutStarted = true
        report(ConnectionOutput.LogoutRequested)
        viewModelScope.launch {
            scanCollection.cancelAndJoin()
            orchestrator.dispatch(ConnectionEvent.LogoutRequested)
        }
    }

    private fun onTransition(
        previous: ConnectionState, event: ConnectionEvent, current: ConnectionState
    ) {
        if (event is ConnectionEvent.BindingSaved) {
            binding.value = BindingSnapshot.Found(event.deviceId)
        }
        if (previous != ConnectionState.LogoutReady && current == ConnectionState.LogoutReady) {
            report(ConnectionOutput.Stopped)
        }
        if (previous !is ConnectionState.Connected && current is ConnectionState.Connected) {
            reconnectRetryJob?.cancel()
            reconnecting = false
            reconnectAttempt = 0
            report(ConnectionOutput.Connected(current.device.id))
        }
        if (previous is ConnectionState.Connected && current is ConnectionState.ConnectionFailed) {
            if (!logoutStarted) {
                reconnecting = true
                reconnectAttempt = 0
                requestReconnect(current.deviceId)
            }
        }
        if (previous is ConnectionState.Connecting &&
            current is ConnectionState.ConnectionFailed && reconnecting
        ) {
            if (reconnectAttempt < RECONNECT_ATTEMPT_LIMIT && !logoutStarted) {
                reconnectRetryJob?.cancel()
                reconnectRetryJob = viewModelScope.launch {
                    delay(RECONNECT_RETRY_DELAY_MILLIS)
                    val latest = orchestrator.state.value
                    if (reconnecting && latest is ConnectionState.ConnectionFailed &&
                        latest.deviceId == current.deviceId
                    ) {
                        requestReconnect(current.deviceId)
                    }
                }
            } else {
                reconnecting = false
                reconnectRetryJob = null
                report(ConnectionOutput.ReconnectFailed(current.message))
            }
        }
    }

    private fun maybeResetAutoConnect() {
        if (!autoConnectEnabled.value) return
        val elapsed = monotonicMillis() - lastAutoConnectAtMillis
        if (lastAutoConnectAtMillis == 0L || elapsed >= AUTO_RECONNECT_INTERVAL_MILLIS) {
            autoConnectAttemptedFor = null
        }
    }

    private fun requestReconnect(deviceId: String) {
        if (!reconnecting || logoutStarted) return
        reconnectAttempt += 1
        orchestrator.dispatch(
            ConnectionEvent.ConnectRequested(deviceId, RECONNECT_CONNECT_TIMEOUT_MILLIS)
        )
    }

    private data class SeenDevice(val device: BluetoothDeviceInfo, val seenAtMillis: Long)

    private data class ScanRequest(
        val enabled: Boolean, val restart: Int
    )

    companion object {
        private const val RECONNECT_ATTEMPT_LIMIT = 3
        private const val RECONNECT_RETRY_DELAY_MILLIS = 1_500L
        private const val AUTO_RECONNECT_INTERVAL_MILLIS = 30_000L

        private const val SCAN_WINDOW_MILLIS = 15_000L
        private const val DEVICE_STALE_MILLIS = 30_000L
        private const val SCAN_UI_REFRESH_INTERVAL_MILLIS = 150L

        private const val RECONNECT_CONNECT_TIMEOUT_MILLIS = 5_000L

        fun factory(
            userId: String, port: ConnectionPort, report: (ConnectionOutput) -> Unit = {}
        ): ViewModelProvider.Factory = factory(userId, port, report) { System.nanoTime() / 1_000_000 }

        internal fun factory(
            userId: String, port: ConnectionPort, report: (ConnectionOutput) -> Unit,
            monotonicMillis: () -> Long,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(
                modelClass: Class<T>
            ): T {
                require(
                    modelClass.isAssignableFrom(ConnectionTranslation::class.java)
                )
                return ConnectionTranslation(userId, port, report, monotonicMillis) as T
            }
        }
    }
}

private fun ConnectionState.toUiState(
    binding: BindingSnapshot,
    scannedDevices: List<BluetoothDeviceInfo>,
    scanning: Boolean = false,
    autoConnect: Boolean = true,
): ConnectionUiState {
    val remembered = (binding as? BindingSnapshot.Found)?.deviceId
    val visibleDevices = when (this) {
        is ConnectionState.Scanning, is ConnectionState.Connecting, is ConnectionState.ConnectionFailed -> scannedDevices

        is ConnectionState.Connected -> listOf(device)
        else -> emptyList()
    }
    val stateMessage = when (this) {
        is ConnectionState.Scanning -> message
        is ConnectionState.Connected -> bindingMessage
        is ConnectionState.ConnectionFailed -> message
        else -> null
    }
    val bindingMessage = (binding as? BindingSnapshot.Failed)?.message
    return ConnectionUiState(
        phase = when (this) {
            ConnectionState.Idle, is ConnectionState.AwaitingBluetoothAccess -> ConnectionPhase.AwaitingBluetoothAccess

            is ConnectionState.Scanning -> ConnectionPhase.Scanning
            is ConnectionState.Connecting -> ConnectionPhase.Connecting
            is ConnectionState.Connected -> ConnectionPhase.Connected
            is ConnectionState.ConnectionFailed -> ConnectionPhase.Failed
            ConnectionState.EndingSession -> ConnectionPhase.EndingSession
            ConnectionState.LogoutReady -> ConnectionPhase.LogoutReady
        },
        devices = visibleDevices.sortedWith(compareByDescending<BluetoothDeviceInfo> { it.id == remembered }.thenByDescending {
            it.rssi ?: Int.MIN_VALUE
        }.thenBy { it.name ?: it.id }).map {
            DeviceItemUi(
                id = it.id,
                name = it.name ?: it.id,
                rssi = it.rssi,
                isRemembered = it.id == remembered
            )
        },
        rememberedDeviceId = remembered,
        bindingLoaded = binding !is BindingSnapshot.Loading,
        autoConnect = autoConnect,
        failedDeviceId = (this as? ConnectionState.ConnectionFailed)?.deviceId,
        isRefreshing = this is ConnectionState.Scanning && scanning,
        message = stateMessage ?: bindingMessage
    )
}
