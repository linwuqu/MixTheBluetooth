package com.biosensor.migratedev.decisioncore.cgm

import com.biosensor.migratedev.decisioncore.DecisionCore
import com.biosensor.migratedev.decisioncore.Transition

object CgmShortDecision : DecisionCore<CgmShortState, CgmShortEvent, CgmShortEffect> {
    override fun reduce(
        current: CgmShortState, event: CgmShortEvent
    ): Transition<CgmShortState, CgmShortEffect> = when (event) {
        is CgmShortEvent.ShortRequested -> when (current) {
            CgmShortState.Idle, is CgmShortState.Done, is CgmShortState.Failed -> {
                val session = CgmSession(
                    event.sessionId, event.deviceId, event.userId, event.patchId)
                Transition(
                    CgmShortState.Sending(session, event.purpose),
                    listOf(CgmShortEffect.SendCommand(session, event.purpose)))
            }
            else -> Transition(current)
        }

        is CgmShortEvent.CommandAccepted -> when (current) {
            is CgmShortState.Sending -> if (current.session.id == event.sessionId) {
                Transition(CgmShortState.WaitingAck(current.session, current.purpose))
            } else Transition(current)
            else -> Transition(current)
        }

        is CgmShortEvent.AckReceived -> when (current) {
            is CgmShortState.WaitingAck ->
                if (current.session.id == event.sessionId && current.purpose == event.purpose) {
                    Transition(
                        CgmShortState.Done(
                            current.session, current.purpose, event.atMillis
                        )
                    )
                } else Transition(current)
            else -> Transition(current)
        }

        is CgmShortEvent.CommandRejected -> current.fail(event.sessionId, event.reason)
        is CgmShortEvent.CommandTimeout -> current.fail(event.sessionId, "命令超时")
        is CgmShortEvent.DeviceDisconnected -> current.fail(event.sessionId, "设备断开")
    }

    private fun CgmShortState.fail(
        sessionId: String, reason: String
    ): Transition<CgmShortState, CgmShortEffect> =
        if (this is CgmShortState.Pending && session.id == sessionId) {
            Transition(CgmShortState.Failed(session, reason, purpose))
        } else Transition(this)
}
