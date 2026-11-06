package com.biosensor.migratedev.decisioncore.cgm

import com.biosensor.migratedev.decisioncore.DecisionCore
import com.biosensor.migratedev.decisioncore.Transition

object CgmReadDecision : DecisionCore<CgmReadState, CgmReadEvent, CgmReadEffect> {
    private const val RETRY_LIMIT = 3

    override fun reduce(
        current: CgmReadState, event: CgmReadEvent
    ): Transition<CgmReadState, CgmReadEffect> = when (event) {
        is CgmReadEvent.ReadRequested -> onRequested(current, event)
        is CgmReadEvent.CommandAccepted -> onAccepted(current, event)
        is CgmReadEvent.RecordsProduced -> onRecords(current, event)
        is CgmReadEvent.CommandTimeout -> onTimeout(current, event)
        is CgmReadEvent.DeviceDisconnected -> onDisconnected(current, event)
        is CgmReadEvent.DeviceReconnected -> onReconnected(current, event)
        is CgmReadEvent.DeviceReconnectFailed -> onReconnectFailed(current, event)
        is CgmReadEvent.FileWritten -> onFileWritten(current, event)
        is CgmReadEvent.FileWriteFailed -> onFileWriteFailed(current, event)
        is CgmReadEvent.StopCurrent -> onStop(current, event)
        CgmReadEvent.ResetError ->
            if (current.phase == CgmReadPhase.ERROR) Transition(CgmReadState()) else Transition(current)
    }

    private fun onRequested(
        current: CgmReadState, event: CgmReadEvent.ReadRequested
    ): Transition<CgmReadState, CgmReadEffect> {
        if (current.phase.running) return Transition(current)
        val session = CgmSession(event.sessionId, event.deviceId, event.userId)
        return Transition(
            CgmReadState(phase = CgmReadPhase.SENDING, session = session),
            listOf(CgmReadEffect.StartRead(session)))
    }

    private fun onAccepted(
        current: CgmReadState, event: CgmReadEvent.CommandAccepted
    ): Transition<CgmReadState, CgmReadEffect> {
        val from = current.phase
        if ((from != CgmReadPhase.SENDING && from != CgmReadPhase.FAILED) ||
            !current.isFor(event.sessionId)
        ) return Transition(current)
        return Transition(
            current.copy(phase = CgmReadPhase.RECEIVING, records = emptyList(), message = null))
    }

    private fun onRecords(
        current: CgmReadState, event: CgmReadEvent.RecordsProduced
    ): Transition<CgmReadState, CgmReadEffect> {
        if (current.phase != CgmReadPhase.RECEIVING || !current.isFor(event.sessionId)) {
            return Transition(current)
        }
        val accumulated = current.records + event.records
        val conclusion = event.conclusion
            ?: return Transition(current.copy(records = accumulated))

        val session = requireNotNull(current.session)
        val attempt = current.retryCount + 1
        val report = CgmReadReport(
            receivedRecords = CacheBoundaryTrimmer.trim(accumulated).ifEmpty { accumulated },
            checks = current.report?.checks.orEmpty() +
                conclusion.checks.map {
                    if (attempt == 1) it else it.copy(name = "第 $attempt 次 · ${it.name}")
                })

        if (conclusion.complete) {
            return Transition(
                current.copy(
                    phase = CgmReadPhase.WRITING, records = accumulated, report = report),
                listOf(CgmReadEffect.WriteFile(session, conclusion.groups)))
        }
        return failAndRetry(
            current, conclusion.reason ?: "校验未通过", report = report, records = accumulated)
    }

    private fun onTimeout(
        current: CgmReadState, event: CgmReadEvent.CommandTimeout
    ): Transition<CgmReadState, CgmReadEffect> {
        if (!current.isFor(event.sessionId)) return Transition(current)
        val session = requireNotNull(current.session)
        return when (current.phase) {
            CgmReadPhase.SENDING -> Transition(
                current.copy(phase = CgmReadPhase.FAILED, message = "发送超时"),
                listOf(CgmReadEffect.StopRuntime(session, StopReason.TIMEOUT)))
            CgmReadPhase.RECEIVING -> failAndRetry(current, "接收超时")
            else -> Transition(current)
        }
    }

    private fun onDisconnected(
        current: CgmReadState, event: CgmReadEvent.DeviceDisconnected
    ): Transition<CgmReadState, CgmReadEffect> {
        if (!current.phase.holdingSession || !current.isFor(event.sessionId)) {
            return Transition(current)
        }
        return Transition(
            current.copy(phase = CgmReadPhase.RECONNECTING, retryCount = 0))
    }

    private fun onReconnected(
        current: CgmReadState, event: CgmReadEvent.DeviceReconnected
    ): Transition<CgmReadState, CgmReadEffect> {
        if (current.phase != CgmReadPhase.RECONNECTING || !current.isFor(event.sessionId)) {
            return Transition(current)
        }
        val session = requireNotNull(current.session)
        return Transition(
            current.copy(phase = CgmReadPhase.RECEIVING, records = emptyList()),
            listOf(CgmReadEffect.RetryRead(session, "重连后重读")))
    }

    private fun onReconnectFailed(
        current: CgmReadState, event: CgmReadEvent.DeviceReconnectFailed
    ): Transition<CgmReadState, CgmReadEffect> {
        if (current.phase != CgmReadPhase.RECONNECTING || !current.isFor(event.sessionId)) {
            return Transition(current)
        }
        val session = requireNotNull(current.session)
        return Transition(
            current.copy(
                phase = CgmReadPhase.FAILED,
                retryCount = current.retryCount + 1,
                message = event.reason),
            listOf(CgmReadEffect.StopRuntime(session, StopReason.RECONNECT_FAILED)))
    }

    private fun onFileWritten(
        current: CgmReadState, event: CgmReadEvent.FileWritten
    ): Transition<CgmReadState, CgmReadEffect> {
        if (current.phase != CgmReadPhase.WRITING || !current.isFor(event.sessionId)) {
            return Transition(current)
        }
        val session = requireNotNull(current.session)
        val previous = current.report
        val detail = event.result
            ?.let { "新增 ${it.addedPoints} 点，文件重复 ${it.duplicatePoints} 点" }
            ?: "保存完成: ${event.path}"
        return Transition(
            current.copy(
                phase = CgmReadPhase.STOPPED,
                stopReason = StopReason.COMPLETED,
                report = previous?.copy(
                    storage = event.result,
                    checks = previous.checks + ValidationCheck("文件保存", true, detail))),
            listOf(CgmReadEffect.StopRuntime(session, StopReason.COMPLETED)))
    }

    private fun onFileWriteFailed(
        current: CgmReadState, event: CgmReadEvent.FileWriteFailed
    ): Transition<CgmReadState, CgmReadEffect> {
        if (current.phase != CgmReadPhase.WRITING || !current.isFor(event.sessionId)) {
            return Transition(current)
        }
        val previous = current.report
        return Transition(
            current.copy(
                phase = CgmReadPhase.ERROR,
                message = event.message,
                report = previous?.copy(
                    checks = previous.checks + ValidationCheck("文件追加", false, event.message))))
    }

    private fun onStop(
        current: CgmReadState, event: CgmReadEvent.StopCurrent
    ): Transition<CgmReadState, CgmReadEffect> {
        val session = current.session
        if (session == null || session.deviceId != event.deviceId) return Transition(current)
        return Transition(
            current.copy(
                phase = CgmReadPhase.STOPPED,
                stopReason = StopReason.USER_CANCEL,
                report = current.report?.copy(receivedRecords = current.records)),
            listOf(CgmReadEffect.StopRuntime(session, StopReason.USER_CANCEL)))
    }

    private fun failAndRetry(
        current: CgmReadState,
        reason: String,
        report: CgmReadReport? = current.report,
        records: List<CgmRecord> = current.records,
    ): Transition<CgmReadState, CgmReadEffect> {
        val session = requireNotNull(current.session)
        val attempt = current.retryCount + 1
        return Transition(
            current.copy(
                phase = CgmReadPhase.FAILED, retryCount = attempt,
                records = records, report = report, message = reason),
            listOf(
                if (attempt > RETRY_LIMIT) CgmReadEffect.StopRuntime(session, StopReason.RETRY_EXHAUSTED)
                else CgmReadEffect.RetryRead(session, reason)))
    }

    private fun CgmReadState.isFor(sessionId: String): Boolean = session?.id == sessionId
}
