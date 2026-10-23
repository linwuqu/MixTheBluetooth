package com.biosensor.migratedev.translation.patch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.biosensor.migratedev.decisioncore.patch.PatchDecisionCore
import com.biosensor.migratedev.decisioncore.patch.PatchEvent
import com.biosensor.migratedev.decisioncore.patch.PatchGate
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryResult
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryState
import com.biosensor.migratedev.decisioncore.patch.PatchLease
import com.biosensor.migratedev.decisioncore.patch.PatchState
import com.biosensor.migratedev.decisioncore.patch.PatchUse
import com.biosensor.migratedev.decisioncore.patch.PatchUseSnapshot
import com.biosensor.migratedev.decisioncore.patch.PatchUseState
import com.biosensor.migratedev.decisioncore.patch.patchWarning
import com.biosensor.migratedev.orchestrator.WorkflowOrchestrator
import com.biosensor.migratedev.port.patch.PatchPort
import com.biosensor.migratedev.translation.Translation
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface PatchIntent {
    /** UI：开扫码子页（强制绑定弹窗 / 重扫贴片）。 */
    data object OpenScanner : PatchIntent

    /** UI：关扫码子页（返回键 / 跳过 / 相机权限被拒）。 */
    data class CloseScanner(val reason: String? = null) : PatchIntent

    /** 相机回调：扫到一段内容。文本为空时用原始字节兜底。 */
    data class CodeScanned(val text: String?, val rawBytes: ByteArray?) : PatchIntent

    /** UI：手动重新整理存量归档。 */
    data object Rebuild : PatchIntent

    /** UI：按时间范围查询后端历史。 */
    data class QueryHistory(val fromText: String, val toText: String) : PatchIntent

    /** UI：展开某个周期的测量明细。 */
    data class ExpandUse(
        val useId: String,
        val fromText: String,
        val toText: String,
    ) : PatchIntent
}

/**
 * 对界面：贴片域的全部可见状态。
 *
 * [bindingRequired] 是强制绑定弹窗的唯一判据：库读过了、没有读库错误、没有 ACTIVE 周期。
 * 读库失败不算「未绑定」——那会骗用户去绑一枚可能已经绑过的贴片。
 */
data class PatchUiState(
    val activeUse: PatchUse? = null,
    val recentUses: List<PatchUse> = emptyList(),
    val loaded: Boolean = false,
    val sessionError: String? = null,
    val bindingRequired: Boolean = false,
    /** 扫码子页占着屏幕（写库时也还开着）。 */
    val scanning: Boolean = false,
    /** 扫码/绑定/归档错误。 */
    val message: String? = null,
    /** 过期/超限提醒；只展示，不阻断命令。 */
    val warning: String? = null,
    val archiving: Boolean = false,
    val rebuilding: Boolean = false,
    val history: PatchHistoryState = PatchHistoryState.Idle,
    val measurements: Map<String, PatchHistoryResult> = emptyMap(),
)

/**
 * 贴片翻译层：收扫码结果与页面动作，向上给贴片卡/弹窗状态，向下经端口读写。
 *
 * 同时实现 [PatchGate]：Cgm 域通过这个窄接口判断命令能不能发、并取本次命令的租约。
 * 门禁只看「有没有 ACTIVE 周期」与「是否正在归档」；过期/超限只进 [PatchUiState.warning]，
 * 永远不拦命令（产品口径：超限后补读、导出仍是合理操作）。
 */
class PatchTranslation private constructor(
    private val userId: String,
    private val deviceId: String,
    private val port: PatchPort,
    private val clock: () -> Long,
    private val today: () -> LocalDate,
) : ViewModel(), Translation<PatchIntent, PatchUiState>, PatchGate {

    private val orchestrator = WorkflowOrchestrator(
        initialState = PatchState(),
        decisionCore = PatchDecisionCore,
        effectExecutor = port::execute,
        scope = viewModelScope,
        logTag = "Patch.Use"
    )

    override val uiState: StateFlow<PatchUiState> = orchestrator.state
        .map { it.toUi(today()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PatchState().toUi(today()))

    init {
        orchestrator.dispatch(PatchEvent.SessionRequested(userId, deviceId))
    }

    override fun submit(intent: PatchIntent) {
        when (intent) {
            PatchIntent.OpenScanner -> orchestrator.dispatch(PatchEvent.ScanRequested)

            is PatchIntent.CloseScanner -> orchestrator.dispatch(
                PatchEvent.ScanDismissed(intent.reason)
            )

            is PatchIntent.CodeScanned -> orchestrator.dispatch(
                PatchEvent.CodeScanned(intent.text, intent.rawBytes, clock())
            )

            PatchIntent.Rebuild -> orchestrator.dispatch(PatchEvent.RebuildRequested)

            is PatchIntent.QueryHistory -> orchestrator.dispatch(
                PatchEvent.HistoryRequested(intent.fromText, intent.toText)
            )

            is PatchIntent.ExpandUse -> orchestrator.dispatch(
                PatchEvent.MeasurementsRequested(
                    intent.useId, intent.fromText, intent.toText
                )
            )
        }
    }

    /** 内部信号（Root 转发）：对时成功，写首次对时。 */
    fun onSyncSucceeded(atMillis: Long) {
        orchestrator.dispatch(PatchEvent.SyncSucceeded(atMillis))
    }

    /** 内部信号（Root 转发）：读完成、设备文件已写，开始归入 lease 对应的周期。 */
    fun onDataArchived(
        devicePath: String,
        lease: PatchLease,
        writtenAtMillis: Long,
    ) {
        orchestrator.dispatch(
            PatchEvent.DataArchived(devicePath, lease.useId, writtenAtMillis)
        )
    }

    // ── PatchGate：只读快照 + 本次命令租约 ─────────────────────

    override fun snapshot(): PatchUseSnapshot? {
        val state = orchestrator.state.value
        val use = state.activeUse ?: return null
        return use.toSnapshot(archiving = state.archivingUseId == use.useId, today = today())
    }

    override fun acquireLease(): PatchLease? {
        val state = orchestrator.state.value
        val use = state.activeUse ?: return null
        if (use.state != PatchUseState.ACTIVE) return null
        if (state.archivingUseId == use.useId) return null
        return PatchLease(
            useId = use.useId,
            patchId = use.info.patchId,
            archivePath = use.archivePath,
        )
    }

    override fun onCleared() {
        orchestrator.close()
    }

    companion object {
        fun factory(
            userId: String,
            deviceId: String,
            port: PatchPort,
            clock: () -> Long = System::currentTimeMillis,
            today: () -> LocalDate = LocalDate::now,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(PatchTranslation::class.java))
                return PatchTranslation(userId, deviceId, port, clock, today) as T
            }
        }
    }
}

private fun PatchState.toUi(today: LocalDate): PatchUiState {
    val use = activeUse
    val snapshot = use?.toSnapshot(archiving = archivingUseId == use.useId, today = today)
    return PatchUiState(
        activeUse = use,
        recentUses = recentUses,
        loaded = loaded,
        sessionError = sessionError,
        bindingRequired = loaded && sessionError == null && use == null,
        scanning = phase.scanning,
        message = message,
        warning = snapshot?.let(::patchWarning),
        archiving = archivingUseId != null,
        rebuilding = rebuilding,
        history = history,
        measurements = measurements,
    )
}

private fun PatchUse.toSnapshot(archiving: Boolean, today: LocalDate): PatchUseSnapshot =
    PatchUseSnapshot(
        useId = useId,
        patchId = info.patchId,
        boundAtMillis = boundAtMillis,
        firstSyncAtMillis = firstSyncAtMillis,
        archivePath = archivePath,
        archivedPoints = archivedPoints,
        state = state,
        expired = expiredAt(today),
        overLimit = overLimit(),
        archiving = archiving,
    )
