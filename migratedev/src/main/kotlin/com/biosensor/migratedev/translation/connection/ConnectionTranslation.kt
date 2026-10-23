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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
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
    /**
     * 内部信号(非 UI):断线自动重连,Root 转发(Cgm 域上报)。
     * 消费权转移后连接域听不到断线事件——断线由命令期消费者(Cgm 命令 flow)发现,
     * 经 Root 转回驱动重连(实测 2026-08-07:svc bluetooth disable 仅 Cgm.Read 收到断线)。
     */
    data object Reconnect : ConnectionIntent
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
    val isRefreshing: Boolean,
    val message: String?
)

sealed interface ConnectionOutput {
    /** 连接成功(架构 07 §10.4):Root 据此进入 Cgm 页面。 */
    data class Connected(val deviceId: String) : ConnectionOutput
    /** 重连失败:Root 转发 Cgm 域,闭环终止(不再悬挂)。 */
    data class ReconnectFailed(val message: String) : ConnectionOutput
    data object LogoutRequested : ConnectionOutput
    data object Stopped : ConnectionOutput
}

/**
 * ConnectionTranslation 是蓝牙扫描和连接部分的重要枢纽
 * 除了负责翻译层的本职工作建立 Orchestrator 外
 * 还负责了三个协程任务的管理
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionTranslation private constructor(
    private val userId: String,
    private val port: ConnectionPort,
    private val report: (ConnectionOutput) -> Unit
) : ViewModel(), Translation<ConnectionIntent, ConnectionUiState> {

    private val bluetoothAccessGranted = MutableStateFlow(false)
    private val visible = MutableStateFlow(false)
    private val scanRestart = MutableStateFlow(0)
    private val binding = MutableStateFlow<BindingSnapshot>(BindingSnapshot.Loading)
    private val devices = MutableStateFlow<List<BluetoothDeviceInfo>>(emptyList())
    private val discovered = linkedMapOf<String, BluetoothDeviceInfo>()
    /** 扫描回调合并信号:SDK 对每个广告包都回调一次,列表只需按固定节奏取快照。 */
    private val scanUiTicks = Channel<Unit>(Channel.CONFLATED)
    private var scanActive = false
    private var logoutStarted = false
    /** 断线重连进行中(Reconnect intent 置位,Connected/Failed 复位):用于区分初次连接失败与重连失败。 */
    private var reconnecting = false
    private var reconnectAttempt = 0
    private var reconnectRetryJob: Job? = null

    private val orchestrator = WorkflowOrchestrator(
        initialState = ConnectionState.Idle,
        decisionCore = ConnectionDecisionCore,
        effectExecutor = port::execute,
        scope = viewModelScope,
        logTag = "Connection.Workflow",
        onTransition = ::onTransition
    )

    override val uiState: StateFlow<ConnectionUiState> = combine(
        orchestrator.state, binding, devices
    ) { state, currentBinding, currentDevices ->
        state.toUiState(currentBinding, currentDevices)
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
        }.distinctUntilChanged().flatMapLatest { request ->
            if (request.enabled) scanFlow() else emptyFlow()
        }.collect { device ->
            // 同一设备的信息没变就不必再刷新:一台设备每秒会广播好几次
            if (discovered[device.id] == device) return@collect
            discovered[device.id] = device
            scanUiTicks.trySend(Unit)
        }
    }

    /**
     * 扫描开始/刷新时回调很密(每台设备每秒多次广告),逐条 setState 会在主线程连续重组列表,
     * 这正是刚开始扫描时掉帧的来源。这里合并成固定节奏的快照刷新:中间只保留最新状态,
     * 列表晚 150ms 出现,换来的是一帧只重组一次。
     */
    private val scanUiCollection: Job = viewModelScope.launch {
        while (true) {
            scanUiTicks.receive()
            devices.value = discovered.values.toList()
            delay(SCAN_UI_REFRESH_INTERVAL_MILLIS)
        }
    }

    init {
        orchestrator.dispatch(ConnectionEvent.ConnectionCreated(userId))
    }

    override fun submit(intent: ConnectionIntent) {
        when (intent) {
            ConnectionIntent.BluetoothAccessGranted -> {
                bluetoothAccessGranted.value = true
                orchestrator.dispatch(ConnectionEvent.BluetoothAccessGranted)
            }

            ConnectionIntent.Refresh -> {
                clearDevices()
                orchestrator.dispatch(ConnectionEvent.RefreshRequested)
                if (!scanActive) scanRestart.value += 1
            }

            // 扫描到的设备不自动连接:由用户点选,避免多台 BT24 时连到上次那台
            is ConnectionIntent.SelectDevice -> requestConnection(intent.deviceId)

            ConnectionIntent.BecameVisible -> visible.value = true
            ConnectionIntent.BecameHidden -> visible.value = false
            ConnectionIntent.Logout -> beginLogout()

            // 内部信号:断线自动重连。连接域状态可能仍是 Connected(消费权转移,没收到断线)——
            // 先补断线信号让状态机进入 ConnectionFailed(onTransition 自动重连),或直接重连(已是失败态)
            ConnectionIntent.Reconnect -> {
                if (logoutStarted) return
                when (val current = orchestrator.state.value) {
                    is ConnectionState.Connected -> {
                        reconnecting = true
                        reconnectAttempt = 0
                        reconnectRetryJob?.cancel()
                        orchestrator.dispatch(ConnectionEvent.DeviceDisconnected)
                        // 顺序入队:DeviceDisconnected(Connected → ConnectionFailed)先处理,
                        // onTransition 检到"Connected → ConnectionFailed"自动重连
                    }
                    is ConnectionState.ConnectionFailed -> {
                        reconnecting = true
                        reconnectAttempt = 0
                        requestReconnect(current.deviceId)
                    }
                    else -> Unit
                }
            }
        }
    }

    override fun onCleared() {
        bindingCollection.cancel()
        scanCollection.cancel()
        scanUiCollection.cancel()
        scanUiTicks.close()
        reconnectRetryJob?.cancel()
        orchestrator.close()
    }

    private fun scanFlow(): Flow<BluetoothDeviceInfo> = port.scanDevices().onStart {
        clearDevices()
        scanActive = true
    }.onCompletion {
        scanActive = false
    }.catch { error ->
        orchestrator.dispatch(
            ConnectionEvent.ScanFailed(
                error.message?.takeIf(String::isNotBlank) ?: "蓝牙扫描失败"
            )
        )
    }

    private fun requestConnection(deviceId: String) {
        if (logoutStarted) return
        // 只接受扫描表里的设备:防止点到已经消失的旧条目
        if (deviceId !in discovered) return
        orchestrator.dispatch(ConnectionEvent.ConnectRequested(deviceId))
    }

    private fun clearDevices() {
        discovered.clear()
        devices.value = emptyList()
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
        // 进入 Connected(含断线重连成功)→ 上报,Root 进入 Cgm 页面
        if (previous !is ConnectionState.Connected && current is ConnectionState.Connected) {
            reconnectRetryJob?.cancel()
            reconnecting = false
            reconnectAttempt = 0
            report(ConnectionOutput.Connected(current.device.id))
        }
        // 断线(Connected → ConnectionFailed)→ 默认自动重连,不静默失败:
        // 覆盖两条路径——连接域自己收到断线(主动断开/连接期消费者存活),或 Reconnect intent
        // 补发的断线信号(消费权转移后 Cgm 域上报,见 submit)。重连走 requestReconnect,
        // 不经过 requestConnection 的“必须在扫描表里”守卫:设备可能已不在 discovered。
        if (previous is ConnectionState.Connected && current is ConnectionState.ConnectionFailed) {
            if (!logoutStarted) {
                reconnecting = true
                reconnectAttempt = 0
                requestReconnect(current.deviceId)
            }
        }
        // 设备重新上电和开始广播存在时间窗；单次立即重连很容易正好落在不可用阶段。
        // 失败后带间隔重试，全部耗尽才向 CGM 域报告失败并关闭当前读会话。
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

    private fun requestReconnect(deviceId: String) {
        if (!reconnecting || logoutStarted) return
        reconnectAttempt += 1
        orchestrator.dispatch(
            ConnectionEvent.ConnectRequested(deviceId, RECONNECT_CONNECT_TIMEOUT_MILLIS)
        )
    }

    private data class ScanRequest(
        val enabled: Boolean, val restart: Int
    )

    companion object {
        private const val RECONNECT_ATTEMPT_LIMIT = 8
        private const val RECONNECT_RETRY_DELAY_MILLIS = 1_500L

        /** 扫描列表最短刷新间隔:≈7 帧/秒,比广告包稀疏得多,肉眼仍算实时。 */
        private const val SCAN_UI_REFRESH_INTERVAL_MILLIS = 150L

        /**
         * 重连的连接超时。首次连接给 15s(设备可能刚上电),重连是对已知设备重试,
         * 超过 5s 基本可判本轮无望。实测一次卡满 15s 会让整个阶梯慢三倍。
         */
        private const val RECONNECT_CONNECT_TIMEOUT_MILLIS = 5_000L

        fun factory(
            userId: String, port: ConnectionPort, report: (ConnectionOutput) -> Unit = {}
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(
                modelClass: Class<T>
            ): T {
                require(
                    modelClass.isAssignableFrom(ConnectionTranslation::class.java)
                )
                return ConnectionTranslation(userId, port, report) as T
            }
        }
    }
}

private fun ConnectionState.toUiState(
    binding: BindingSnapshot, scannedDevices: List<BluetoothDeviceInfo>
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
        isRefreshing = false,
        message = stateMessage ?: bindingMessage
    )
}
