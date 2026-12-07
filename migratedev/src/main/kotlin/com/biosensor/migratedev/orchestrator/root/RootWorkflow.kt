package com.biosensor.migratedev.orchestrator.root

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.biosensor.migratedev.decisioncore.cgm.CgmCommandPurpose
import com.biosensor.migratedev.decisioncore.patch.PatchDataPoint
import com.biosensor.migratedev.decisioncore.root.RootDecisionCore
import com.biosensor.migratedev.decisioncore.root.RootEffect
import com.biosensor.migratedev.decisioncore.root.RootEvent
import com.biosensor.migratedev.decisioncore.root.RootState
import com.biosensor.migratedev.orchestrator.WorkflowOrchestrator
import com.biosensor.migratedev.port.auth.AuthPort
import com.biosensor.migratedev.port.cgm.CgmPort
import com.biosensor.migratedev.port.connection.ConnectionPort
import com.biosensor.migratedev.port.patch.PatchPort
import com.biosensor.migratedev.port.upload.UploadPort
import com.biosensor.migratedev.translation.auth.AuthIntent
import com.biosensor.migratedev.translation.auth.AuthOutput
import com.biosensor.migratedev.translation.auth.AuthTranslation
import com.biosensor.migratedev.translation.cgm.CgmIntent
import com.biosensor.migratedev.translation.cgm.CgmOutput
import com.biosensor.migratedev.translation.cgm.CgmTranslation
import com.biosensor.migratedev.translation.connection.ConnectionIntent
import com.biosensor.migratedev.translation.connection.ConnectionOutput
import com.biosensor.migratedev.translation.connection.ConnectionTranslation
import com.biosensor.migratedev.translation.patch.PatchTranslation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow

class RootWorkflow(
    private val authPort: AuthPort,
    private val connectionPort: ConnectionPort,
    private val cgmPort: CgmPort,
    private val uploadPort: UploadPort,
    private val patchPort: PatchPort,
    scope: CoroutineScope
) : AutoCloseable {

    private val authStore = ViewModelStore()
    private var auth: AuthTranslation? = null

    private var connectionStore: ViewModelStore? = null
    private var connection: ConnectionTranslation? = null

    private var cgmStore: ViewModelStore? = null
    private var cgm: CgmTranslation? = null

    private var patchStore: ViewModelStore? = null
    private var patch: PatchTranslation? = null

    private val orchestrator = WorkflowOrchestrator(
        initialState = RootState.Starting,
        decisionCore = RootDecisionCore,
        effectExecutor = ::execute,
        scope = scope,
        logTag = "Root.Workflow"
    )

    val state: StateFlow<RootState> = orchestrator.state

    init {
        orchestrator.dispatch(RootEvent.AppStartedEvent)
    }

    fun authOrNull(): AuthTranslation? = auth

    fun connectionOrNull(): ConnectionTranslation? = connection

    fun cgmOrNull(): CgmTranslation? = cgm

    fun patchOrNull(): PatchTranslation? = patch

    fun changeDevice() {
        orchestrator.dispatch(RootEvent.ChangeDeviceRequestedEvent)
    }

    private fun execute(effect: RootEffect): Flow<RootEvent> = flow {
        when (effect) {
            RootEffect.StartAuthEffect -> {
                startAuth()
                emit(RootEvent.AuthStartedEvent)
            }

            is RootEffect.StartConnectionEffect -> {
                startConnection(effect.userId)
                emit(RootEvent.ConnectionStartedEvent)
            }

            is RootEffect.StartCgmEffect -> {
                startCgm(effect.userId, effect.deviceId)
                emit(RootEvent.CgmStartedEvent)
            }

            RootEffect.ClearAuthSessionEffect -> requireNotNull(auth)
                .submit(AuthIntent.Logout)

            RootEffect.ReleaseCgmEffect -> {
                releaseCgm()
                connection?.submit(ConnectionIntent.ChangeDevice)
            }

            RootEffect.ReleaseConnectionEffect -> {
                releaseConnection()
                emit(RootEvent.ConnectionReleasedEvent)
            }
        }
    }

    private fun startAuth() {
        if (auth != null) return
        auth = ViewModelProvider(
            authStore, AuthTranslation.factory(
                port = authPort, report = ::report
            )
        )[AuthTranslation::class.java]
    }

    private fun startConnection(userId: String) {
        check(connection == null) {
            "ConnectionTranslation 已存在"
        }
        val store = ViewModelStore()
        connectionStore = store
        connection = ViewModelProvider(
            store, ConnectionTranslation.factory(
                userId = userId, port = connectionPort, report = ::report
            )
        )[ConnectionTranslation::class.java]
    }

    private fun releaseConnection() {
        connectionStore?.clear()
        connectionStore = null
        connection = null
    }

    private fun releaseCgm() {
        cgmStore?.clear()
        patchStore?.clear()
        cgmStore = null
        patchStore = null
        cgm = null
        patch = null
    }

    private fun startCgm(userId: String, deviceId: String) {
        check(cgm == null) {
            "CgmTranslation 已存在"
        }
        check(patch == null) {
            "PatchTranslation 已存在"
        }

        val patchOwnStore = ViewModelStore()
        patchStore = patchOwnStore
        patch = ViewModelProvider(
            patchOwnStore, PatchTranslation.factory(
                userId = userId,
                deviceId = deviceId,
                port = patchPort,
            )
        )[PatchTranslation::class.java]

        val store = ViewModelStore()
        cgmStore = store
        cgm = ViewModelProvider(
            store, CgmTranslation.factory(
                deviceId = deviceId,
                port = cgmPort,
                uploadPort = uploadPort,
                patchGate = requireNotNull(patch),
                report = ::report,
                userId = userId,
                autoDeleteAfterRead =
                    com.biosensor.migratedev.BuildConfig.AUTO_DELETE_AFTER_READ,
            )
        )[CgmTranslation::class.java]
    }

    private fun report(output: AuthOutput) {
        orchestrator.dispatch(
            when (output) {
                is AuthOutput.Authenticated -> RootEvent.AuthenticatedEvent(output.userId)

                AuthOutput.SessionCleared -> RootEvent.AuthSessionClearedEvent
            }
        )
    }

    private fun report(output: ConnectionOutput) {
        if (output is ConnectionOutput.Connected) cgm?.submit(CgmIntent.DeviceReconnected)
        if (output is ConnectionOutput.ReconnectFailed) {
            cgm?.submit(CgmIntent.DeviceReconnectFailed)
        }
        orchestrator.dispatch(
            when (output) {
                is ConnectionOutput.Connected ->
                    RootEvent.CgmConnectedEvent(output.deviceId)

                is ConnectionOutput.ReconnectFailed ->
                    RootEvent.CgmFailedEvent(output.message)

                ConnectionOutput.LogoutRequested -> RootEvent.LogoutRequestedEvent

                ConnectionOutput.Stopped -> RootEvent.ConnectionStoppedEvent
            }
        )
    }

    private fun report(output: CgmOutput) {
        when (output) {
            is CgmOutput.ReadCompleted -> {
                orchestrator.dispatch(RootEvent.CgmCompletedEvent(output.path))
                if (output.dataPoints.isNotEmpty()) {
                    patch?.onDataPoints(output.dataPoints.map {
                        PatchDataPoint(it.patchId, it.measuredAtMillis)
                    })
                }
            }

            is CgmOutput.ShortDone -> {
                if (output.purpose == CgmCommandPurpose.SYNC_TIME &&
                    output.patchId != null
                ) {
                    patch?.onSyncSucceeded(output.patchId, output.atMillis)
                }
            }

            is CgmOutput.Failed ->
                orchestrator.dispatch(RootEvent.CgmFailedEvent(output.message))

            is CgmOutput.Blocked -> Unit

            is CgmOutput.ConnectionLost ->
                connection?.submit(ConnectionIntent.Reconnect)
        }
    }

    override fun close() {
        orchestrator.close()
        cgmStore?.clear()
        patchStore?.clear()
        connectionStore?.clear()
        authStore.clear()
        cgmStore = null
        patchStore = null
        connectionStore = null
        cgm = null
        patch = null
        connection = null
        auth = null
    }
}
