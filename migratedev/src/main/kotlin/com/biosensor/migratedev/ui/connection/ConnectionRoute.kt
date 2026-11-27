package com.biosensor.migratedev.ui.connection

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biosensor.migratedev.translation.connection.ConnectionIntent
import com.biosensor.migratedev.translation.connection.ConnectionPhase
import com.biosensor.migratedev.translation.connection.ConnectionTranslation
import com.biosensor.migratedev.ui.design.home.fixture.HomeFixtures
import com.biosensor.migratedev.ui.design.home.model.HomeActions
import com.biosensor.migratedev.ui.design.home.outline.HomeScreen
import com.biosensor.migratedev.ui.design.outline.HomeSettingsScreen
import com.biosensor.migratedev.ui.design.outline.PolicyScreen
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun ConnectionRoute(translation: ConnectionTranslation) {
    val state by translation.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = LocalContext.current.findActivity()
    var landing by rememberSaveable { mutableStateOf(true) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showPolicy by rememberSaveable { mutableStateOf(false) }
    var pendingDeviceId by rememberSaveable { mutableStateOf<String?>(null) }
    val entryHome = remember {
        val today = LocalDate.now().format(DateTimeFormatter.ofPattern("M-d"))
        HomeFixtures.H01.copy(
            trend = HomeFixtures.H01.trend.copy(dateLabel = "$today (今天)"),
        )
    }

    LaunchedEffect(state.phase) {
        if (state.phase != ConnectionPhase.Connecting) pendingDeviceId = null
    }

    if (state.phase == ConnectionPhase.AwaitingBluetoothAccess && !landing) {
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

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            showPolicy -> PolicyScreen(onBack = { showPolicy = false })

            showSettings -> HomeSettingsScreen(
                deviceId = state.rememberedDeviceId,
                onBack = { showSettings = false },
                onOpenPolicy = { showPolicy = true },
                onLogout = { translation.submit(ConnectionIntent.Logout) },
            )

            landing -> HomeScreen(
                state = entryHome,
                modifier = Modifier.fillMaxSize(),
                actions = HomeActions(
                    onSettings = { showSettings = true },
                    onAction = { landing = false },
                    onDeviceClick = { landing = false },
                ),
            )

            else -> ConnectionScreen(
                state = state,
                pendingDeviceId = pendingDeviceId,
                onRefresh = { translation.submit(ConnectionIntent.Refresh) },
                onDeviceSelected = { deviceId ->
                    pendingDeviceId = deviceId
                    translation.submit(ConnectionIntent.SelectDevice(deviceId))
                },
                onBack = { landing = true },
            )
        }
    }

    BackHandler {
        when {
            showPolicy -> showPolicy = false
            showSettings -> showSettings = false
            !landing -> landing = true
            else -> activity?.finish()
        }
    }
}
