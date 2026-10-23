package com.biosensor.migratedev.orchestrator.root

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.biosensor.migratedev.decisioncore.cgm.CgmCommandPurpose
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

/**
 * 根工作流管理的是父编排器 RootWorkflow.orchestrator
 * 对于不同的业务域（登录、蓝牙连接等）他们各自由不同的子编排器进行管理（AuthTranslation.orchestrator等）
 * 他们是天然隔离的 但是这些子业务需要进行内容交换（session信息）、资源择机释放就使用父编排器 RootWorkflow.orchestrator进行管理
 *
 * 父子编排器并不需要双向通信
 * 父 -> 子:
 * 父通过调用子编排器的方法来下达指令 auth.submit(AuthIntent.Logout)
 * 子 -> 父:
 * 子通过构造时注入的 report 回调 向上输出事件 父在 report 函数中将子输出转化为自己的事件并 dispatch
 *
 * 我们在这里使用ViewModel进行子编排器的管理 即 AuthTranslation: ViewModel() 以此来确保 AutoClose
 * 同时 RootWorkflow: AutoCloseable 亦可以及时回收
 */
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

    /** 贴片是独立子域:与 Cgm 平级,各有各的 ViewModelStore(架构 13 §D3)。 */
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

    private fun startCgm(userId: String, deviceId: String) {
        check(cgm == null) {
            "CgmTranslation 已存在"
        }
        check(patch == null) {
            "PatchTranslation 已存在"
        }

        // 先建贴片域:Cgm 的命令门禁要在构造时拿到 PatchGate,顺序不能反。
        // 两者同生共死:都挂在 RunningCgm 上,各自一个 store 以便分开回收。
        val patchOwnStore = ViewModelStore()
        patchStore = patchOwnStore
        patch = ViewModelProvider(
            patchOwnStore, PatchTranslation.factory(
                userId = userId, deviceId = deviceId, port = patchPort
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
        // 重连成功:cgm 在 RunningCgm 时 CgmConnectedEvent 不改状态(幂等),此分支转发重连信号
        if (output is ConnectionOutput.Connected) cgm?.submit(CgmIntent.DeviceReconnected)
        // 重连失败:转发 Cgm 域闭环终止(Root 状态不变,仅记录结论)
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
                // 贴片归档跟着读完成走:设备文件已落盘,把新段归到读开始时捕获的周期
                output.lease?.let { lease ->
                    patch?.onDataArchived(output.path, lease, output.writtenAtMillis)
                }
                orchestrator.dispatch(RootEvent.CgmCompletedEvent(output.path))
            }

            is CgmOutput.ShortDone -> {
                // 短命令结果由 UI 展示,不扰 Root;但对时成功要写贴片「首次对时」
                if (output.purpose == CgmCommandPurpose.SYNC_TIME) {
                    patch?.onSyncSucceeded(output.atMillis)
                }
            }

            is CgmOutput.Failed ->
                orchestrator.dispatch(RootEvent.CgmFailedEvent(output.message))

            is CgmOutput.Blocked -> Unit     // 冲突提示走 CgmUiState.hint 页面内展示

            // 断线:命令期消费者(Cgm flow)发现断线,连接域听不到(消费权转移)→ 转回驱动重连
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
