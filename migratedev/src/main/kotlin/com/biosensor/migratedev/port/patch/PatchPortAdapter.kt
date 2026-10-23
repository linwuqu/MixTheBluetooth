package com.biosensor.migratedev.port.patch

import com.biosensor.migratedev.database.PatchDataSegment
import com.biosensor.migratedev.database.PatchUse as PatchUseRow
import com.biosensor.migratedev.database.SensorPatch as SensorPatchRow
import com.biosensor.migratedev.decisioncore.cgm.CgmRecord
import com.biosensor.migratedev.decisioncore.cgm.CgmRecordParser
import com.biosensor.migratedev.decisioncore.cgm.SummaryFields
import com.biosensor.migratedev.decisioncore.patch.ArchiveBaseline
import com.biosensor.migratedev.decisioncore.patch.MeasurementGroup
import com.biosensor.migratedev.decisioncore.patch.PatchArchive
import com.biosensor.migratedev.decisioncore.patch.PatchCode
import com.biosensor.migratedev.decisioncore.patch.PatchEffect
import com.biosensor.migratedev.decisioncore.patch.PatchEvent
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryQuery
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryResult
import com.biosensor.migratedev.decisioncore.patch.PatchInfo
import com.biosensor.migratedev.decisioncore.patch.PatchSegment
import com.biosensor.migratedev.decisioncore.patch.PatchSegmentKind
import com.biosensor.migratedev.decisioncore.patch.PatchUse
import com.biosensor.migratedev.decisioncore.patch.PatchUseState
import com.biosensor.migratedev.decisioncore.patch.patchArchivePath
import com.biosensor.migratedev.port.adapter.localport.FileSpace
import com.biosensor.migratedev.port.adapter.localport.FileStore
import com.biosensor.migratedev.port.adapter.localport.SqlStore
import com.biosensor.migratedev.port.cgm.cgmCachePath
import java.io.FileNotFoundException
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.buffer
import timber.log.Timber

/**
 * 贴片使用周期的落库与归档适配器。
 *
 * 三层职责：
 * 1. 周期：读/建/结束 `patchUse`，绑定静态信息进 `sensorPatch`；
 * 2. 归档：读设备累计文件，按测量组切分，把新段追加进 `cgm/patches/{id}_{t}.txt`，
 *    同时写 `patchDataSegment` 账本；摘要前缀在这层换成 lease 的 patchId；
 * 3. 重建：对存量设备文件按时间窗口把段归到历史周期，幂等。
 *
 * 决策核不认 SQL/文件，所以所有映射都在这里完成。归档与重建各一把 Mutex：
 * 同一进程内串行，避免重复点击或重读把同一段写两次（段哈希仍做最后一道保险）。
 */
class PatchPortAdapter(
    private val sql: SqlStore,
    private val files: FileStore,
    private val historyRemote: PatchHistoryRemote = UnconfiguredHistoryRemote,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : PatchPort {

    private val bindMutex = Mutex()
    private val archiveMutex = Mutex()

    override fun execute(effect: PatchEffect): Flow<PatchEvent> = when (effect) {
        is PatchEffect.LoadUses -> loadUses(effect.userId, effect.deviceId)

        is PatchEffect.Bind -> bind(
            effect.userId, effect.deviceId, effect.code, effect.atMillis
        )

        is PatchEffect.RecordFirstSync -> recordFirstSync(effect.useId, effect.atMillis)

        is PatchEffect.ArchiveRead -> archiveRead(
            effect.useId, effect.devicePath, effect.writtenAtMillis
        )

        is PatchEffect.RebuildArchive -> rebuild(effect.userId, effect.deviceId)

        is PatchEffect.LoadHistory -> loadHistory(effect.query)

        is PatchEffect.LoadMeasurements -> loadMeasurements(
            effect.useId, effect.fromText, effect.toText
        )
    }.flowOn(Dispatchers.IO)

    // ── 周期读取 ────────────────────────────────────────────────

    private fun loadUses(userId: String, deviceId: String): Flow<PatchEvent> = flow {
        val result = runCatching {
            val rows = sql.patchUse.selectByDevice(userId, deviceId).executeAsList()
            val uses = rows.map(::toDomain)
            val active = uses.firstOrNull { it.state == PatchUseState.ACTIVE }
            PatchEvent.UsesLoaded(active, uses)
        }.getOrElse {
            Timber.tag(PATCH_TAG).e(it, "读取贴片周期失败 设备=%s", deviceId)
            PatchEvent.LoadFailed(it.message ?: "读取贴片信息失败")
        }
        emit(result)
    }

    // ── 绑定 ────────────────────────────────────────────────────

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
        // 同一设备同一枚只允许一个周期：ACTIVE 直接提示在用，ENDED 提示用过。
        val existing = sql.patchUse
            .selectByPatch(userId, deviceId, code.patchId)
            .executeAsOneOrNull()
        if (existing != null) {
            return if (existing.state == PatchUseState.ACTIVE.name) {
                PatchEvent.BindFailed("该贴片正在使用中")
            } else {
                PatchEvent.BindFailed("该贴片已使用过，请更换新贴片")
            }
        }

        sql.sensorPatch.upsert(
            patchId = code.patchId,
            schemaVersion = code.schemaVersion.toLong(),
            modelId = code.modelId?.toLong(),
            lotNo = code.lotNo,
            manufacturedOn = code.manufacturedOn?.toString(),
            expiresOn = code.expiresOn?.toString(),
            maxUseMinutes = code.maxUseMinutes?.toLong(),
            calibrationRef = code.calibrationRef,
            manufacturer = code.manufacturer,
            traceabilityId = code.traceabilityId,
            rawPayload = code.rawPayload,
            parsedAtMillis = atMillis,
        )

        // 设备文件基线：绑定前已有的段不算新周期；尾段哈希防止文件被重建后误认。
        val snapshot = readDeviceSnapshot(deviceId)
        val baseline = ArchiveBaseline.of(snapshot.segments)

        sql.patchUse.selectActive(userId, deviceId).executeAsOneOrNull()?.let { active ->
            sql.patchUse.endActive(atMillis, active.useId)
        }

        val useId = UUID.randomUUID().toString()
        sql.patchUse.insert(
            useId = useId,
            patchId = code.patchId,
            userId = userId,
            deviceId = deviceId,
            boundAtMillis = atMillis,
            firstSyncAtMillis = null,
            lastDataPointAtMillis = null,
            lastMeasuredAtText = null,
            endedAtMillis = null,
            state = PatchUseState.ACTIVE.name,
            activeKey = "$userId:$deviceId",
            archivePath = patchArchivePath(code.patchId, atMillis),
            archivedSegments = 0,
            archivedMeasurements = 0,
            archivedPoints = 0,
            lastUploadAtMillis = null,
            lastUploadResultId = null,
            baselineDeviceBytes = snapshot.bytes,
            baselineSegmentCount = baseline.segmentCount.toLong(),
            baselineTailSha256 = baseline.tailSha256,
            lastSummaryAtText = null,
            lastSummaryEis1 = null,
            lastSummaryEis2 = null,
            lastSummaryCa = null,
            createdAtMillis = atMillis,
        )
        return PatchEvent.Bound
    }

    private fun recordFirstSync(useId: String, atMillis: Long): Flow<PatchEvent> = flow {
        runCatching { sql.patchUse.recordFirstSync(atMillis, useId) }
            .onFailure { Timber.tag(PATCH_TAG).e(it, "记录首次对时失败 use=%s", useId) }
        // 无后续事件：翻译层已乐观更新；失败下次对时再写。
    }

    // ── 读完成后的归档 ──────────────────────────────────────────

    private fun archiveRead(
        useId: String,
        devicePath: String,
        writtenAtMillis: Long,
    ): Flow<PatchEvent> = flow {
        val event = runCatching {
            archiveMutex.withLock {
                doArchiveRead(useId, devicePath, writtenAtMillis)
            }
        }.getOrElse {
            Timber.tag(PATCH_TAG).e(it, "归档失败 use=%s", useId)
            PatchEvent.ArchiveFailed(it.message ?: "整理贴片数据失败")
        }
        emit(event)
    }

    private fun doArchiveRead(
        useId: String,
        devicePath: String,
        writtenAtMillis: Long,
    ): PatchEvent {
        val row = loadRow(useId) ?: error("贴片使用周期不存在")
        val archivePath = ensureArchivePath(row)

        val snapshot = readDeviceSnapshotByPath(devicePath)
        val candidates = PatchArchive.candidates(
            allSegments = snapshot.segments,
            baseline = ArchiveBaseline(
                row.baselineSegmentCount.toInt(),
                row.baselineTailSha256,
            ),
            firstSyncAtMillis = row.firstSyncAtMillis,
        )
        if (!candidates.baselineValid) {
            Timber.tag(PATCH_TAG).w(
                "设备文件基线失效 use=%s，按时间回退筛选", useId
            )
        }

        val existing = archiveHashes(row.useId, archivePath).toMutableSet()
        val pending = mutableListOf<PendingSegment>()
        for (group in candidates.groups) {
            if (!group.complete) {
                Timber.tag(PATCH_TAG).w("跳过不完整测量组 use=%s %s", useId, group.warning)
                continue
            }
            pending += collectGroup(group, row, existing)
        }

        if (pending.isNotEmpty()) {
            commit(pending, row, archivePath, writtenAtMillis, lastPointAt = writtenAtMillis)
        }

        val refreshed = toDomain(requireNotNull(loadRow(useId)))
        return PatchEvent.ArchiveCompleted(refreshed)
    }

    // ── 存量重建 ────────────────────────────────────────────────

    private fun rebuild(userId: String, deviceId: String): Flow<PatchEvent> = flow {
        val event = runCatching {
            archiveMutex.withLock { doRebuild(userId, deviceId) }
        }.getOrElse {
            Timber.tag(PATCH_TAG).e(it, "重建贴片归档失败 设备=%s", deviceId)
            PatchEvent.RebuildFinished(it.message ?: "重新整理贴片数据失败")
        }
        emit(event)
    }

    private fun doRebuild(userId: String, deviceId: String): PatchEvent {
        val rows = sql.patchUse.selectByDevice(userId, deviceId).executeAsList()
            .sortedBy { it.boundAtMillis }
        if (rows.isEmpty()) return PatchEvent.RebuildFinished()

        val snapshot = readDeviceSnapshot(deviceId)
        val groups = PatchArchive.groups(snapshot.segments)
        if (groups.isEmpty()) return PatchEvent.RebuildFinished()

        val incomplete = groups.count { !it.complete }
        val complete = groups.filter { it.complete }

        // 全局哈希：一个段只进一个周期；归档文件里的历史段也算（DB 丢过也能自愈）
        val existing = mutableSetOf<String>()
        for (row in rows) {
            existing += archiveHashes(row.useId, ensureArchivePath(row))
        }
        existing += sql.patchDataSegment
            .selectByDevice(userId, deviceId)
            .executeAsList()
            .map { it.segmentHash }

        val windows = rows.mapIndexed { index, row ->
            val start = row.firstSyncAtMillis?.minus(SYNC_TOLERANCE_MILLIS)
                ?: row.boundAtMillis
            val end = rows.getOrNull(index + 1)?.boundAtMillis ?: Long.MAX_VALUE
            start to end
        }

        // 先给每个测量组找唯一归属，再按周期批量写盘：
        // 一个组只可能落进一个窗口，找不到窗口的组只计一次「未归档」。
        val byUse = linkedMapOf<Int, MutableList<PendingSegment>>()
        var noTime = 0
        var outside = 0
        for (group in complete) {
            val at = group.logAtMillis
            if (at == null) {
                noTime++
                continue
            }
            val index = windows.indexOfFirst { (start, end) -> at >= start && at < end }
            if (index < 0) {
                outside++
                continue
            }
            byUse.getOrPut(index) { mutableListOf() }
                .addAll(collectGroup(group, rows[index], existing))
        }

        for ((index, pending) in byUse) {
            if (pending.isEmpty()) continue
            // 重建没有「收到时刻」，用设备 LOG 时间作为最后数据点，不伪造墙钟
            commit(
                pending = pending,
                row = rows[index],
                archivePath = ensureArchivePath(rows[index]),
                writtenAtMillis = nowMillis(),
                lastPointAt = pending.mapNotNull { it.logAtMillis }.maxOrNull(),
            )
        }

        val reason = buildList {
            if (incomplete > 0) add("$incomplete 个测量组不完整，未归档")
            if (noTime > 0) add("$noTime 个测量组没有可解析时间，未归档")
            if (outside > 0) add("$outside 个测量组不在任何使用周期内，未归档")
        }.takeIf { it.isNotEmpty() }?.joinToString("；")
        return PatchEvent.RebuildFinished(reason)
    }

    // ── 历史（后端） ────────────────────────────────────────────

    private fun loadHistory(query: PatchHistoryQuery): Flow<PatchEvent> = flow {
        val result = runCatching { historyRemote.query(query) }.getOrElse {
            PatchHistoryResult.Failed(it.message ?: "历史查询失败")
        }
        emit(PatchEvent.HistoryLoaded(result, query.fromText, query.toText))
    }

    private fun loadMeasurements(
        useId: String,
        fromText: String,
        toText: String,
    ): Flow<PatchEvent> = flow {
        val result = runCatching {
            historyRemote.measurements(useId, fromText, toText)
        }.getOrElse {
            PatchHistoryResult.Failed(it.message ?: "测量明细查询失败")
        }
        emit(PatchEvent.MeasurementsLoaded(useId, result, fromText, toText))
    }

    // ── 归档公共步骤 ────────────────────────────────────────────

    /** 从一个完整测量组里挑出「还没归档过」的段；只算待写，不落盘。 */
    private fun collectGroup(
        group: MeasurementGroup,
        row: PatchUseRow,
        existing: MutableSet<String>,
    ): List<PendingSegment> {
        val pending = mutableListOf<PendingSegment>()
        for (segment in group.segments) {
            if (segment.kind == PatchSegmentKind.OTHER) continue
            val summary = if (segment.kind == PatchSegmentKind.SUMMARY) {
                SummaryFields.parse(segment.lines.first())
            } else {
                null
            }
            if (segment.kind == PatchSegmentKind.SUMMARY && summary == null) {
                Timber.tag(PATCH_TAG).w("摘要行无法解析，跳过: %s", segment.lines.first())
                continue
            }
            if (summary?.patchId != null &&
                !summary.patchId.equals(row.patchId, ignoreCase = true)
            ) {
                Timber.tag(PATCH_TAG).w(
                    "摘要贴片号与周期不一致，跳过 use=%s summary=%s",
                    row.useId, summary.patchId
                )
                continue
            }

            val hash = PatchArchive.segmentHash(segment)
            if (!existing.add(hash)) continue

            val text = if (segment.kind == PatchSegmentKind.SUMMARY) {
                PatchArchive.stampSummary(segment.lines.first(), row.patchId)
            } else {
                segment.lines.joinToString("\n")
            }
            pending += PendingSegment(
                hash = hash,
                measurementKey = group.key(row.deviceId, row.patchId),
                kind = segment.kind,
                logAtText = segment.logAtText,
                logAtMillis = segment.logAtMillis,
                pointCount = segment.pointCount,
                eis1Summary = summary?.eis1,
                eis2Summary = summary?.eis2,
                caSummary = summary?.ca,
                text = text,
            )
        }
        return pending
    }

    /** 先追加文件，再写账本；文件写失败就不记账，下次读重试仍幂等。 */
    private fun commit(
        pending: List<PendingSegment>,
        row: PatchUseRow,
        archivePath: String,
        writtenAtMillis: Long,
        lastPointAt: Long?,
    ) {
        val text = pending.joinToString(separator = "") { it.text + "\n" }
        files.write(FileSpace.RECEIVED, archivePath, append = true).buffer().use { sink ->
            sink.writeUtf8(text)
        }

        for (segment in pending) {
            sql.patchDataSegment.insert(
                segmentHash = segment.hash,
                useId = row.useId,
                userId = row.userId,
                deviceId = row.deviceId,
                patchId = row.patchId,
                measurementKey = segment.measurementKey,
                kind = segment.kind.name,
                logAtText = segment.logAtText,
                logAtMillis = segment.logAtMillis,
                pointCount = segment.pointCount.toLong(),
                eis1Summary = segment.eis1Summary,
                eis2Summary = segment.eis2Summary,
                caSummary = segment.caSummary,
                createdAtMillis = writtenAtMillis,
            )
        }

        refreshStats(row, pending, lastPointAt)
    }

    /** 统计与「最后数据点/最后摘要」都以账本为准，避免多次读后计数漂移。 */
    private fun refreshStats(
        row: PatchUseRow,
        added: List<PendingSegment>,
        lastPointAt: Long?,
    ) {
        val ledger = sql.patchDataSegment.selectByUse(row.useId).executeAsList()
        val segments = ledger.count { it.kind != PatchSegmentKind.SUMMARY.name }
        val measurements = ledger.map { it.measurementKey }.distinct().size
        val points = ledger.sumOf { it.pointCount }.toInt()
        sql.patchUse.updateStats(
            segments.toLong(), measurements.toLong(), points.toLong(), row.useId
        )

        val addedData = added.filter { it.kind != PatchSegmentKind.SUMMARY }
        if (lastPointAt != null && addedData.isNotEmpty() &&
            (row.lastDataPointAtMillis == null || lastPointAt > row.lastDataPointAtMillis)
        ) {
            val measuredText = addedData.mapNotNull { it.logAtText }.maxOrNull()
                ?: row.lastMeasuredAtText
            sql.patchUse.recordLastDataPoint(lastPointAt, measuredText, row.useId)
        }

        val summaries = ledger.filter { it.kind == PatchSegmentKind.SUMMARY.name }
        val latest = summaries.maxWithOrNull(
            compareBy<PatchDataSegment> { it.logAtMillis ?: Long.MIN_VALUE }
                .thenBy { it.logAtText.orEmpty() }
        )
        if (latest != null && added.any { it.kind == PatchSegmentKind.SUMMARY }) {
            sql.patchUse.recordSummary(
                latest.logAtText, latest.eis1Summary, latest.eis2Summary, latest.caSummary,
                row.useId,
            )
        }
    }

    // ── 文件与映射 ──────────────────────────────────────────────

    private data class PendingSegment(
        val hash: String,
        val measurementKey: String,
        val kind: PatchSegmentKind,
        val logAtText: String?,
        val logAtMillis: Long?,
        val pointCount: Int,
        val eis1Summary: String?,
        val eis2Summary: String?,
        val caSummary: String?,
        val text: String,
    )

    private data class DeviceSnapshot(val bytes: Long, val segments: List<PatchSegment>) {
        companion object {
            val Empty = DeviceSnapshot(0, emptyList())
        }
    }

    private fun readDeviceSnapshot(deviceId: String): DeviceSnapshot =
        readDeviceSnapshotByPath(cgmCachePath(deviceId))

    private fun readDeviceSnapshotByPath(path: String): DeviceSnapshot {
        val bytes = try {
            files.read(FileSpace.RECEIVED, path).buffer().use { it.readByteArray() }
        } catch (_: FileNotFoundException) {
            return DeviceSnapshot.Empty
        } catch (failure: Exception) {
            Timber.tag(PATCH_TAG).e(failure, "读设备文件失败 path=%s", path)
            return DeviceSnapshot.Empty
        }
        val records = parseRecords(String(bytes, Charsets.UTF_8))
        return DeviceSnapshot(bytes.size.toLong(), PatchArchive.segments(records))
    }

    private fun parseRecords(text: String): List<CgmRecord> = text.lineSequence()
        .map { it.trimEnd('\r') }
        .filter { it.isNotBlank() }
        .mapNotNull(CgmRecordParser::parse)
        .toList()

    private fun archiveHashes(useId: String, archivePath: String): Set<String> {
        val fromDb = sql.patchDataSegment.selectHashesByUse(useId).executeAsList()
        val fromFile = try {
            val text = files.read(FileSpace.RECEIVED, archivePath).buffer().use { it.readUtf8() }
            PatchArchive.segments(parseRecords(text))
                .map(PatchArchive::segmentHash)
                .toSet()
        } catch (_: FileNotFoundException) {
            emptySet()
        } catch (failure: Exception) {
            Timber.tag(PATCH_TAG).e(failure, "读归档文件失败 path=%s", archivePath)
            emptySet()
        }
        return fromDb.toSet() + fromFile
    }

    /** 迁移来的路径可能不是新命名；一次性修正，后续都以库里的为准。 */
    private fun ensureArchivePath(row: PatchUseRow): String {
        val expected = patchArchivePath(row.patchId, row.boundAtMillis)
        if (row.archivePath != expected) {
            sql.patchUse.updateArchivePath(expected, row.useId)
        }
        return expected
    }

    private fun loadRow(useId: String): PatchUseRow? =
        sql.patchUse.selectById(useId).executeAsOneOrNull()

    private fun toDomain(row: PatchUseRow): PatchUse {
        val info = sql.sensorPatch.selectById(row.patchId).executeAsOneOrNull()?.toInfo()
            ?: PatchInfo(patchId = row.patchId, schemaVersion = 0)
        return PatchUse(
            useId = row.useId,
            info = info,
            userId = row.userId,
            deviceId = row.deviceId,
            boundAtMillis = row.boundAtMillis,
            firstSyncAtMillis = row.firstSyncAtMillis,
            lastDataPointAtMillis = row.lastDataPointAtMillis,
            lastMeasuredAtText = row.lastMeasuredAtText,
            endedAtMillis = row.endedAtMillis,
            state = runCatching { PatchUseState.valueOf(row.state) }
                .getOrDefault(PatchUseState.ENDED),
            archivePath = row.archivePath,
            archivedSegments = row.archivedSegments.toInt(),
            archivedMeasurements = row.archivedMeasurements.toInt(),
            archivedPoints = row.archivedPoints.toInt(),
            lastUploadAtMillis = row.lastUploadAtMillis,
            baselineDeviceBytes = row.baselineDeviceBytes,
            baselineSegmentCount = row.baselineSegmentCount.toInt(),
            baselineTailSha256 = row.baselineTailSha256,
            lastSummaryAtText = row.lastSummaryAtText,
            lastSummaryEis1 = row.lastSummaryEis1,
            lastSummaryEis2 = row.lastSummaryEis2,
            lastSummaryCa = row.lastSummaryCa,
        )
    }

    private companion object {
        const val PATCH_TAG = "Patch.Store"

        /** 刚对时就开始的测量，LOG 时间可能比 ACK 早几秒。 */
        const val SYNC_TOLERANCE_MILLIS = 60_000L
    }
}

private fun SensorPatchRow.toInfo(): PatchInfo = PatchInfo(
    patchId = patchId,
    schemaVersion = schemaVersion.toInt(),
    modelId = modelId?.toInt(),
    lotNo = lotNo,
    manufacturedOn = manufacturedOn?.toLocalDateOrNull(),
    expiresOn = expiresOn?.toLocalDateOrNull(),
    maxUseMinutes = maxUseMinutes?.toInt(),
    calibrationRef = calibrationRef,
    manufacturer = manufacturer,
    traceabilityId = traceabilityId,
)

private fun String.toLocalDateOrNull(): LocalDate? =
    runCatching { LocalDate.parse(this) }.getOrNull()
