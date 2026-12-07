package com.biosensor.migratedev.ui.connection

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import com.biosensor.migratedev.translation.connection.ConnectionIntent
import com.biosensor.migratedev.translation.connection.ConnectionPhase
import com.biosensor.migratedev.translation.connection.ConnectionTranslation
import com.biosensor.migratedev.ui.design.home.model.HomeActions
import com.biosensor.migratedev.ui.design.home.model.HomeBannerUi
import com.biosensor.migratedev.ui.design.home.model.HomeGuideAction
import com.biosensor.migratedev.ui.design.home.outline.HomeScreen
import com.biosensor.migratedev.ui.design.outline.HomeSettingsScreen
import com.biosensor.migratedev.ui.design.outline.PolicyScreen

@Composable
fun ConnectionRoute(
    translation: ConnectionTranslation,
    startWithDeviceList: Boolean = false,
) {
    val state by translation.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = context.findActivity()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showPolicy by rememberSaveable { mutableStateOf(false) }
    var showDeviceList by rememberSaveable { mutableStateOf(startWithDeviceList) }
    var autoListDismissed by rememberSaveable { mutableStateOf(false) }
    var showAccessGate by rememberSaveable { mutableStateOf(false) }
    var pendingDeviceId by rememberSaveable { mutableStateOf<String?>(null) }
    var bluetoothReady by remember { mutableStateOf(context.hasBluetoothAccess()) }
    val mapped = remember(state, bluetoothReady) {
        ConnectionHomeMapper.map(state, bluetoothReady)
    }

    LaunchedEffect(state.phase) {
        if (state.phase != ConnectionPhase.Connecting) pendingDeviceId = null
    }

    LaunchedEffect(bluetoothReady, translation) {
        translation.submit(ConnectionIntent.BecameVisible)
        if (bluetoothReady) translation.submit(ConnectionIntent.BluetoothAccessGranted)
    }

    LaunchedEffect(startWithDeviceList, translation) {
        if (startWithDeviceList) translation.submit(ConnectionIntent.OpenDeviceList)
    }

    // 页面停留期间每 30 秒补一轮扫描,设备晚开也能被自动等到
    LaunchedEffect(translation, bluetoothReady) {
        while (true) {
            delay(30_000)
            if (bluetoothReady) translation.submit(ConnectionIntent.Refresh)
        }
    }

    // 换设备回来时一旦连接域进入手动模式,直接落到设备页
    LaunchedEffect(state.autoConnect) {
        if (!state.autoConnect && !autoListDismissed) {
            showDeviceList = true
            translation.submit(ConnectionIntent.OpenDeviceList)
        }
    }

    DisposableEffect(lifecycleOwner, translation) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    bluetoothReady = context.hasBluetoothAccess()
                    translation.submit(ConnectionIntent.BecameVisible)
                    if (bluetoothReady) translation.submit(ConnectionIntent.BluetoothAccessGranted)
                }

                Lifecycle.Event.ON_STOP -> translation.submit(ConnectionIntent.BecameHidden)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 首次绑定或用户主动换设备时才打开列表;自动模式只等上次设备
    LaunchedEffect(
        state.autoConnect, state.bindingLoaded, state.rememberedDeviceId,
        state.phase, state.devices.size,
    ) {
        if (!state.bindingLoaded || showDeviceList || autoListDismissed) return@LaunchedEffect
        val manual = !state.autoConnect
        val firstBinding = state.rememberedDeviceId == null && state.devices.isNotEmpty()
        if ((manual || firstBinding) &&
            (state.phase == ConnectionPhase.Scanning ||
                state.phase == ConnectionPhase.Failed)
        ) {
            showDeviceList = true
            translation.submit(ConnectionIntent.OpenDeviceList)
        }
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

            showAccessGate -> BluetoothAccessGate(
                onAccessReady = {
                    showAccessGate = false
                    bluetoothReady = context.hasBluetoothAccess()
                    translation.submit(ConnectionIntent.BluetoothAccessGranted)
                },
                onPermissionDenied = { showAccessGate = false },
                onBluetoothEnableCancelled = { showAccessGate = false },
            )

            showDeviceList -> ConnectionScreen(
                state = state,
                pendingDeviceId = pendingDeviceId,
                onRefresh = { translation.submit(ConnectionIntent.Refresh) },
                onDeviceSelected = { deviceId ->
                    pendingDeviceId = deviceId
                    translation.submit(ConnectionIntent.SelectDevice(deviceId))
                },
                onBack = {
                    showDeviceList = false
                    autoListDismissed = true
                },
            )

            else -> HomeScreen(
                state = mapped.home,
                modifier = Modifier.fillMaxSize(),
                actions = HomeActions(
                    onSettings = { showSettings = true },
                    onAction = {
                        when (mapped.action) {
                            ConnectionHomeAction.RequestAccess -> showAccessGate = true
                            ConnectionHomeAction.OpenDeviceList -> {
                                showDeviceList = true
                                translation.submit(ConnectionIntent.OpenDeviceList)
                            }

                            ConnectionHomeAction.RefreshScan ->
                                translation.submit(ConnectionIntent.Refresh)

                            ConnectionHomeAction.RetryConnect ->
                                translation.submit(ConnectionIntent.Reconnect)

                            ConnectionHomeAction.None -> Unit
                        }
                    },
                    onDeviceClick = {
                        showDeviceList = true
                        translation.submit(ConnectionIntent.OpenDeviceList)
                    },
                    onBannerAction = { banner ->
                        when (banner) {
                            is HomeBannerUi.Permission -> showAccessGate = true
                            is HomeBannerUi.Guide -> when (banner.action) {
                                HomeGuideAction.OpenDeviceList -> {
                                    showDeviceList = true
                                    translation.submit(ConnectionIntent.OpenDeviceList)
                                }

                                else -> Unit
                            }

                            else -> Unit
                        }
                    },
                ),
            )
        }
    }

    BackHandler {
        when {
            showPolicy -> showPolicy = false
            showSettings -> showSettings = false
            showAccessGate -> showAccessGate = false
            showDeviceList -> {
                showDeviceList = false
                autoListDismissed = true
            }

            else -> activity?.finish()
        }
    }
}

private fun Context.hasBluetoothAccess(): Boolean {
    val permissions = requiredBluetoothPermissions()
    if (!permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    ) return false
    val adapter = getSystemService(BluetoothManager::class.java)?.adapter ?: return false
    return adapter.isEnabled
}
