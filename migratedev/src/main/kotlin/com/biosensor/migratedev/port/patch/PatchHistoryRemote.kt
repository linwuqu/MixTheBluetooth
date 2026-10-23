package com.biosensor.migratedev.port.patch

import com.biosensor.migratedev.decisioncore.patch.PatchHistoryQuery
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryResult

/**
 * 历史数据的后端能力：App 不存历史，只把当前设备与时间范围转给后端。
 *
 * 接口还没写，所以默认实现全部返回 `NotConfigured`；接口就绪后只换这一个适配器，
 * 决策核、翻译层、UI 都不动。
 */
interface PatchHistoryRemote {
    suspend fun query(query: PatchHistoryQuery): PatchHistoryResult

    suspend fun measurements(useId: String, fromText: String, toText: String): PatchHistoryResult
}

object UnconfiguredHistoryRemote : PatchHistoryRemote {
    override suspend fun query(query: PatchHistoryQuery): PatchHistoryResult =
        PatchHistoryResult.NotConfigured

    override suspend fun measurements(
        useId: String,
        fromText: String,
        toText: String,
    ): PatchHistoryResult = PatchHistoryResult.NotConfigured
}
