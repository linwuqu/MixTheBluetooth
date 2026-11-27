package com.biosensor.migratedev.ui.connection

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biosensor.migratedev.translation.connection.ConnectionIntent
import com.biosensor.migratedev.translation.connection.ConnectionPhase
import com.biosensor.migratedev.translation.connection.ConnectionTranslation

@Composable
fun ConnectionRoute(translation: ConnectionTranslation) {
    val state by translation.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = LocalContext.current.findActivity()
    var pendingDeviceId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(state.phase) {
        if (state.phase != ConnectionPhase.Connecting) pendingDeviceId = null
    }

    if (state.phase == ConnectionPhase.AwaitingBluetoothAccess) {
        BluetoothAccessGate(
            onAccessReady = { translation.submit(ConnectionIntent.BluetoothAccessGranted) },
            onPermissionDenied = { activity?.finishAffinity() },
            onBluetoothEnableCancelled = {})
    }

    DisposableEffect(lifecycleOwner, translation) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> translation.submit(ConnectionIntent.BecameVisible)
                Lifecycle.Event.ON_STOP -> translation.submit(ConnectionIntent.BecameHidden)

                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    ConnectionScreen(
        state = state,
        pendingDeviceId = pendingDeviceId,
        onRefresh = { translation.submit(ConnectionIntent.Refresh) },
        onDeviceSelected = { deviceId ->
            pendingDeviceId = deviceId
            translation.submit(ConnectionIntent.SelectDevice(deviceId))
        },
        onBack = { activity?.finish() },
    )

    BackHandler { activity?.finish() }
}
