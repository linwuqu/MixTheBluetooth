package com.biosensor.migratedev.translation.cgm

import com.biosensor.migratedev.decisioncore.cgm.CgmReadPhase
import com.biosensor.migratedev.decisioncore.cgm.CgmReadState
import com.biosensor.migratedev.decisioncore.cgm.CgmRecord

data class CgmDataSummary(
    val recordCount: Int = 0,
    val eisPoints: Int = 0,
    val caPoints: Int = 0,
    val segments: Int = 0,
    val firstTime: String? = null,
    val lastTime: String? = null,
    val measurements: Int = 0,
    val summaries: Int = 0,
    val lastSummaryAt: String? = null,
    val lastSummaryEis: String? = null,
    val lastSummaryCa: String? = null,
)

internal val CgmReadState.displayRecords: List<CgmRecord>
    get() = when (phase) {
        CgmReadPhase.WRITING, CgmReadPhase.STOPPED, CgmReadPhase.ERROR ->
            report?.receivedRecords ?: records
        else -> records
    }

internal fun summarizeRecords(records: List<CgmRecord>): CgmDataSummary {
    val logs = records.filterIsInstance<CgmRecord.Log>()
    val times = logs.map { it.measuredAt }
    val summaries = records.filterIsInstance<CgmRecord.Summarize>()
    val lastSummary = summaries.lastOrNull()
    val values = lastSummary?.values.orEmpty()
    return CgmDataSummary(
        recordCount = records.size,
        eisPoints = records.count { it is CgmRecord.Eis },
        caPoints = records.count { it is CgmRecord.Ca },
        segments = logs.size,
        firstTime = times.firstOrNull(), lastTime = times.lastOrNull(),
        measurements = logs.count { it.type == 1 },
        summaries = summaries.size,
        lastSummaryAt = lastSummary?.measuredAt,
        lastSummaryEis = values.getOrNull(1),
        lastSummaryCa = values.getOrNull(0),
    )
}
