package com.biosensor.migratedev.translation.cgm

import com.biosensor.migratedev.decisioncore.cgm.CgmReadPhase
import com.biosensor.migratedev.decisioncore.cgm.CgmReadState
import com.biosensor.migratedev.decisioncore.cgm.CgmRecord

data class CgmDataSummary(
    val recordCount: Int = 0,
    val eis1Points: Int = 0,
    val eis2Points: Int = 0,
    val caPoints: Int = 0,
    val segments: Int = 0,
    val firstTime: String? = null,
    val lastTime: String? = null,
    val measurements: Int = 0,
    val summaries: Int = 0,
    val lastSummaryAt: String? = null,
    val lastSummaryEis1: String? = null,
    val lastSummaryEis2: String? = null,
    val lastSummaryCa: String? = null,
    val version2: Boolean = false,
) {
    val eisPoints: Int get() = eis1Points + eis2Points
}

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
    val version2 = logs.any { it.type == 4 } ||
        records.any {
            it is CgmRecord.Eis && (it.channel == 2 || it.text.startsWith("EIS1:"))
        } ||
        summaries.any { it.values.size >= 3 }
    val lastSummary = summaries.lastOrNull()
    val values = lastSummary?.values.orEmpty()
    return CgmDataSummary(
        recordCount = records.size,
        eis1Points = records.count { it is CgmRecord.Eis && it.channel == 1 },
        eis2Points = records.count { it is CgmRecord.Eis && it.channel == 2 },
        caPoints = records.count { it is CgmRecord.Ca },
        segments = logs.size,
        firstTime = times.firstOrNull(), lastTime = times.lastOrNull(),
        measurements = logs.count { it.type == 1 },
        summaries = summaries.size,
        lastSummaryAt = lastSummary?.measuredAt,
        lastSummaryEis1 = if (version2) values.getOrNull(0) else values.getOrNull(1),
        lastSummaryEis2 = if (version2) values.getOrNull(1) else null,
        lastSummaryCa = if (version2) values.getOrNull(2) else values.getOrNull(0),
        version2 = version2,
    )
}
