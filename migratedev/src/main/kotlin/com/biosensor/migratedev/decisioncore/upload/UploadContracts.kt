package com.biosensor.migratedev.decisioncore.upload

enum class UploadPhase {
    IDLE, UPLOADING, POLLING, FETCHING, DONE, FAILED;

    val running: Boolean
        get() = this == UPLOADING || this == POLLING || this == FETCHING
}

sealed interface UploadState {
    val phase: UploadPhase

    data object Idle : UploadState {
        override val phase = UploadPhase.IDLE
    }

    data class Uploading(val directory: String) : UploadState {
        override val phase = UploadPhase.UPLOADING
    }

    data class Polling(
        val directory: String,
        val jobId: Long,
        val datasetId: Long,
        val attempt: Int,
    ) : UploadState {
        override val phase = UploadPhase.POLLING
    }

    data class Fetching(
        val directory: String,
        val jobId: Long,
        val datasetId: Long,
        val resultId: Long,
    ) : UploadState {
        override val phase = UploadPhase.FETCHING
    }

    data class Done(val result: CgmResult) : UploadState {
        override val phase = UploadPhase.DONE
    }

    data class Failed(val reason: String) : UploadState {
        override val phase = UploadPhase.FAILED
    }
}

sealed interface UploadEvent {
    data class UploadRequested(val directory: String) : UploadEvent

    data class DatasetAccepted(val jobId: Long, val datasetId: Long) : UploadEvent

    data class DatasetRejected(val reason: String) : UploadEvent

    data class JobPending(val status: String) : UploadEvent

    data class JobSucceeded(val resultId: Long) : UploadEvent

    data class JobFailed(val reason: String) : UploadEvent

    data class ResultFetched(val result: CgmResult) : UploadEvent

    data class TransferFailed(val reason: String) : UploadEvent

    data object FileMissing : UploadEvent
}

sealed interface UploadEffect {
    data class UploadDataset(val directory: String) : UploadEffect
    data class PollJob(val jobId: Long) : UploadEffect
    data class FetchResult(val jobId: Long, val datasetId: Long, val resultId: Long) : UploadEffect
}

data class CgmResult(
    val resultId: Long,
    val jobId: Long,
    val datasetId: Long,
    val unitCount: Int,
    val pointCount: Int,
    val stats: PredictionStats? = null,
    val units: List<ResultUnit> = emptyList(),
)

data class PredictionStats(val min: Double, val max: Double, val mean: Double, val std: Double)

data class ResultUnit(
    val unit: Int,
    val title: String?,
    val pointCount: Int,
    val mard: Double,
    val points: List<ResultPoint>,
)

data class ResultPoint(
    val index: Int,
    val time: Int,
    val rawTime: String?,
    val predicted: Double,
    val actual: Double? = null,
)
