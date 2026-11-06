package com.biosensor.migratedev.port.patch

import com.biosensor.migratedev.database.PatchUse as PatchUseRow
import com.biosensor.migratedev.database.SensorPatch as SensorPatchRow
import com.biosensor.migratedev.decisioncore.patch.PatchCode
import com.biosensor.migratedev.decisioncore.patch.PatchEffect
import com.biosensor.migratedev.decisioncore.patch.PatchEvent
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryQuery
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryResult
import com.biosensor.migratedev.decisioncore.patch.PatchInfo
import com.biosensor.migratedev.decisioncore.patch.PatchUse
import com.biosensor.migratedev.port.adapter.localport.SqlStore
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

class PatchPortAdapter(
    private val sql: SqlStore,
    private val historyRemote: PatchHistoryRemote = UnconfiguredHistoryRemote,
) : PatchPort {

    private val bindMutex = Mutex()

    override fun execute(effect: PatchEffect): Flow<PatchEvent> = when (effect) {
        is PatchEffect.LoadUses -> loadUses(effect.userId, effect.deviceId)

        is PatchEffect.Bind -> bind(
            effect.userId, effect.deviceId, effect.code, effect.atMillis
        )

        is PatchEffect.RecordFirstSync -> recordFirstSync(effect)

        is PatchEffect.RecordDataPoints -> recordDataPoints(effect)

        is PatchEffect.LoadHistory -> loadHistory(effect.query)

        is PatchEffect.LoadMeasurements -> loadMeasurements(
            effect.patchId, effect.fromText, effect.toText
        )
    }.flowOn(Dispatchers.IO)

    private fun loadUses(userId: String, deviceId: String): Flow<PatchEvent> = flow {
        val result = runCatching {
            val rows = sql.patchUse.selectByDevice(userId, deviceId).executeAsList()
            val uses = rows.map(::toDomain)
            PatchEvent.UsesLoaded(
                activeUse = uses.firstOrNull { it.active },
                recentUses = uses,
            )
        }.getOrElse {
            Timber.tag(PATCH_TAG).e(it, "读取贴片周期失败 设备=%s", deviceId)
            PatchEvent.LoadFailed(it.message ?: "读取贴片信息失败")
        }
        emit(result)
    }

    private fun bind(
        userId: String,
        deviceId: String,
        code: PatchCode,
        atMillis: Long,
    ): Flow<PatchEvent> = flow {
        val result = runCatching {
            bindMutex.withLock { doBind(userId, deviceId, code, atMillis) }
        }.getOrElse {
            Timber.tag(PATCH_TAG).e(it, "绑定贴片失败 设备=%s", deviceId)
            PatchEvent.BindFailed(it.message ?: "保存贴片绑定失败")
        }
        Timber.tag(PATCH_TAG).i(
            "绑定 设备=%s 贴片=%s 结果=%s", deviceId, code.patchId, result::class.simpleName
        )
        emit(result)
    }

    private fun doBind(
        userId: String,
        deviceId: String,
        code: PatchCode,
        atMillis: Long,
    ): PatchEvent {
        val existing = sql.patchUse
            .selectByPatch(userId, deviceId, code.patchId)
            .executeAsOneOrNull()
        if (existing != null) {
            return if (existing.endedAtMillis == null) {
                PatchEvent.BindFailed("该贴片正在使用中")
            } else {
                PatchEvent.BindFailed("该贴片已使用过，请更换新贴片")
            }
        }

        val activeKey = "$userId:$deviceId"
        sql.transaction {
            sql.sensorPatch.insertIgnore(
                patchId = code.patchId,
                modelId = code.modelId?.toLong(),
                lotNo = code.lotNo,
                manufacturedOn = code.manufacturedOn?.toString(),
                expiresOn = code.expiresOn?.toString(),
                maxUseMinutes = code.maxUseMinutes?.toLong(),
                manufacturer = code.manufacturer,
                traceabilityId = code.traceabilityId,
                createdAtMillis = atMillis,
            )
            sql.sensorPatch.updateStatic(
                modelId = code.modelId?.toLong(),
                lotNo = code.lotNo,
                manufacturedOn = code.manufacturedOn?.toString(),
                expiresOn = code.expiresOn?.toString(),
                maxUseMinutes = code.maxUseMinutes?.toLong(),
                manufacturer = code.manufacturer,
                traceabilityId = code.traceabilityId,
                patchId = code.patchId,
            )
            sql.patchUse.endActive(endedAtMillis = atMillis, activeKey = activeKey)
            sql.patchUse.insert(
                userId = userId,
                deviceId = deviceId,
                patchId = code.patchId,
                activeKey = activeKey,
                createdAtMillis = atMillis,
                endedAtMillis = null,
            )
        }
        return PatchEvent.Bound
    }

    private fun recordFirstSync(effect: PatchEffect.RecordFirstSync): Flow<PatchEvent> = flow {
        runCatching {
            sql.sensorPatch.recordFirstSync(
                firstSyncAtMillis = effect.atMillis,
                patchId = effect.patchId,
            )
        }.onFailure {
            Timber.tag(PATCH_TAG).e(it, "记录首次对时失败 贴片=%s", effect.patchId)
        }
    }

    private fun recordDataPoints(effect: PatchEffect.RecordDataPoints): Flow<PatchEvent> = flow {
        runCatching {
            sql.transaction {
                effect.points.forEach { point ->
                    sql.sensorPatch.recordLastDataPointIfGreater(
                        point.measuredAtMillis,
                        point.patchId,
                        point.measuredAtMillis,
                    )
                }
            }
        }.onFailure {
            Timber.tag(PATCH_TAG).e(it, "更新最后数据点失败 贴片数=%d", effect.points.size)
        }
    }

    private fun loadHistory(query: PatchHistoryQuery): Flow<PatchEvent> = flow {
        val result = runCatching { historyRemote.query(query) }.getOrElse {
            PatchHistoryResult.Failed(it.message ?: "历史查询失败")
        }
        emit(PatchEvent.HistoryLoaded(result, query.fromText, query.toText))
    }

    private fun loadMeasurements(
        patchId: String,
        fromText: String,
        toText: String,
    ): Flow<PatchEvent> = flow {
        val result = runCatching {
            historyRemote.measurements(patchId, fromText, toText)
        }.getOrElse {
            PatchHistoryResult.Failed(it.message ?: "测量明细查询失败")
        }
        emit(PatchEvent.MeasurementsLoaded(patchId, result, fromText, toText))
    }

    private fun toDomain(row: PatchUseRow): PatchUse {
        val info = sql.sensorPatch.selectById(row.patchId).executeAsOneOrNull()?.toInfo()
            ?: PatchInfo(patchId = row.patchId, createdAtMillis = row.createdAtMillis)
        return PatchUse(
            info = info,
            userId = row.userId,
            deviceId = row.deviceId,
            createdAtMillis = row.createdAtMillis,
            endedAtMillis = row.endedAtMillis,
        )
    }

    private companion object {
        const val PATCH_TAG = "Patch.Store"
    }
}

private fun SensorPatchRow.toInfo(): PatchInfo = PatchInfo(
    patchId = patchId,
    modelId = modelId?.toInt(),
    lotNo = lotNo,
    manufacturedOn = manufacturedOn?.toLocalDateOrNull(),
    expiresOn = expiresOn?.toLocalDateOrNull(),
    maxUseMinutes = maxUseMinutes?.toInt(),
    manufacturer = manufacturer,
    traceabilityId = traceabilityId,
    createdAtMillis = createdAtMillis,
    firstSyncAtMillis = firstSyncAtMillis,
    lastDataPointAtMillis = lastDataPointAtMillis,
)

private fun String.toLocalDateOrNull(): LocalDate? =
    runCatching { LocalDate.parse(this) }.getOrNull()
