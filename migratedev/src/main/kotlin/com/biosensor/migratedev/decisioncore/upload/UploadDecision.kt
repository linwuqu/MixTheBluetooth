package com.biosensor.migratedev.decisioncore.upload

import com.biosensor.migratedev.decisioncore.DecisionCore
import com.biosensor.migratedev.decisioncore.Transition

object UploadDecisionCore : DecisionCore<UploadState, UploadEvent, UploadEffect> {
    const val MAX_POLL_ATTEMPTS = 3

    override fun reduce(
        currentState: UploadState, event: UploadEvent
    ): Transition<UploadState, UploadEffect> = when (event) {
        is UploadEvent.UploadRequested -> when (currentState) {
            UploadState.Idle, is UploadState.Done, is UploadState.Failed -> Transition(
                UploadState.Uploading(event.directory),
                listOf(UploadEffect.UploadDataset(event.directory)))

            else -> Transition(currentState)
        }

        is UploadEvent.DatasetAccepted -> when (currentState) {
            is UploadState.Uploading -> Transition(
                UploadState.Polling(
                    currentState.directory, event.jobId, event.datasetId, attempt = 1),
                listOf(UploadEffect.PollJob(event.jobId)))

            else -> Transition(currentState)
        }

        is UploadEvent.DatasetRejected -> when (currentState) {
            is UploadState.Uploading -> Transition(UploadState.Failed(event.reason))
            else -> Transition(currentState)
        }

        is UploadEvent.JobPending -> when (currentState) {
            is UploadState.Polling -> currentState.retryOrFail(
                "任务未在 $MAX_POLL_ATTEMPTS 次轮询内完成(status=${event.status})",
                listOf(UploadEffect.PollJob(currentState.jobId)))
            else -> Transition(currentState)
        }

        is UploadEvent.JobSucceeded -> when (currentState) {
            is UploadState.Polling -> Transition(
                UploadState.Fetching(
                    currentState.directory, currentState.jobId,
                    currentState.datasetId, event.resultId),
                listOf(
                    UploadEffect.FetchResult(
                        currentState.jobId, currentState.datasetId, event.resultId)))

            else -> Transition(currentState)
        }

        is UploadEvent.JobFailed -> when (currentState) {
            is UploadState.Polling -> Transition(UploadState.Failed(event.reason))
            else -> Transition(currentState)
        }

        is UploadEvent.ResultFetched -> when (currentState) {
            is UploadState.Fetching -> Transition(UploadState.Done(event.result))
            else -> Transition(currentState)
        }

        is UploadEvent.TransferFailed -> when (currentState) {
            is UploadState.Uploading -> Transition(UploadState.Failed(event.reason))
            is UploadState.Polling -> currentState.retryOrFail(
                event.reason, listOf(UploadEffect.PollJob(currentState.jobId)))
            is UploadState.Fetching -> Transition(UploadState.Failed(event.reason))
            else -> Transition(currentState)
        }

        UploadEvent.FileMissing -> when (currentState) {
            is UploadState.Uploading ->
                Transition(UploadState.Failed("尚无本地缓存文件,请先读缓存"))

            else -> Transition(currentState)
        }
    }

    private fun UploadState.Polling.retryOrFail(
        reason: String, effects: List<UploadEffect>
    ): Transition<UploadState, UploadEffect> =
        if (attempt >= MAX_POLL_ATTEMPTS) {
            Transition(UploadState.Failed(reason))
        } else {
            Transition(copy(attempt = attempt + 1), effects)
        }
}
