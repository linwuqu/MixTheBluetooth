package com.biosensor.migratedev.port.cgm

import com.biosensor.migratedev.port.adapter.localport.FileDeleteResult
import com.biosensor.migratedev.port.adapter.localport.FileSpace
import com.biosensor.migratedev.port.adapter.localport.FileStore
import com.biosensor.migratedev.decisioncore.cgm.CacheValidators
import com.biosensor.migratedev.decisioncore.cgm.CgmCommandPurpose
import com.biosensor.migratedev.decisioncore.cgm.CgmPatchDataPoint
import com.biosensor.migratedev.decisioncore.cgm.CgmReadEffect
import com.biosensor.migratedev.decisioncore.cgm.CgmReadEvent
import com.biosensor.migratedev.decisioncore.cgm.CgmRecord
import com.biosensor.migratedev.decisioncore.cgm.CgmSession
import com.biosensor.migratedev.decisioncore.cgm.CgmShortEffect
import com.biosensor.migratedev.decisioncore.cgm.CgmShortEvent
import com.biosensor.migratedev.decisioncore.cgm.GroupDto
import com.biosensor.migratedev.decisioncore.cgm.MarkerKind
import com.biosensor.migratedev.orchestrator.cgm.CgmParsePipeline
import com.biosensor.migratedev.orchestrator.cgm.SequentialCgmParsePipeline
import com.biosensor.migratedev.port.adapter.bluetoothport.BluetoothEffect
import com.biosensor.migratedev.port.adapter.bluetoothport.BluetoothConnectionState
import com.biosensor.migratedev.port.adapter.bluetoothport.BluetoothEvent
import com.biosensor.migratedev.port.adapter.bluetoothport.BluetoothPort
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import okio.buffer
import okio.use
import timber.log.Timber
import java.io.FileNotFoundException
import java.nio.charset.Charset
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class CgmPortAdapter(
    private val bluetooth: BluetoothPort,
    private val files: FileStore,
    private val pipelineFactory: () -> CgmParsePipeline = { SequentialCgmParsePipeline() },
    private val clock: Clock = Clock.systemDefaultZone(),
    private val commandTimeoutMillis: Long = COMMAND_TIMEOUT_MILLIS,
    private val parseDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : CgmPort {

    private val fileWriteMutex = Mutex()
    private val sessionJobs = ConcurrentHashMap<String, MutableSet<Job>>()

    override fun observeConnectionState(): Flow<BluetoothConnectionState> =
        bluetooth.observeConnectionState()

    override fun execute(effect: CgmReadEffect): Flow<CgmReadEvent> = when (effect) {
        is CgmReadEffect.StartRead -> readFlow(effect.session)
        is CgmReadEffect.RetryRead -> readFlow(effect.session)
        is CgmReadEffect.WriteFile -> writeFileFlow(effect.session, effect.groups)
        is CgmReadEffect.StopRuntime -> stopRuntimeFlow(effect.session)
    }

    override fun execute(effect: CgmShortEffect): Flow<CgmShortEvent> = when (effect) {
        is CgmShortEffect.SendCommand -> shortFlow(effect.session, effect.purpose)
    }

    private fun readFlow(session: CgmSession): Flow<CgmReadEvent> = sessionFlow(session) {
        val pipeline = pipelineFactory()
        val payload = encode(session, CgmCommandPurpose.READ_ALL).encodeToByteArray()
        val received = mutableListOf<CgmRecord>()
        val buffered = mutableListOf<CgmRecord>()
        var sentBytes = 0
        var accepted = false
        var settled = false
        try {
            coroutineScope {
                var watchdog = launchIdleTimeout()
                bluetooth.execute(BluetoothEffect.SendData(payload))
                    .collect { event ->
                        watchdog.cancel()
                        watchdog = launchIdleTimeout()
                        when (event) {
                            is BluetoothEvent.DataSentAck -> {
                                sentBytes += event.bytesSentAck
                                if (!accepted && sentBytes >= payload.size) {
                                    accepted = true
                                    emit(CgmReadEvent.CommandAccepted(session.id))
                                    if (buffered.isNotEmpty()) {
                                        val batch = buffered.toList()
                                        buffered.clear()
                                        if (emitBatch(session, batch, received)) {
                                            settled = true
                                            throw SessionEnded
                                        }
                                    }
                                }
                            }

                            is BluetoothEvent.DataReceived -> {
                                // 解析与缓冲累积不占主线程，避免高吞吐回包阻塞 UI
                                val records = withContext(parseDispatcher) { pipeline.parse(event.data) }
                                if (records.isEmpty()) return@collect
                                if (!accepted) {
                                    buffered += records
                                } else if (emitBatch(session, records, received)) {
                                    settled = true
                                    throw SessionEnded
                                }
                            }

                            is BluetoothEvent.Disconnected, is BluetoothEvent.ConnectFailed -> {
                                settled = true
                                Timber.tag(CGM_TAG).w("读指令 session=%s 会话终止:%s", session.id, event)
                                emit(CgmReadEvent.DeviceDisconnected(session.id))
                                throw SessionEnded
                            }

                            else -> Unit
                        }
                    }
                watchdog.cancel()
            }
        } catch (_: SessionEnded) {
        } catch (_: IdleTimeout) {
        }
        if (!settled) {
            Timber.tag(CGM_TAG)
                .w("读指令 session=%s 空闲超时或零事件(已发%s字节)", session.id, sentBytes)
            emit(CgmReadEvent.CommandTimeout(session.id))
        }
    }

    private fun CoroutineScope.launchIdleTimeout(): Job = launch {
        delay(commandTimeoutMillis)
        throw IdleTimeout
    }

    private suspend fun FlowCollector<CgmReadEvent>.emitBatch(
        session: CgmSession,
        batch: List<CgmRecord>,
        received: MutableList<CgmRecord>,
    ): Boolean {
        received += batch
        val hasStart = received.any { it is CgmRecord.Marker && it.kind == MarkerKind.START }
        val hasEnd = batch.any { it is CgmRecord.Marker && it.kind == MarkerKind.END }
        val done = hasStart && hasEnd
        val conclusion = if (done) withContext(parseDispatcher) {
            CacheValidators.validate(received)
        } else null
        emit(CgmReadEvent.RecordsProduced(session.id, batch, conclusion))
        return done
    }

    private fun shortFlow(
        session: CgmSession, purpose: CgmCommandPurpose
    ): Flow<CgmShortEvent> = sessionFlow(session) {
        val payload = encode(session, purpose).encodeToByteArray()
        Timber.tag(CGM_TAG).i(
            "短命令下发 purpose=%s text=%s", purpose,
            String(payload, Charset.forName("GBK")).trimEnd('\r', '\n')
        )
        val doneOnWrite = purpose == CgmCommandPurpose.DELETE
        var sentBytes = 0
        var accepted = false
        var replySeen = false
        var settled = false
        try {
            withTimeout(commandTimeoutMillis) {
                bluetooth.execute(BluetoothEffect.SendData(payload)).collect { event ->
                    when (event) {
                        is BluetoothEvent.DataSentAck -> {
                            sentBytes += event.bytesSentAck
                            if (accepted || sentBytes < payload.size) return@collect
                            accepted = true
                            emit(CgmShortEvent.CommandAccepted(session.id))
                            if (doneOnWrite || replySeen) {
                                settled = true
                                emit(
                                    CgmShortEvent.AckReceived(
                                        session.id, purpose, clock.millis()
                                    )
                                )
                                throw SessionEnded
                            }
                        }

                        is BluetoothEvent.DataReceived -> {
                            val text = String(event.data, Charset.forName("GBK")).trim()
                            Timber.tag(CGM_TAG).i(
                                "短命令回包 purpose=%s text=%s", purpose, text
                            )
                            if (text.contains("Error", ignoreCase = true)) {
                                settled = true
                                emit(CgmShortEvent.CommandRejected(session.id, text))
                                throw SessionEnded
                            }
                            replySeen = true
                            if (!accepted) return@collect
                            settled = true
                            emit(
                                CgmShortEvent.AckReceived(
                                    session.id, purpose, clock.millis()
                                )
                            )
                            throw SessionEnded
                        }

                        is BluetoothEvent.Disconnected, is BluetoothEvent.ConnectFailed -> {
                            settled = true
                            emit(CgmShortEvent.DeviceDisconnected(session.id))
                            throw SessionEnded
                        }

                        else -> Unit
                    }
                }
            }
        } catch (_: SessionEnded) {
        } catch (_: TimeoutCancellationException) {
        }
        if (!settled) emit(CgmShortEvent.CommandTimeout(session.id))
    }

    private fun writeFileFlow(
        session: CgmSession, groups: List<GroupDto>
    ): Flow<CgmReadEvent> = flow {
        var path = ""
        try {
            val result = fileWriteMutex.withLock {
                val directory = cgmDeviceDirectory(session.userId, session.deviceId)
                path = cgmDayPath(session.userId, session.deviceId, LocalDate.now(clock))
                val seen = mutableSetOf<GroupKey>()
                var existingPoints = 0
                var existingGroups = 0
                var targetText = ""
                val entries = files.list(FileSpace.RECEIVED, directory)
                    .filter { it.relativePath.endsWith(".txt") }
                    .sortedBy { it.relativePath }
                for (entry in entries) {
                    val stored = CgmFileAppend.scan(entry.relativePath, readText(entry.relativePath))
                    if (stored.truncated) {
                        val originalPath = "preserved/repair/${UUID.randomUUID()}/${entry.relativePath}"
                        files.read(FileSpace.RECEIVED, entry.relativePath).use { source ->
                            files.write(FileSpace.RECEIVED, originalPath).buffer().use { it.writeAll(source) }
                        }
                        rewriteOrDelete(entry.relativePath, stored.keptText)
                    }
                    stored.groups.forEach {
                        seen += CgmFileAppend.keyOf(session.userId, session.deviceId, it)
                    }
                    if (entry.relativePath == path) {
                        existingPoints = stored.points
                        existingGroups = stored.groups.size
                        targetText = stored.keptText
                    }
                }
                val plan = CgmFileAppend.plan(
                    userId = session.userId,
                    deviceId = session.deviceId,
                    path = path,
                    incoming = groups,
                    seen = seen,
                    existingPoints = existingPoints,
                    existingGroups = existingGroups,
                    appendLeadingNewline = targetText.isNotEmpty() && !targetText.endsWith('\n'),
                )
                if (plan.text.isNotEmpty()) {
                    files.write(FileSpace.RECEIVED, path, append = true).buffer().use { sink ->
                        sink.writeUtf8(plan.text)
                    }
                }
                plan.result
            }
            emit(CgmReadEvent.FileWritten(
                sessionId = session.id,
                path = path,
                result = result,
                writtenAtMillis = clock.millis(),
                dataPoints = groups.mapNotNull { it.toDataPoint() },
            ))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Timber.tag(CGM_TAG).e(failure, "追加保存失败 path=%s", path)
            emit(CgmReadEvent.FileWriteFailed(session.id, "文件追加失败: ${failure.message}"))
        }
    }.flowOn(Dispatchers.IO)

    private fun readText(relativePath: String): String = try {
        files.read(FileSpace.RECEIVED, relativePath).buffer().use { it.readUtf8() }
    } catch (_: FileNotFoundException) {
        ""
    }

    private fun rewriteOrDelete(relativePath: String, keptText: String) {
        if (keptText.isEmpty()) {
            val deleted = files.delete(FileSpace.RECEIVED, relativePath)
            check(deleted !is FileDeleteResult.Failed) {
                "截断缓存文件失败: ${(deleted as FileDeleteResult.Failed).msg}"
            }
        } else {
            files.write(FileSpace.RECEIVED, relativePath, append = false).buffer().use { sink ->
                sink.writeUtf8(keptText)
            }
        }
    }

    private fun GroupDto.toDataPoint(): CgmPatchDataPoint? = runCatching {
        CgmPatchDataPoint(
            patchId = patchId,
            measuredAtMillis = LocalDateTime.parse(measuredAt, MEASURED_AT_FORMAT)
                .atZone(clock.zone)
                .toInstant()
                .toEpochMilli(),
        )
    }.onFailure {
        Timber.tag(CGM_TAG).w(it, "组测量时间无法换算: patch=%s at=%s", patchId, measuredAt)
    }.getOrNull()

    private fun encode(session: CgmSession, purpose: CgmCommandPurpose): String = when (purpose) {
        CgmCommandPurpose.SYNC_TIME -> {
            val patchId = checkNotNull(session.patchId) { "对时命令缺少贴片编号" }
            "TIME,${LocalDateTime.now(clock).format(TIME_FORMAT)},$patchId\n\r"
        }
        CgmCommandPurpose.READ_ALL -> "ALL\n\r"
        CgmCommandPurpose.DELETE -> "DELETE\n\r"
    }

    private fun stopRuntimeFlow(session: CgmSession?): Flow<CgmReadEvent> = flow {
        val sessionId = session?.id ?: return@flow
        val jobs = synchronized(sessionJobs) {
            sessionJobs.remove(sessionId)?.toList().orEmpty()
        }
        jobs.forEach { it.cancel(CancellationException("CGM session stopped: $sessionId")) }
    }

    private fun <T> sessionFlow(
        session: CgmSession,
        block: suspend FlowCollector<T>.() -> Unit
    ): Flow<T> = flow {
        val job = requireNotNull(currentCoroutineContext()[Job])
        synchronized(sessionJobs) {
            sessionJobs.getOrPut(session.id) { linkedSetOf() }.add(job)
        }
        try {
            block(this)
        } finally {
            synchronized(sessionJobs) {
                sessionJobs[session.id]?.let { jobs ->
                    jobs.remove(job)
                    if (jobs.isEmpty()) sessionJobs.remove(session.id)
                }
            }
        }
    }

    private object SessionEnded : Exception()

    private object IdleTimeout : Exception()

    private companion object {
        const val CGM_TAG = "Cgm.Port"
        const val COMMAND_TIMEOUT_MILLIS = 60_000L
        val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy,MM,dd,HH,mm,ss")
        val MEASURED_AT_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    }
}
