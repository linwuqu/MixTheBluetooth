package com.biosensor.migratedev.ui.design.home.route

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biosensor.migratedev.translation.cgm.CgmIntent
import com.biosensor.migratedev.translation.cgm.CgmTranslation
import com.biosensor.migratedev.translation.patch.PatchIntent
import com.biosensor.migratedev.translation.patch.PatchTranslation
import com.biosensor.migratedev.ui.design.home.model.DeviceState
import com.biosensor.migratedev.ui.design.home.model.HomeActionKind
import com.biosensor.migratedev.ui.design.home.model.HomeActions
import com.biosensor.migratedev.ui.design.home.model.HomeDialogUi
import com.biosensor.migratedev.ui.design.home.outline.HomeScreen
import java.time.LocalDate

@Composable
fun HomeRoute(
    cgm: CgmTranslation,
    patch: PatchTranslation,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
    clock: () -> Long = System::currentTimeMillis,
    today: () -> LocalDate = LocalDate::now,
) {
    val cgmState by cgm.uiState.collectAsStateWithLifecycle()
    val patchState by patch.uiState.collectAsStateWithLifecycle()
    var dismissedDialog by remember { mutableStateOf<String?>(null) }
    var showDeviceInfo by remember { mutableStateOf(false) }

    val mapped = remember(cgmState, patchState) {
        HomeUiStateMapper.map(cgmState, patchState, clock(), today())
    }
    val mappedDialogKey = mapped.dialog?.let { "${it.title}|${it.body}" }
    val deviceDialog = remember(mapped.device) {
        HomeDialogUi(
            title = "设备状态",
            body = buildString {
                append("设备：")
                append(mapped.device.deviceId)
                append('\n')
                append(
                    if (mapped.device.state == DeviceState.Connected) {
                        "蓝牙已连接，本机一次只连接一台设备。"
                    } else {
                        "蓝牙未连接，请返回连接页重新连接。"
                    }
                )
            },
            primaryLabel = "知道了",
        )
    }
    val state = when {
        mapped.dialog != null && dismissedDialog == mappedDialogKey ->
            mapped.copy(dialog = null)

        mapped.dialog == null && showDeviceInfo -> mapped.copy(dialog = deviceDialog)
        else -> mapped
    }

    HomeScreen(
        state = state,
        modifier = modifier.fillMaxSize(),
        actions = HomeActions(
            onSettings = onOpenSettings,
            onAction = {
                when (state.action.kind) {
                    HomeActionKind.ScanPatch,
                    HomeActionKind.ScanNewPatch -> patch.submit(PatchIntent.OpenScanner)

                    HomeActionKind.Update -> cgm.submit(CgmIntent.Refresh)
                    HomeActionKind.Reconnect -> cgm.submit(CgmIntent.Reconnect)
                    else -> Unit
                }
            },
            onDeviceClick = { showDeviceInfo = true },
            onDialogPrimary = {
                when {
                    mapped.dialog == null && showDeviceInfo -> showDeviceInfo = false
                    mapped.dialog?.primaryLabel?.startsWith("重新") == true -> {
                        dismissedDialog = null
                        cgm.submit(CgmIntent.Refresh)
                    }

                    else -> dismissedDialog = mappedDialogKey
                }
            },
            onDialogSecondary = {
                if (mapped.dialog == null && showDeviceInfo) {
                    showDeviceInfo = false
                } else {
                    dismissedDialog = mappedDialogKey
                }
            },
            onDismissOverlay = {
                if (mapped.dialog == null && showDeviceInfo) {
                    showDeviceInfo = false
                } else {
                    dismissedDialog = mappedDialogKey
                }
            },
        ),
    )
}
