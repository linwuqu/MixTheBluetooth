package com.biosensor.migratedev.translation.patch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.biosensor.migratedev.decisioncore.patch.PatchDataPoint
import com.biosensor.migratedev.decisioncore.patch.PatchDecisionCore
import com.biosensor.migratedev.decisioncore.patch.PatchEvent
import com.biosensor.migratedev.decisioncore.patch.PatchGate
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryResult
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryState
import com.biosensor.migratedev.decisioncore.patch.PatchPhase
import com.biosensor.migratedev.decisioncore.patch.PatchState
import com.biosensor.migratedev.decisioncore.patch.PatchUse
import com.biosensor.migratedev.decisioncore.patch.PatchUseSnapshot
import com.biosensor.migratedev.decisioncore.patch.patchWarnings
import com.biosensor.migratedev.orchestrator.WorkflowOrchestrator
import com.biosensor.migratedev.port.patch.PatchPort
import com.biosensor.migratedev.translation.Translation
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

sealed interface PatchIntent {
    data object OpenScanner : PatchIntent

    data class CloseScanner(val reason: String? = null) : PatchIntent

    data class CodeScanned(val text: String?, val rawBytes: ByteArray?) : PatchIntent

    data class QueryHistory(val fromText: String, val toText: String) : PatchIntent

    data class ExpandPatch(
        val patchId: String,
        val fromText: String,
        val toText: String,
    ) : PatchIntent
}

data class PatchUiState(
    val activeUse: PatchUse? = null,
    val recentUses: List<PatchUse> = emptyList(),
    val loaded: Boolean = false,
    val sessionError: String? = null,
    val bindingRequired: Boolean = false,
    val scanning: Boolean = false,
    val message: String? = null,
    val warnings: List<String> = emptyList(),
    val snapshot: PatchUseSnapshot? = null,
    val history: PatchHistoryState = PatchHistoryState.Idle,
    val measurements: Map<String, PatchHistoryResult> = emptyMap(),
)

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
        logTag = "Patch.Use",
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

            is PatchIntent.QueryHistory -> orchestrator.dispatch(
                PatchEvent.HistoryRequested(intent.fromText, intent.toText)
            )

            is PatchIntent.ExpandPatch -> orchestrator.dispatch(
                PatchEvent.MeasurementsRequested(
                    intent.patchId, intent.fromText, intent.toText
                )
            )
        }
    }

    fun onSyncSucceeded(patchId: String, atMillis: Long) {
        orchestrator.dispatch(PatchEvent.SyncSucceeded(patchId, atMillis))
    }

    fun onDataPoints(points: List<PatchDataPoint>) {
        if (points.isEmpty()) return
        orchestrator.dispatch(PatchEvent.DataPointsRecorded(points))
    }

    override fun snapshot(): PatchUseSnapshot? {
        val use = orchestrator.state.value.activeUse ?: return null
        return use.toSnapshot(today())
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
    val snapshot = use?.toSnapshot(today)
    return PatchUiState(
        activeUse = use,
        recentUses = recentUses,
        loaded = loaded,
        sessionError = sessionError,
        bindingRequired = loaded && sessionError == null && use == null,
        scanning = phase.scanning,
        message = message,
        warnings = snapshot?.let(::patchWarnings).orEmpty(),
        snapshot = snapshot,
        history = history,
        measurements = measurements,
    )
}

private fun PatchUse.toSnapshot(today: LocalDate): PatchUseSnapshot =
    PatchUseSnapshot(
        patchId = info.patchId,
        active = active,
        firstSyncAtMillis = firstSyncAtMillis,
        lastDataPointAtMillis = lastDataPointAtMillis,
        expired = expiredAt(today),
        overLimit = overLimit(),
    )
