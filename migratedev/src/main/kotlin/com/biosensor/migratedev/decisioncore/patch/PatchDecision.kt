package com.biosensor.migratedev.decisioncore.patch

import com.biosensor.migratedev.decisioncore.DecisionCore
import com.biosensor.migratedev.decisioncore.Transition

object PatchDecisionCore : DecisionCore<PatchState, PatchEvent, PatchEffect> {

    override fun reduce(
        currentState: PatchState, event: PatchEvent
    ): Transition<PatchState, PatchEffect> = when (event) {
        is PatchEvent.SessionRequested -> Transition(
            PatchState(
                userId = event.userId,
                deviceId = event.deviceId,
            ),
            listOf(PatchEffect.LoadUses(event.userId, event.deviceId))
        )

        is PatchEvent.UsesLoaded -> Transition(
            currentState.copy(
                activeUse = event.activeUse,
                recentUses = event.recentUses,
                loaded = true,
                sessionError = null,
                phase = if (currentState.phase == PatchPhase.BINDING) {
                    PatchPhase.IDLE
                } else {
                    currentState.phase
                },
                message = if (currentState.phase == PatchPhase.BINDING) {
                    null
                } else {
                    currentState.message
                },
            )
        )

        is PatchEvent.LoadFailed -> Transition(
            currentState.copy(loaded = true, sessionError = event.reason)
        )

        PatchEvent.ScanRequested -> when (currentState.phase) {
            PatchPhase.IDLE -> Transition(
                currentState.copy(phase = PatchPhase.SCANNING, message = null)
            )
            else -> Transition(currentState)
        }

        is PatchEvent.ScanDismissed -> when (currentState.phase) {
            PatchPhase.BINDING -> Transition(currentState)
            else -> Transition(
                currentState.copy(phase = PatchPhase.IDLE, message = event.reason)
            )
        }

        is PatchEvent.CodeScanned -> when (currentState.phase) {
            PatchPhase.SCANNING ->
                when (val parsed = decodePatchCode(event.text, event.rawBytes)) {
                    is PatchCodeResult.Ok -> Transition(
                        currentState.copy(phase = PatchPhase.BINDING, message = null),
                        listOf(
                            PatchEffect.Bind(
                                currentState.userId,
                                currentState.deviceId,
                                parsed.code,
                                event.atMillis,
                            )
                        )
                    )

                    is PatchCodeResult.Rejected ->
                        Transition(currentState.copy(message = parsed.reason))
                }

            else -> Transition(currentState)
        }

        PatchEvent.Bound -> Transition(
            currentState.copy(phase = PatchPhase.IDLE, message = null),
            listOf(PatchEffect.LoadUses(currentState.userId, currentState.deviceId))
        )

        is PatchEvent.BindFailed -> Transition(
            currentState.copy(phase = PatchPhase.SCANNING, message = event.reason)
        )

        is PatchEvent.SyncSucceeded -> {
            val use = currentState.activeUse
            if (use == null || use.patchId != event.patchId) {
                Transition(currentState)
            } else {
                fun PatchUse.syncStarted(): PatchUse =
                    if (patchId == event.patchId && firstSyncAtMillis == null) {
                        copy(info = info.copy(firstSyncAtMillis = event.atMillis))
                    } else {
                        this
                    }
                Transition(
                    currentState.copy(
                        activeUse = currentState.activeUse?.syncStarted(),
                        recentUses = currentState.recentUses.map { it.syncStarted() },
                    ),
                    if (use.firstSyncAtMillis == null) {
                        listOf(
                            PatchEffect.RecordFirstSync(
                                patchId = use.patchId,
                                atMillis = event.atMillis,
                            )
                        )
                    } else {
                        emptyList()
                    },
                )
            }
        }

        is PatchEvent.DataPointsRecorded -> {
            if (event.points.isEmpty()) {
                Transition(currentState)
            } else {
                val latest = event.points
                    .groupBy { it.patchId }
                    .mapValues { (_, points) -> points.maxOf { it.measuredAtMillis } }
                fun PatchUse.advance(): PatchUse {
                    val at = latest[patchId] ?: return this
                    val last = lastDataPointAtMillis
                    return if (last == null || last < at) {
                        copy(info = info.copy(lastDataPointAtMillis = at))
                    } else {
                        this
                    }
                }
                Transition(
                    currentState.copy(
                        activeUse = currentState.activeUse?.advance(),
                        recentUses = currentState.recentUses.map { it.advance() },
                    ),
                    listOf(
                        PatchEffect.RecordDataPoints(points = event.points)
                    ),
                )
            }
        }

        is PatchEvent.HistoryRequested -> Transition(
            currentState.copy(history = PatchHistoryState.Loading),
            listOf(
                PatchEffect.LoadHistory(
                    PatchHistoryQuery(
                        userId = currentState.userId,
                        deviceId = currentState.deviceId,
                        fromText = event.fromText,
                        toText = event.toText,
                    )
                )
            ),
        )

        is PatchEvent.HistoryLoaded -> Transition(
            currentState.copy(history = event.result.toState(event.fromText, event.toText))
        )

        is PatchEvent.MeasurementsRequested -> Transition(
            currentState,
            listOf(
                PatchEffect.LoadMeasurements(
                    event.patchId, event.fromText, event.toText
                )
            ),
        )

        is PatchEvent.MeasurementsLoaded -> Transition(
            currentState.copy(
                measurements = currentState.measurements + (event.patchId to event.result)
            )
        )
    }
}

private fun PatchHistoryResult.toState(
    fromText: String,
    toText: String,
): PatchHistoryState = when (this) {
    is PatchHistoryResult.Ok -> PatchHistoryState.Loaded(fromText, toText, items)
    PatchHistoryResult.NotConfigured -> PatchHistoryState.NotConfigured
    is PatchHistoryResult.Failed -> PatchHistoryState.Failed(reason)
}
