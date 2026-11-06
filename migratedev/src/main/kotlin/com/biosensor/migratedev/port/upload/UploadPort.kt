package com.biosensor.migratedev.port.upload

import com.biosensor.migratedev.decisioncore.upload.UploadEffect
import com.biosensor.migratedev.decisioncore.upload.UploadEvent
import kotlinx.coroutines.flow.Flow

interface UploadPort {
    fun execute(effect: UploadEffect): Flow<UploadEvent>
}
