package com.biosensor.migratedev.translation.cgm

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.biosensor.migratedev.decisioncore.cgm.ValidationCheck
import com.biosensor.migratedev.decisioncore.cgm.CgmFileAppendResult
import com.biosensor.migratedev.decisioncore.cgm.CgmCommandPurpose
import com.biosensor.migratedev.decisioncore.cgm.CgmPatchDataPoint
import com.biosensor.migratedev.decisioncore.cgm.CgmReadDecision
import com.biosensor.migratedev.decisioncore.cgm.CgmReadEvent
import com.biosensor.migratedev.decisioncore.cgm.CgmReadPhase
import com.biosensor.migratedev.decisioncore.cgm.CgmReadState
import com.biosensor.migratedev.decisioncore.cgm.CgmShortDecision
import com.biosensor.migratedev.decisioncore.cgm.CgmShortEvent
import com.biosensor.migratedev.decisioncore.cgm.CgmShortState
import com.biosensor.migratedev.decisioncore.cgm.StopReason
import com.biosensor.migratedev.decisioncore.patch.PatchGate
import com.biosensor.migratedev.decisioncore.upload.CgmResult
import com.biosensor.migratedev.decisioncore.upload.UploadDecisionCore
import com.biosensor.migratedev.decisioncore.upload.UploadEvent
import com.biosensor.migratedev.decisioncore.upload.UploadPhase
import com.biosensor.migratedev.decisioncore.upload.UploadState
import com.biosensor.migratedev.orchestrator.WorkflowOrchestrator
import com.biosensor.migratedev.port.cgm.CgmPort
import com.biosensor.migratedev.port.cgm.cgmDeviceDirectory
import com.biosensor.migratedev.port.adapter.bluetoothport.BluetoothConnectionState
import com.biosensor.migratedev.port.upload.UploadPort
import com.biosensor.migratedev.translation.Translation
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CgmIntent {
    data object ReadCache : CgmIntent

    /** 首页「更新数据」：读缓存成功后自动上传并取回分析结果。 */
    data object Refresh : CgmIntent
    data object SyncTime : CgmIntent
    data object DeleteCache : CgmIntent
    data object UploadDataset : CgmIntent
    data object ForceStopRead : CgmIntent
    data object Reconnect : CgmIntent
    data object DeviceReconnected : CgmIntent
    data object DeviceReconnectFailed : CgmIntent

    /** 回到首页/前台:对时后的“等待测量”闸门在下一次进入时放开。 */
    data object HomeEntered : CgmIntent
}

enum class CgmConnectionStatus { Connected, Reconnecting, Disconnected }

data class CgmShortResult(
    val purpose: CgmCommandPurpose, val ok: Boolean, val message: String
)

data class CgmUiState(
    val readPhase: CgmReadPhase,
    val readMessage: String?,
    val stopReason: StopReason? = null,
    val progressPoints: Int,
    val roundCount: Int,
    val dataLines: List<String>,
    val shortResult: CgmShortResult?,
    val shortRunning: Boolean = false,
    val hint: String? = null,
    val connectionStatus: CgmConnectionStatus = CgmConnectionStatus.Connected,
    val summary: CgmDataSummary = CgmDataSummary(),
    val validationChecks: List<ValidationCheck> = emptyList(),
    val storageResult: CgmFileAppendResult? = null,
    val sessionId: String? = null,
    val deviceId: String? = null,
    val uploadPhase: UploadPhase = UploadPhase.IDLE,
    val uploadMessage: String? = null,
    val result: CgmResult? = null,
    /** 首次对时成功后的等待测量阶段;下一次进入首页才放开读缓存。 */
    val awaitingMeasurement: Boolean = false,
)

sealed interface CgmOutput {
    data class ReadCompleted(
        val path: String,
        val writtenAtMillis: Long = 0L,
        val dataPoints: List<CgmPatchDataPoint> = emptyList(),
    ) : CgmOutput

    data class ShortDone(
        val purpose: CgmCommandPurpose,
        val atMillis: Long = 0L,
        val patchId: String? = null,
    ) : CgmOutput
    data class Failed(val message: String) : CgmOutput
    data class Blocked(val hint: String) : CgmOutput
    data object ConnectionLost : CgmOutput
}

class CgmTranslation private constructor(
    private val deviceId: String,
    private val port: CgmPort,
    private val uploadPort: UploadPort,
    private val patchGate: PatchGate,
    private val report: (CgmOutput) -> Unit,
    private val userId: String = "",
    /** 生产包读缓存校验通过后自动 DELETE;开发包保留设备缓存供调试。 */
    private val autoDeleteAfterRead: Boolean = false,
) : ViewModel(), Translation<CgmIntent, CgmUiState> {

    private val readOrchestrator = WorkflowOrchestrator(
        initialState = CgmReadState(),
        decisionCore = CgmReadDecision,
        effectExecutor = port::execute,
        scope = viewModelScope,
        logTag = "Cgm.Read",
        onTransition = ::onReadTransition
    )

    private val shortOrchestrator = WorkflowOrchestrator(
        initialState = CgmShortState.Idle,
        decisionCore = CgmShortDecision,
        effectExecutor = port::execute,
        scope = viewModelScope,
        logTag = "Cgm.Short",
        onTransition = ::onShortTransition
    )

    private val uploadOrchestrator = WorkflowOrchestrator(
        initialState = UploadState.Idle,
        decisionCore = UploadDecisionCore,
        effectExecutor = uploadPort::execute,
        scope = viewModelScope,
        logTag = "Cgm.Upload"
    )

    private val hint = MutableStateFlow<String?>(null)
    private val reconnectInProgress = MutableStateFlow(false)
    private val awaitingMeasurement = MutableStateFlow(false)
    private var uploadAfterRead = false
    private var autoDeleteRequested = false

    private val connectionState = port.observeConnectionState().stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        BluetoothConnectionState.CONNECTED
    )

    private val connectionStatus: StateFlow<CgmConnectionStatus> = combine(
        connectionState, reconnectInProgress
    ) { connection, reconnecting ->
        if (reconnecting) CgmConnectionStatus.Reconnecting else connection.toUiStatus()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, CgmConnectionStatus.Connected)

    private var previousConnectionState = BluetoothConnectionState.CONNECTED
    private var reconnectReported = false

    private val connectionCollection = viewModelScope.launch {
        connectionState.collect { current ->
            if (previousConnectionState == BluetoothConnectionState.CONNECTED &&
                current == BluetoothConnectionState.DISCONNECTED
            ) {
                reportConnectionLostOnce()
            }
            if (current == BluetoothConnectionState.CONNECTED) {
                reconnectReported = false
                reconnectInProgress.value = false
            }
            previousConnectionState = current
        }
    }

    private data class ReadBundle(
        val read: CgmReadState,
        val short: CgmShortState,
        val upload: UploadState,
    )

    private val readBundle = combine(
        readOrchestrator.state, shortOrchestrator.state, uploadOrchestrator.state
    ) { read, short, upload -> ReadBundle(read, short, upload) }

    override val uiState: StateFlow<CgmUiState> =
        combine(
            readBundle, hint, connectionStatus, awaitingMeasurement
        ) { bundle, hint, status, awaiting ->
            bundle.read.toUi(bundle.short, bundle.upload, hint, status, awaiting)
        }.stateIn(
            viewModelScope, SharingStarted.Eagerly,
            CgmReadState().toUi(
                CgmShortState.Idle, UploadState.Idle, null,
                CgmConnectionStatus.Connected, awaiting = false)
        )

    override fun submit(intent: CgmIntent) {
        when (intent) {
            CgmIntent.ReadCache -> startRead()
            CgmIntent.Refresh -> startRefresh()
            CgmIntent.SyncTime -> startShort(CgmCommandPurpose.SYNC_TIME)
            CgmIntent.DeleteCache -> startShort(CgmCommandPurpose.DELETE)
            CgmIntent.UploadDataset -> startUpload()
            CgmIntent.ForceStopRead -> forceStopRead()
            CgmIntent.Reconnect -> reconnect()
            CgmIntent.DeviceReconnected -> {
                reconnectInProgress.value = false
                reconnectingSession()?.let {
                    readOrchestrator.dispatch(CgmReadEvent.DeviceReconnected(it.id))
                }
            }
            CgmIntent.DeviceReconnectFailed -> {
                reconnectInProgress.value = false
                reconnectReported = false
                reconnectingSession()?.let {
                    readOrchestrator.dispatch(
                        CgmReadEvent.DeviceReconnectFailed(it.id, "重连失败"))
                }
            }
            CgmIntent.HomeEntered -> awaitingMeasurement.value = false
        }
    }

    private fun reconnectingSession() = readOrchestrator.state.value
        .takeIf { it.phase == CgmReadPhase.RECONNECTING }
        ?.session

    private fun startRead() {
        val read = readOrchestrator.state.value
        val short = shortOrchestrator.state.value
        val upload = uploadOrchestrator.state.value
        connectionBlockHint()?.let { return blocked(it) }
        if (short.isActive()) return blocked(short.hint())
        if (upload.phase.running) return blocked(upload.hint())
        if (read.phase.running) return blocked(read.hint())
        val availability = availability()
        if (!availability.read) return blocked(availability.reason ?: "当前不能读缓存")
        hint.value = null
        resetErrorIfNeeded()
        readOrchestrator.dispatch(
            CgmReadEvent.ReadRequested(newSessionId(), deviceId, userId))
    }

    private fun startRefresh() {
        if (uploadAfterRead) return
        val read = readOrchestrator.state.value
        val short = shortOrchestrator.state.value
        val upload = uploadOrchestrator.state.value
        connectionBlockHint()?.let { return blocked(it) }
        if (awaitingMeasurement.value) return blocked(MEASUREMENT_WAIT_HINT)
        if (short.isActive()) return blocked(short.hint())
        if (upload.phase.running) return blocked(upload.hint())
        if (read.phase.running) return blocked(read.hint())
        val availability = availability()
        if (!availability.read) return blocked(availability.reason ?: "当前不能读缓存")
        hint.value = null
        resetErrorIfNeeded()
        uploadAfterRead = true
        readOrchestrator.dispatch(
            CgmReadEvent.ReadRequested(newSessionId(), deviceId, userId))
    }

    private fun startUpload() {
        val read = readOrchestrator.state.value
        val short = shortOrchestrator.state.value
        val upload = uploadOrchestrator.state.value
        if (upload.phase.running) return blocked(upload.hint())
        if (read.phase.running) return blocked(read.hint())
        if (short.isActive()) return blocked(short.hint())
        val availability = availability()
        if (!availability.upload) return blocked(availability.reason ?: "当前不能上传")
        hint.value = null
        uploadOrchestrator.dispatch(
            UploadEvent.UploadRequested(cgmDeviceDirectory(userId, deviceId)))
    }

    private fun forceStopRead() {
        val read = readOrchestrator.state.value
        val session = read.session
        if (session == null || !read.phase.running) return blocked("当前没有进行中的读取")
        uploadAfterRead = false
        hint.value = "已强制停止本次读取"
        readOrchestrator.dispatch(CgmReadEvent.StopCurrent(session.deviceId))
    }

    private fun reconnect() {
        if (connectionStatus.value != CgmConnectionStatus.Disconnected) return
        reconnectReported = false
        reportConnectionLostOnce()
    }

    private fun startShort(purpose: CgmCommandPurpose) {
        val read = readOrchestrator.state.value
        val short = shortOrchestrator.state.value
        val upload = uploadOrchestrator.state.value
        connectionBlockHint()?.let { return blocked(it) }
        if (short.isActive()) return blocked(short.hint())
        if (upload.phase.running) return blocked(upload.hint())
        if (read.phase.running) return blocked(read.hint())
        val availability = availability()
        val enabled = when (purpose) {
            CgmCommandPurpose.SYNC_TIME -> availability.syncTime
            CgmCommandPurpose.DELETE -> availability.delete
            CgmCommandPurpose.READ_ALL -> availability.read
        }
        if (!enabled) return blocked(availability.reason ?: "当前不能执行该命令")
        val patchId = patchGate.snapshot()?.patchId
        if (purpose == CgmCommandPurpose.SYNC_TIME && patchId == null) {
            return blocked("请先扫描贴片")
        }
        hint.value = null
        resetErrorIfNeeded()
        shortOrchestrator.dispatch(
            CgmShortEvent.ShortRequested(
                newSessionId(), deviceId, purpose, userId, patchId))
    }

    /** 读缓存校验并落盘完成后,生产包清空设备缓存,避免 EEPROM 被撑满。 */
    private fun autoDeleteCacheIfNeeded() {
        if (!autoDeleteAfterRead) return
        if (readOrchestrator.state.value.phase.running) return
        if (shortOrchestrator.state.value.isActive()) return
        if (reconnectInProgress.value ||
            connectionState.value != BluetoothConnectionState.CONNECTED
        ) return
        val snapshot = patchGate.snapshot() ?: return
        if (!snapshot.active || !snapshot.synced) return
        autoDeleteRequested = true
        shortOrchestrator.dispatch(
            CgmShortEvent.ShortRequested(
                newSessionId(), deviceId, CgmCommandPurpose.DELETE, userId, snapshot.patchId))
    }

    private fun blocked(hintText: String) {
        hint.value = hintText
        report(CgmOutput.Blocked(hintText))
    }

    private fun resetErrorIfNeeded() {
        if (readOrchestrator.state.value.phase == CgmReadPhase.ERROR) {
            readOrchestrator.dispatch(CgmReadEvent.ResetError)
        }
    }

    override fun onCleared() {
        connectionCollection.cancel()
        readOrchestrator.close()
        shortOrchestrator.close()
        uploadOrchestrator.close()
    }

    private fun onReadTransition(
        previous: CgmReadState, event: CgmReadEvent, current: CgmReadState
    ) {
        if (previous == current) return
        when {
            event is CgmReadEvent.FileWritten && current.phase == CgmReadPhase.STOPPED -> {
                report(
                    CgmOutput.ReadCompleted(
                        path = event.path,
                        writtenAtMillis = event.writtenAtMillis,
                        dataPoints = event.dataPoints,
                    )
                )
                if (uploadAfterRead) {
                    uploadAfterRead = false
                    startUpload()
                }
                autoDeleteCacheIfNeeded()
            }
            current.phase == CgmReadPhase.FAILED -> {
                uploadAfterRead = false
                report(CgmOutput.Failed(current.message ?: "读取失败"))
            }
            current.phase == CgmReadPhase.ERROR -> {
                uploadAfterRead = false
                report(CgmOutput.Failed(current.message ?: "写入失败"))
            }
            current.phase == CgmReadPhase.RECONNECTING -> reportConnectionLostOnce()
            else -> Unit
        }
    }

    private fun availability(): CgmCommandAvailability = cgmCommandAvailability(
        patch = patchGate.snapshot(),
        online = !reconnectInProgress.value &&
            connectionState.value == BluetoothConnectionState.CONNECTED,
        readRunning = readOrchestrator.state.value.phase.running,
        uploadRunning = uploadOrchestrator.state.value.phase.running,
        shortRunning = shortOrchestrator.state.value.isActive(),
    )

    private fun connectionBlockHint(): String? = when {
        reconnectInProgress.value || connectionState.value == BluetoothConnectionState.CONNECTING ->
            "蓝牙正在重连中,请稍候"
        connectionState.value == BluetoothConnectionState.DISCONNECTED -> {
            reportConnectionLostOnce()
            "蓝牙已掉线,正在尝试重连"
        }
        else -> null
    }

    private fun reportConnectionLostOnce() {
        if (reconnectReported) return
        reconnectReported = true
        reconnectInProgress.value = true
        report(CgmOutput.ConnectionLost)
    }

    private fun onShortTransition(
        previous: CgmShortState, event: CgmShortEvent, current: CgmShortState
    ) {
        if (previous == current) return
        when (current) {
            is CgmShortState.Done -> {
                if (current.purpose == CgmCommandPurpose.SYNC_TIME) {
                    awaitingMeasurement.value = true
                }
                if (current.purpose == CgmCommandPurpose.DELETE) {
                    autoDeleteRequested = false
                }
                report(CgmOutput.ShortDone(
                    current.purpose, current.atMillis, current.session.patchId))
            }

            is CgmShortState.Failed -> {
                if (current.purpose == CgmCommandPurpose.DELETE && autoDeleteRequested) {
                    // 自动删除失败不覆盖本次读取/上传结果
                    autoDeleteRequested = false
                    return
                }
                report(CgmOutput.Failed(current.reason))
            }

            else -> Unit
        }
    }

    private fun newSessionId(): String = UUID.randomUUID().toString()

    companion object {
        private const val MEASUREMENT_WAIT_HINT =
            "对时完成，请等待贴片产生测量数据后再读缓存"

        fun factory(
            deviceId: String,
            port: CgmPort,
            uploadPort: UploadPort,
            patchGate: PatchGate,
            report: (CgmOutput) -> Unit = {},
            userId: String = "",
            autoDeleteAfterRead: Boolean = false,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(CgmTranslation::class.java))
                return CgmTranslation(
                    deviceId, port, uploadPort, patchGate, report, userId,
                    autoDeleteAfterRead
                ) as T
            }
        }
    }
}

private fun CgmReadState.toUi(
    short: CgmShortState,
    upload: UploadState,
    hint: String?,
    connectionStatus: CgmConnectionStatus,
    awaiting: Boolean,
): CgmUiState {
    val shown = displayRecords
    val summary = summarizeRecords(shown)
    return CgmUiState(
        readPhase = phase,
        readMessage = readMessage(),
        stopReason = stopReason,
        progressPoints = summary.eisPoints + summary.caPoints,
        roundCount = summary.segments,
        dataLines = shown.map { it.text },
        shortResult = short.toResult(),
        shortRunning = short.isActive(),
        hint = hint,
        connectionStatus = connectionStatus,
        summary = summary,
        validationChecks = report?.checks.orEmpty(),
        storageResult = report?.storage,
        sessionId = session?.id,
        deviceId = session?.deviceId,
        uploadPhase = upload.phase,
        uploadMessage = upload.message(),
        result = (upload as? UploadState.Done)?.result,
        awaitingMeasurement = awaiting,
    )
}

private fun CgmReadState.readMessage(): String? = when (phase) {
    CgmReadPhase.IDLE, CgmReadPhase.SENDING, CgmReadPhase.WRITING,
    CgmReadPhase.RECONNECTING, CgmReadPhase.STOPPED -> null
    CgmReadPhase.RECEIVING -> if (retryCount == 0) null else "第 ${retryCount + 1} 次尝试"
    CgmReadPhase.FAILED, CgmReadPhase.ERROR -> message
}

private fun CgmReadState.hint(): String = when (phase) {
    CgmReadPhase.RECEIVING -> "正在读取缓存中,请等待执行完毕"
    CgmReadPhase.RECONNECTING -> "连接中断,正在重连中,请稍候"
    else -> "正在执行读取中,请等待执行完毕"
}

private fun CgmShortState.isActive(): Boolean = when (this) {
    is CgmShortState.Sending, is CgmShortState.WaitingAck -> true
    else -> false
}

private fun UploadState.message(): String? = (this as? UploadState.Failed)?.reason

private fun UploadState.hint(): String = when (phase) {
    UploadPhase.UPLOADING -> "正在上传数据中,请等待执行完毕"
    UploadPhase.POLLING -> "正在等待后端分析中,请稍候"
    UploadPhase.FETCHING -> "正在获取分析结果中,请稍候"
    else -> "正在上传中,请等待执行完毕"
}

private fun CgmShortState.hint(): String = "正在执行命令中,请等待执行完毕"

private fun CgmShortState.toResult(): CgmShortResult? = when (this) {
    is CgmShortState.Done -> CgmShortResult(
        purpose, ok = true,
        message = if (purpose == CgmCommandPurpose.SYNC_TIME) "对时成功" else "删除成功")
    is CgmShortState.Failed -> CgmShortResult(purpose, ok = false, message = reason)
    else -> null
}

private fun BluetoothConnectionState.toUiStatus(): CgmConnectionStatus = when (this) {
    BluetoothConnectionState.CONNECTED -> CgmConnectionStatus.Connected
    BluetoothConnectionState.CONNECTING -> CgmConnectionStatus.Reconnecting
    BluetoothConnectionState.DISCONNECTED -> CgmConnectionStatus.Disconnected
}
