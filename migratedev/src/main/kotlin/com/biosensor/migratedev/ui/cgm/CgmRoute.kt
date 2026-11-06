package com.biosensor.migratedev.ui.cgm

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biosensor.migratedev.translation.cgm.CgmIntent
import com.biosensor.migratedev.translation.cgm.CgmTranslation
import com.biosensor.migratedev.translation.patch.PatchIntent
import com.biosensor.migratedev.translation.patch.PatchTranslation
import com.biosensor.migratedev.ui.patch.PatchScanScreen

@Composable
fun CgmRoute(cgm: CgmTranslation, patch: PatchTranslation) {
    val state by cgm.uiState.collectAsStateWithLifecycle()
    val patchState by patch.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    Box(modifier = Modifier.fillMaxSize()) {
        CgmScreen(
            state = state,
            patch = patchState,
            onScanPatch = { patch.submit(PatchIntent.OpenScanner) },
            onRead = { cgm.submit(CgmIntent.ReadCache) },
            onForceStopRead = { cgm.submit(CgmIntent.ForceStopRead) },
            onUpload = { cgm.submit(CgmIntent.UploadDataset) },
            onSyncTime = { cgm.submit(CgmIntent.SyncTime) },
            onDelete = { cgm.submit(CgmIntent.DeleteCache) },
            onQueryHistory = { from, to ->
                patch.submit(PatchIntent.QueryHistory(from, to))
            },
            onExpandPatch = { patchId, from, to ->
                patch.submit(PatchIntent.ExpandPatch(patchId, from, to))
            },
            onReconnect = { cgm.submit(CgmIntent.Reconnect) },
        )
        if (patchState.scanning) {
            PatchScanScreen(
                message = patchState.message,
                onCodeScanned = { text, rawBytes ->
                    patch.submit(PatchIntent.CodeScanned(text, rawBytes))
                },
                onClose = { reason -> patch.submit(PatchIntent.CloseScanner(reason)) }
            )
        }
    }

    BackHandler(enabled = !patchState.scanning) {
        context.findActivity()?.finish()
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
