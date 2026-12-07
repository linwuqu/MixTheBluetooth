package com.biosensor.migratedev.decisioncore.cgm

enum class CgmCommandPurpose { SYNC_TIME, READ_ALL, DELETE }

enum class StopReason { COMPLETED, TIMEOUT, USER_CANCEL, RETRY_EXHAUSTED, RECONNECT_FAILED }

data class CgmSession(
    val id: String,
    val deviceId: String,
    val userId: String = "",
    val patchId: String? = null,
)

sealed interface CgmRecord {
    val text: String

    data class Eis(
        val seq: Int,
        val ts: Int,
        val v1: String,
        val v2: String,
        val v3: String,
        val v4: String,
        override val text: String,
        val channel: Int = 1,
    ) : CgmRecord

    data class Ca(val seq: Int, val value: String, override val text: String) : CgmRecord

    data class Log(
        val round: Int,
        val type: Int,
        val pointCount: Int,
        val measuredAt: String,
        override val text: String,
    ) : CgmRecord

    data class Summarize(
        val patchId: String?,
        val measuredAt: String,
        val values: List<String>,
        override val text: String,
    ) : CgmRecord

    data class Marker(val kind: MarkerKind, override val text: String) : CgmRecord

    data class Invalid(override val text: String) : CgmRecord
}

enum class MarkerKind { START, END }

data class CgmFileAppendResult(
    val path: String, val addedSegments: Int, val duplicateSegments: Int,
    val addedPoints: Int, val duplicatePoints: Int, val totalPoints: Int,
    val addedSummaries: Int = 0,
    val duplicateSummaries: Int = 0,
    val addedGroups: Int = 0,
    val duplicateGroups: Int = 0,
    val groupCount: Int = 0,
)

data class CgmPatchDataPoint(
    val patchId: String,
    val measuredAtMillis: Long,
)

data class CgmReadReport(
    val receivedRecords: List<CgmRecord>,
    val checks: List<ValidationCheck>,
    val storage: CgmFileAppendResult? = null
)

enum class CgmReadPhase {
    IDLE, SENDING, RECEIVING, WRITING, RECONNECTING, STOPPED, FAILED, ERROR;

    val running: Boolean
        get() = this == SENDING || this == RECEIVING || this == WRITING || this == RECONNECTING

    val holdingSession: Boolean
        get() = running || this == FAILED
}

data class CgmReadState(
    val phase: CgmReadPhase = CgmReadPhase.IDLE,
    val session: CgmSession? = null,
    val retryCount: Int = 0,
    val records: List<CgmRecord> = emptyList(),
    val report: CgmReadReport? = null,
    val message: String? = null,
    val stopReason: StopReason? = null,
)

sealed interface CgmReadEvent {
    data class ReadRequested(
        val sessionId: String,
        val deviceId: String,
        val userId: String = "",
    ) : CgmReadEvent
    data class CommandAccepted(val sessionId: String) : CgmReadEvent
    data class RecordsProduced(
        val sessionId: String,
        val records: List<CgmRecord>,
        val conclusion: ValidationConclusion? = null
    ) : CgmReadEvent
    data class CommandTimeout(val sessionId: String) : CgmReadEvent
    data class DeviceDisconnected(val sessionId: String) : CgmReadEvent
    data class DeviceReconnected(val sessionId: String) : CgmReadEvent
    data class DeviceReconnectFailed(val sessionId: String, val reason: String) : CgmReadEvent
    data class FileWritten(
        val sessionId: String, val path: String, val result: CgmFileAppendResult? = null,
        val writtenAtMillis: Long = 0L,
        val dataPoints: List<CgmPatchDataPoint> = emptyList(),
    ) : CgmReadEvent
    data class FileWriteFailed(val sessionId: String, val message: String) : CgmReadEvent
    data class StopCurrent(val deviceId: String) : CgmReadEvent
    data object ResetError : CgmReadEvent
}

sealed interface CgmReadEffect {
    data class StartRead(val session: CgmSession) : CgmReadEffect
    data class RetryRead(val session: CgmSession, val reason: String) : CgmReadEffect
    data class WriteFile(
        val session: CgmSession,
        val groups: List<GroupDto>,
    ) : CgmReadEffect
    data class StopRuntime(val session: CgmSession?, val reason: StopReason) : CgmReadEffect
}

sealed interface CgmShortState {
    data object Idle : CgmShortState

    sealed interface Pending : CgmShortState {
        val session: CgmSession
        val purpose: CgmCommandPurpose
    }

    data class Sending(
        override val session: CgmSession, override val purpose: CgmCommandPurpose
    ) : Pending

    data class WaitingAck(
        override val session: CgmSession, override val purpose: CgmCommandPurpose
    ) : Pending

    data class Done(
        val session: CgmSession,
        val purpose: CgmCommandPurpose,
        val atMillis: Long = 0L,
    ) : CgmShortState
    data class Failed(
        val session: CgmSession, val reason: String, val purpose: CgmCommandPurpose
    ) : CgmShortState
}

sealed interface CgmShortEvent {
    data class ShortRequested(
        val sessionId: String,
        val deviceId: String,
        val purpose: CgmCommandPurpose,
        val userId: String = "",
        val patchId: String? = null,
    ) : CgmShortEvent
    data class CommandAccepted(val sessionId: String) : CgmShortEvent
    data class AckReceived(
        val sessionId: String,
        val purpose: CgmCommandPurpose,
        val atMillis: Long = 0L,
    ) : CgmShortEvent

    /** 设备明确回 Error(例如固件不接受当前 TIME 格式)。 */
    data class CommandRejected(val sessionId: String, val reason: String) : CgmShortEvent
    data class CommandTimeout(val sessionId: String) : CgmShortEvent
    data class DeviceDisconnected(val sessionId: String) : CgmShortEvent
}

sealed interface CgmShortEffect {
    data class SendCommand(val session: CgmSession, val purpose: CgmCommandPurpose) : CgmShortEffect
}
