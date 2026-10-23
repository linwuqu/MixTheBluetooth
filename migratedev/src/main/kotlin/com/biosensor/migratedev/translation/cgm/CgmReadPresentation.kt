package com.biosensor.migratedev.translation.cgm

import com.biosensor.migratedev.decisioncore.cgm.CgmReadPhase
import com.biosensor.migratedev.decisioncore.cgm.CgmReadState
import com.biosensor.migratedev.decisioncore.cgm.CgmRecord

data class CgmDataSummary(
    val recordCount: Int = 0,
    /** EIS1/EIS2 分开计数；`eisPoints` 是两路之和，旧界面只用了总数。 */
    val eis1Points: Int = 0,
    val eis2Points: Int = 0,
    val caPoints: Int = 0,
    val segments: Int = 0,
    val firstTime: String? = null,
    val lastTime: String? = null,
    /** 测量组数：类型 1（EIS1）的 LOG 行数，新旧格式都按它计。 */
    val measurements: Int = 0,
    val summaries: Int = 0,
    val lastSummaryAt: String? = null,
    val lastSummaryEis1: String? = null,
    val lastSummaryEis2: String? = null,
    val lastSummaryCa: String? = null,
) {
    val eisPoints: Int get() = eis1Points + eis2Points
}

/**
 * 看板要显示的记录。
 * 收集校验前显示实时累积;校验后显示本次结论里的原始记录(含边界标记)。
 * FAILED 用累积:超时失败时还没有校验结论。
 */
internal val CgmReadState.displayRecords: List<CgmRecord>
    get() = when (phase) {
        CgmReadPhase.WRITING, CgmReadPhase.STOPPED, CgmReadPhase.ERROR ->
            report?.receivedRecords ?: records
        else -> records
    }

internal fun summarizeRecords(records: List<CgmRecord>): CgmDataSummary {
    val logs = records.filterIsInstance<CgmRecord.Log>()
    val times = logs.mapNotNull { it.measuredAt }
    val summaries = records.filterIsInstance<CgmRecord.Summarize>()
    val lastSummary = summaries.lastOrNull()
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
        lastSummaryEis1 = lastSummary?.eis1Summary,
        lastSummaryEis2 = lastSummary?.eis2Summary,
        lastSummaryCa = lastSummary?.caSummary,
    )
}
