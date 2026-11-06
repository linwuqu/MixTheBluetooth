package com.biosensor.migratedev.port.patch

import com.biosensor.migratedev.decisioncore.patch.PatchHistoryQuery
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryResult

interface PatchHistoryRemote {
    suspend fun query(query: PatchHistoryQuery): PatchHistoryResult

    suspend fun measurements(patchId: String, fromText: String, toText: String): PatchHistoryResult
}

object UnconfiguredHistoryRemote : PatchHistoryRemote {
    override suspend fun query(query: PatchHistoryQuery): PatchHistoryResult =
        PatchHistoryResult.NotConfigured

    override suspend fun measurements(
        patchId: String,
        fromText: String,
        toText: String,
    ): PatchHistoryResult = PatchHistoryResult.NotConfigured
}
