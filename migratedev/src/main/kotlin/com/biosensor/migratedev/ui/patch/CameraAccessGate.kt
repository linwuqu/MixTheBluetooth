package com.biosensor.migratedev.ui.patch

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import timber.log.Timber

@Composable
fun CameraAccessGate(
    onAccessReady: () -> Unit,
    onPermissionDenied: () -> Unit,
) {
    val context = LocalContext.current
    var gate by rememberSaveable {
        mutableStateOf(
            if (context.hasCameraPermission()) GateState.Ready else GateState.AwaitingPermission
        )
    }

    val requestPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            gate = GateState.Ready
        } else {
            Timber.tag(SCAN_TAG).w("相机权限被拒绝,关闭扫码子页")
            onPermissionDenied()
        }
    }

    LaunchedEffect(gate) {
        when (gate) {
            GateState.AwaitingPermission -> requestPermission.launch(Manifest.permission.CAMERA)

            GateState.Ready -> onAccessReady()
        }
    }
}

private enum class GateState {
    AwaitingPermission, Ready
}

internal const val SCAN_TAG = "Patch.Scan"

private fun Context.hasCameraPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
