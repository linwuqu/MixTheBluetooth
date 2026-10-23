package com.biosensor.migratedev.port.patch

import com.biosensor.migratedev.decisioncore.patch.PatchEffect
import com.biosensor.migratedev.decisioncore.patch.PatchEvent
import kotlinx.coroutines.flow.Flow

interface PatchPort {
    fun execute(effect: PatchEffect): Flow<PatchEvent>
}
