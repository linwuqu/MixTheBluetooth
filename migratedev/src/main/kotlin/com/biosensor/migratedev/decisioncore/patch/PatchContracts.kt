package com.biosensor.migratedev.decisioncore.patch

import java.time.LocalDate

private const val SHORT_ID_LENGTH = 8

data class PatchInfo(
    val patchId: String,
    val modelId: Int? = null,
    val lotNo: String? = null,
    val manufacturedOn: LocalDate? = null,
    val expiresOn: LocalDate? = null,
    val maxUseMinutes: Int? = null,
    val manufacturer: String? = null,
    val traceabilityId: String? = null,
    val createdAtMillis: Long = 0L,
    val firstSyncAtMillis: Long? = null,
    val lastDataPointAtMillis: Long? = null,
) {
    val shortId: String get() = patchId.take(SHORT_ID_LENGTH)

    val usageMillis: Long?
        get() {
            val start = firstSyncAtMillis ?: return null
            val end = lastDataPointAtMillis ?: return null
            return (end - start).coerceAtLeast(0)
        }

    fun expiredAt(today: LocalDate): Boolean = expiresOn?.let { today > it } ?: false

    fun overLimit(): Boolean {
        val used = usageMillis ?: return false
        val max = maxUseMinutes ?: return false
        return used > max * 60_000L
    }
}

data class PatchUse(
    val info: PatchInfo,
    val userId: String,
    val deviceId: String,
    val createdAtMillis: Long,
    val endedAtMillis: Long? = null,
) {
    val patchId: String get() = info.patchId
    val shortId: String get() = info.patchId.take(SHORT_ID_LENGTH)
    val active: Boolean get() = endedAtMillis == null
    val firstSyncAtMillis: Long? get() = info.firstSyncAtMillis
    val lastDataPointAtMillis: Long? get() = info.lastDataPointAtMillis
    val usageMillis: Long? get() = info.usageMillis

    fun expiredAt(today: LocalDate): Boolean = info.expiredAt(today)

    fun overLimit(): Boolean = info.overLimit()
}

data class PatchDataPoint(
    val patchId: String,
    val measuredAtMillis: Long,
)

data class PatchUseSnapshot(
    val patchId: String,
    val active: Boolean,
    val firstSyncAtMillis: Long?,
    val lastDataPointAtMillis: Long?,
    val expired: Boolean,
    val overLimit: Boolean,
) {
    val synced: Boolean get() = firstSyncAtMillis != null
}

interface PatchGate {
    fun snapshot(): PatchUseSnapshot?
}

fun patchWarnings(use: PatchUseSnapshot): List<String> = buildList {
    if (use.expired) add("贴片已超过有效期，建议更换")
    if (use.overLimit) add("使用时长已超过上限，建议更换")
}

enum class PatchPhase {
    IDLE,

    SCANNING,

    BINDING;

    val scanning: Boolean get() = this != IDLE
}

data class PatchState(
    val phase: PatchPhase = PatchPhase.IDLE,
    val userId: String = "",
    val deviceId: String = "",
    val activeUse: PatchUse? = null,
    val recentUses: List<PatchUse> = emptyList(),
    val loaded: Boolean = false,
    val sessionError: String? = null,
    val message: String? = null,
    val warning: String? = null,
    val history: PatchHistoryState = PatchHistoryState.Idle,
    val measurements: Map<String, PatchHistoryResult> = emptyMap(),
)

sealed interface PatchEvent {
    data class SessionRequested(val userId: String, val deviceId: String) : PatchEvent

    data class UsesLoaded(
        val activeUse: PatchUse?,
        val recentUses: List<PatchUse>,
    ) : PatchEvent

    data class LoadFailed(val reason: String) : PatchEvent

    data object ScanRequested : PatchEvent

    data class ScanDismissed(val reason: String? = null) : PatchEvent

    data class CodeScanned(
        val text: String?,
        val rawBytes: ByteArray?,
        val atMillis: Long,
    ) : PatchEvent

    data object Bound : PatchEvent

    data class BindFailed(val reason: String) : PatchEvent

    data class SyncSucceeded(val patchId: String, val atMillis: Long) : PatchEvent

    data class DataPointsRecorded(val points: List<PatchDataPoint>) : PatchEvent

    data class HistoryRequested(val fromText: String, val toText: String) : PatchEvent

    data class MeasurementsRequested(
        val patchId: String,
        val fromText: String,
        val toText: String,
    ) : PatchEvent

    data class HistoryLoaded(
        val result: PatchHistoryResult,
        val fromText: String = "",
        val toText: String = "",
    ) : PatchEvent

    data class MeasurementsLoaded(
        val patchId: String,
        val result: PatchHistoryResult,
        val fromText: String = "",
        val toText: String = "",
    ) : PatchEvent
}

sealed interface PatchEffect {
    data class LoadUses(val userId: String, val deviceId: String) : PatchEffect

    data class Bind(
        val userId: String,
        val deviceId: String,
        val code: PatchCode,
        val atMillis: Long,
    ) : PatchEffect

    data class RecordFirstSync(
        val patchId: String,
        val atMillis: Long,
    ) : PatchEffect

    data class RecordDataPoints(
        val points: List<PatchDataPoint>,
    ) : PatchEffect

    data class LoadHistory(val query: PatchHistoryQuery) : PatchEffect

    data class LoadMeasurements(
        val patchId: String,
        val fromText: String,
        val toText: String,
    ) : PatchEffect
}

data class PatchHistoryQuery(
    val userId: String,
    val deviceId: String,
    val fromText: String,
    val toText: String,
    val limit: Int = 200,
)

sealed interface PatchHistoryResult {
    data class Ok(val items: List<PatchHistoryItem>) : PatchHistoryResult

    data object NotConfigured : PatchHistoryResult

    data class Failed(val reason: String) : PatchHistoryResult
}

data class PatchHistoryItem(
    val patchId: String,
    val lotNo: String?,
    val manufacturer: String?,
    val createdAtMillis: Long,
    val firstSyncAtMillis: Long?,
    val lastDataPointAtMillis: Long?,
    val endedAtMillis: Long?,
) {
    val shortId: String get() = patchId.take(SHORT_ID_LENGTH)
}

sealed interface PatchHistoryState {
    data object Idle : PatchHistoryState

    data object Loading : PatchHistoryState

    data class Loaded(
        val fromText: String,
        val toText: String,
        val items: List<PatchHistoryItem>,
    ) : PatchHistoryState

    data object NotConfigured : PatchHistoryState

    data class Failed(val reason: String) : PatchHistoryState
}
