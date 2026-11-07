package com.biosensor.migratedev.port.upload

import com.biosensor.migratedev.decisioncore.cgm.CGM_FORMAT_VERSION
import com.biosensor.migratedev.decisioncore.cgm.CaSegmentDto
import com.biosensor.migratedev.decisioncore.cgm.EisSegmentDto
import com.biosensor.migratedev.decisioncore.cgm.GroupDto
import com.biosensor.migratedev.decisioncore.upload.CgmResult
import com.biosensor.migratedev.decisioncore.upload.PredictionStats
import com.biosensor.migratedev.decisioncore.upload.ResultPoint
import com.biosensor.migratedev.decisioncore.upload.ResultUnit
import com.biosensor.migratedev.decisioncore.upload.UploadEffect
import com.biosensor.migratedev.decisioncore.upload.UploadEvent
import com.biosensor.migratedev.port.adapter.localport.FileSpace
import com.biosensor.migratedev.port.adapter.localport.FileStore
import com.biosensor.migratedev.port.adapter.localport.KvStore
import com.biosensor.migratedev.port.adapter.remoteport.ApiError
import com.biosensor.migratedev.port.adapter.remoteport.HttpOutcome
import com.biosensor.migratedev.port.adapter.remoteport.HttpRemote
import com.biosensor.migratedev.port.auth.AuthSessionStore
import com.biosensor.migratedev.port.cgm.cgmAccountDirectory
import com.biosensor.migratedev.port.auth.ServerResponse
import com.biosensor.migratedev.port.cgm.CgmFileAppend
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import java.io.FileNotFoundException
import java.io.IOException
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.buffer
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import timber.log.Timber

interface UploadApi {
    @POST("/api/cgm/v2/dataset/json")
    suspend fun uploadJson(
        @Header("token") token: String,
        @Body payload: DatasetJsonDto,
    ): ServerResponse<DatasetUploadDto>

    @Multipart
    @POST("/api/cgm/v2/dataset/raw")
    suspend fun uploadRaw(
        @Header("token") token: String,
        @Part("identify") identify: RequestBody,
        @Part("parentId") parentId: RequestBody,
        @Part("fileSize") fileSize: RequestBody,
        @Part file: MultipartBody.Part,
    ): ServerResponse<RawUploadDto>

    @GET("/api/cgm/v1/jobs/{jobId}")
    suspend fun job(
        @Header("token") token: String, @Path("jobId") jobId: Long
    ): ServerResponse<JobDto>

    @GET("/api/cgm/v1/predictions/{resultId}/info")
    suspend fun resultInfo(
        @Header("token") token: String, @Path("resultId") resultId: Long
    ): ServerResponse<ResultInfoDto>

    @GET("/api/cgm/v1/predictions/{resultId}/curve")
    suspend fun resultCurve(
        @Header("token") token: String, @Path("resultId") resultId: Long
    ): ServerResponse<CurveDto>
}

data class DatasetJsonDto(
    val source: String,
    val directory: String,
    val formatVersion: Int,
    val groups: List<DatasetGroupDto>,
)

data class DatasetGroupDto(
    val patchId: String,
    val measuredAt: String,
    val eis1: DatasetEisSegmentDto,
    val eis2: DatasetEisSegmentDto,
    val ca: DatasetCaSegmentDto,
    val summary: DatasetSummaryDto,
)

data class DatasetEisSegmentDto(
    val measuredAt: String,
    val points: List<DatasetEisPointDto>,
)

data class DatasetEisPointDto(
    val seq: Int,
    val ts: Int,
    val v1: String,
    val v2: String,
    val v3: String,
    val v4: String,
)

data class DatasetCaSegmentDto(
    val measuredAt: String,
    val points: List<DatasetCaPointDto>,
)

data class DatasetCaPointDto(val seq: Int, val value: String)

data class DatasetSummaryDto(
    val measuredAt: String,
    val eis1: String,
    val eis2: String,
    val ca: String,
)

data class DatasetUploadDto(
    val datasetId: Long? = null,
    val datasetStatus: String? = null,
    val rawAccountFileId: Long? = null,
    val rowCount: Int? = null,
    val unitCount: Int? = null,
    val jobId: Long? = null,
    val jobNo: String? = null,
    val jobStatus: String? = null,
    val resultId: Long? = null,
    val errorMsg: String? = null,
    val parseWarnings: List<String>? = null,
)

data class RawUploadDto(
    val fileId: Long? = null,
    val status: String? = null,
    val errorMsg: String? = null,
)

data class JobDto(
    val jobId: Long? = null,
    val jobNo: String? = null,
    val status: String? = null,
    val datasetId: Long? = null,
    val resultId: Long? = null,
    val errorMsg: String? = null,
    val startedAt: String? = null,
    val finishedAt: String? = null,
)

data class ResultInfoDto(
    val min: Double? = null,
    val max: Double? = null,
    val mean: Double? = null,
    val std: Double? = null,
    val tir: Double? = null,
    val tirLow: Double? = null,
    val tirHigh: Double? = null,
)

data class CurveDto(
    val resultId: Long? = null, val unitCount: Int? = null, val units: List<UnitDto>? = null
)

data class UnitDto(
    val unit: Int = 0,
    @SerializedName("unit_title") val unitTitle: String? = null,
    @SerializedName("point_count") val pointCount: Int = 0,
    val mard: Double = 0.0,
    val points: List<PointDto>? = null,
)

data class PointDto(
    val index: Int = 0,
    val time: Int = 0,
    val rawTime: String? = null,
    val predicted: Double = 0.0,
    val actual: Double? = null,
)

class UploadPortAdapter(
    private val kv: KvStore,
    private val files: FileStore,
    private val http: HttpRemote,
    private val clock: Clock = Clock.systemUTC(),
    private val gson: Gson = Gson(),
    private val pollIntervalMillis: Long = POLL_INTERVAL_MILLIS,
    private val rawUploadScope: CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : UploadPort {

    private val api: UploadApi by lazy { http.api(UploadApi::class.java) }

    private val prettyGson: Gson = gson.newBuilder().setPrettyPrinting().create()

    override fun execute(effect: UploadEffect): Flow<UploadEvent> = flow {
        emit(run(effect))
    }.flowOn(Dispatchers.IO)

    private suspend fun run(effect: UploadEffect): UploadEvent {
        val session = AuthSessionStore.read(kv, gson, clock)
        val event = if (session == null) {
            UploadEvent.TransferFailed("登录状态已失效,请重新登录")
        } else {
            val token = session.token
            when (effect) {
                is UploadEffect.UploadDataset -> {
                    val prefix = cgmAccountDirectory(session.user.id) + "/"
                    val deviceKey = effect.directory.removePrefix(prefix)
                    if (deviceKey == effect.directory || deviceKey.isBlank() ||
                        deviceKey == "." || deviceKey == ".." || '/' in deviceKey || '\\' in deviceKey
                    ) {
                        UploadEvent.TransferFailed("缓存目录与当前账号不匹配")
                    } else {
                        upload(token, effect.directory)
                    }
                }

                is UploadEffect.PollJob -> {
                    delay(pollIntervalMillis)
                    poll(token, effect.jobId)
                }

                is UploadEffect.FetchResult -> fetch(
                    token, effect.jobId, effect.datasetId, effect.resultId
                )
            }
        }
        Timber.tag(UPLOAD_TAG)
            .i("命令=%s 结果=%s", effect::class.simpleName, event::class.simpleName)
        return event
    }

    private fun latestFile(directory: String): String? =
        files.list(FileSpace.RECEIVED, directory)
            .map { it.relativePath }
            .filter { it.endsWith(".txt") }
            .maxOrNull()

    private suspend fun upload(token: String, directory: String): UploadEvent {
        val filePath = try {
            latestFile(directory) ?: return UploadEvent.FileMissing
        } catch (failure: IOException) {
            return UploadEvent.TransferFailed("无法读取测量文件目录: ${failure.message}")
        } catch (_: SecurityException) {
            return UploadEvent.TransferFailed("Documents 目录授权已失效")
        }
        val bytes = try {
            files.read(FileSpace.RECEIVED, filePath).buffer().use { it.readByteArray() }
        } catch (_: FileNotFoundException) {
            return UploadEvent.FileMissing
        } catch (failure: IOException) {
            return UploadEvent.TransferFailed("读取本地缓存失败: ${failure.message}")
        }
        val name = filePath.substringAfterLast('/')
        val payload = try {
            buildPayload(directory, filePath, name, bytes)
        } catch (failure: Exception) {
            return UploadEvent.DatasetRejected("本地缓存解析失败: ${failure.message}")
        }
        Timber.tag(UPLOAD_TAG).i(
            "JSON 数据集 file=%s 组=%d 点=%d",
            name,
            payload.groups.size,
            payload.groups.sumOf { it.pointCount() },
        )
        val outcome = http.invoke { api.uploadJson(token, payload) }
        if (outcome is HttpOutcome.Completed) {
            Timber.tag(UPLOAD_TAG).i("上传响应:\n%s", prettyGson.toJson(outcome.data))
        }
        val response = when (outcome) {
            is HttpOutcome.Completed -> outcome.data
            is HttpOutcome.Failure -> return outcome.toTransferFailed()
        }
        val data = response.data
        return when {
            !response.isOk() -> UploadEvent.DatasetRejected(response.msg ?: "上传被服务端拒绝")

            data == null -> UploadEvent.DatasetRejected("上传响应为空")

            !data.datasetStatus.equals(DATASET_VALID, ignoreCase = true) -> UploadEvent.DatasetRejected(
                data.errorMsg ?: "数据集校验未通过(datasetStatus=${data.datasetStatus})"
            )

            data.jobId == null -> UploadEvent.DatasetRejected(data.errorMsg ?: "上传响应没有任务号")

            else -> {
                scheduleRawUpload(token, name, bytes)
                UploadEvent.DatasetAccepted(data.jobId, data.datasetId ?: 0L)
            }
        }
    }

    private fun buildPayload(
        directory: String,
        filePath: String,
        name: String,
        bytes: ByteArray,
    ): DatasetJsonDto {
        val stored = CgmFileAppend.scan(filePath, bytes.toString(Charsets.UTF_8))
        require(stored.groups.isNotEmpty()) { "没有完整测量组" }
        return DatasetJsonDto(
            source = name,
            directory = directory,
            formatVersion = CGM_FORMAT_VERSION,
            groups = stored.groups.map { it.toDatasetGroup() },
        )
    }

    private fun scheduleRawUpload(token: String, name: String, bytes: ByteArray) {
        rawUploadScope.launch {
            try {
                val outcome = http.invoke {
                    api.uploadRaw(
                        token = token,
                        identify = "${name}_${bytes.size}_${clock.millis()}".toRequestBody(TEXT_PLAIN),
                        parentId = PARENT_ID.toRequestBody(TEXT_PLAIN),
                        fileSize = bytes.size.toString().toRequestBody(TEXT_PLAIN),
                        file = MultipartBody.Part.createFormData(
                            "file", name, bytes.toRequestBody(OCTET_STREAM)
                        ),
                    )
                }
                when (outcome) {
                    is HttpOutcome.Completed -> Timber.tag(UPLOAD_TAG)
                        .i("原始 txt 上传完成 file=%s", name)

                    is HttpOutcome.Failure -> Timber.tag(UPLOAD_TAG)
                        .w("原始 txt 上传失败 file=%s 原因=%s", name, outcome.failureReason())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Timber.tag(UPLOAD_TAG).w(failure, "原始 txt 上传异常 file=%s", name)
            }
        }
    }

    private fun GroupDto.toDatasetGroup(): DatasetGroupDto = DatasetGroupDto(
        patchId = patchId,
        measuredAt = measuredAt,
        eis1 = eis1.toDatasetSegment(),
        eis2 = eis2.toDatasetSegment(),
        ca = ca.toDatasetSegment(),
        summary = DatasetSummaryDto(
            measuredAt = summary.measuredAt,
            eis1 = summary.eis1,
            eis2 = summary.eis2,
            ca = summary.ca,
        ),
    )

    private fun EisSegmentDto.toDatasetSegment(): DatasetEisSegmentDto = DatasetEisSegmentDto(
        measuredAt = measuredAt,
        points = points.map {
            DatasetEisPointDto(it.seq, it.ts, it.v1, it.v2, it.v3, it.v4)
        },
    )

    private fun CaSegmentDto.toDatasetSegment(): DatasetCaSegmentDto = DatasetCaSegmentDto(
        measuredAt = measuredAt,
        points = points.map { DatasetCaPointDto(it.seq, it.value) },
    )

    private fun DatasetGroupDto.pointCount(): Int =
        eis1.points.size + eis2.points.size + ca.points.size

    private suspend fun poll(token: String, jobId: Long): UploadEvent {
        val response = when (val outcome = http.invoke { api.job(token, jobId) }) {
            is HttpOutcome.Completed -> outcome.data
            is HttpOutcome.Failure -> return outcome.toTransferFailed()
        }
        val data = response.data
        if (!response.isOk() || data == null) {
            return UploadEvent.TransferFailed(response.msg ?: "任务查询失败")
        }
        return when (data.status?.uppercase()) {
            STATUS_FAILED -> UploadEvent.JobFailed(data.errorMsg ?: "后端任务失败")

            STATUS_SUCCESS -> data.resultId?.let { UploadEvent.JobSucceeded(it) }
                ?: UploadEvent.JobFailed("任务已完成但没有结果号")

            else -> UploadEvent.JobPending(data.status.orEmpty())
        }
    }

    private suspend fun fetch(
        token: String, jobId: Long, datasetId: Long, resultId: Long
    ): UploadEvent {
        val (info, curve) = coroutineScope {
            val info = async { http.invoke { api.resultInfo(token, resultId) } }
            val curve = async { http.invoke { api.resultCurve(token, resultId) } }
            info.await() to curve.await()
        }
        Timber.tag(UPLOAD_TAG).i("结果原始报文 info:\n%s", info.prettyJson())
        Timber.tag(UPLOAD_TAG).i("结果原始报文 curve:\n%s", curve.prettyJson())
        val stats = info.dataOrNull()?.toStats()
        val curves = curve.dataOrNull()
        if (stats == null && curves == null) {
            return UploadEvent.TransferFailed(
                info.failureReason() ?: curve.failureReason() ?: "结果拉取失败"
            )
        }
        return UploadEvent.ResultFetched(merge(jobId, datasetId, resultId, stats, curves))
    }

    private fun <T> HttpOutcome<ServerResponse<T>>.dataOrNull(): T? = when (this) {
        is HttpOutcome.Completed -> data.takeIf { it.isOk() }?.data
        is HttpOutcome.Failure -> null
    }

    private fun HttpOutcome<*>.prettyJson(): String =
        if (this is HttpOutcome.Completed) prettyGson.toJson(data)
        else failureReason() ?: "请求失败"

    private fun HttpOutcome<*>.failureReason(): String? =
        (this as? HttpOutcome.Failure)?.error?.let { error ->
            when (error) {
                ApiError.TimeoutError -> "请求超时"
                is ApiError.UnreachableError -> error.msg
                is ApiError.HttpError -> "服务端返回 ${error.code}"
                is ApiError.UnKnowError -> error.msg
            }
        }

    private fun HttpOutcome<*>.toTransferFailed(): UploadEvent =
        UploadEvent.TransferFailed(failureReason() ?: "请求失败")

    private fun ResultInfoDto.toStats(): PredictionStats? {
        if (min == null && max == null && mean == null && std == null) return null
        return PredictionStats(min ?: 0.0, max ?: 0.0, mean ?: 0.0, std ?: 0.0)
    }

    private fun merge(
        jobId: Long, datasetId: Long, resultId: Long, stats: PredictionStats?, curve: CurveDto?,
    ): CgmResult {
        val units = curve?.units.orEmpty().map { unit ->
            ResultUnit(
                unit = unit.unit,
                title = unit.unitTitle,
                pointCount = unit.pointCount,
                mard = unit.mard,
                points = unit.points.orEmpty().map { point ->
                    ResultPoint(
                        index = point.index,
                        time = point.time,
                        rawTime = point.rawTime,
                        predicted = point.predicted,
                        actual = point.actual,
                    )
                },
            )
        }
        return CgmResult(
            resultId = resultId,
            jobId = jobId,
            datasetId = datasetId,
            unitCount = curve?.unitCount ?: units.size,
            pointCount = units.sumOf(ResultUnit::pointCount),
            stats = stats,
            units = units,
        )
    }

    companion object {
        const val POLL_INTERVAL_MILLIS = 1_500L

        private const val PARENT_ID = "0"
        private const val DATASET_VALID = "VALID"
        private const val STATUS_SUCCESS = "SUCCESS"
        private const val STATUS_FAILED = "FAILED"
        private const val UPLOAD_TAG = "Upload.Port"
        private val TEXT_PLAIN = "text/plain".toMediaType()
        private val OCTET_STREAM = "application/octet-stream".toMediaType()
    }
}
