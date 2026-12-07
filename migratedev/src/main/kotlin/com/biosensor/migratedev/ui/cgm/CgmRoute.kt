package com.biosensor.migratedev.ui.cgm

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biosensor.migratedev.translation.cgm.CgmIntent
import com.biosensor.migratedev.translation.cgm.CgmTranslation
import com.biosensor.migratedev.translation.cgm.CgmUiState
import com.biosensor.migratedev.translation.patch.PatchIntent
import com.biosensor.migratedev.translation.patch.PatchTranslation
import com.biosensor.migratedev.translation.patch.PatchUiState
import com.biosensor.migratedev.ui.design.component.item.button.IconActionButton
import com.biosensor.migratedev.ui.design.home.route.HomeRoute
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.outline.HomeSettingsScreen
import com.biosensor.migratedev.ui.design.outline.PolicyScreen
import com.biosensor.migratedev.ui.design.outline.SystemBarsEffect
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppTypography
import com.biosensor.migratedev.ui.patch.PatchScanScreen

@Composable
fun CgmRoute(
    cgm: CgmTranslation,
    patch: PatchTranslation,
    onChangeDevice: () -> Unit = {},
) {
    val state by cgm.uiState.collectAsStateWithLifecycle()
    val patchState by patch.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showDebug by rememberSaveable { mutableStateOf(false) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var showPolicy by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, cgm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                cgm.submit(CgmIntent.HomeEntered)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            showPolicy -> PolicyScreen(onBack = { showPolicy = false })

            showSettings -> HomeSettingsScreen(
                deviceId = state.deviceId,
                onBack = { showSettings = false },
                onOpenPolicy = { showPolicy = true },
                onOpenDebug = {
                    showSettings = false
                    showDebug = true
                },
            )

            showDebug -> DebugConsole(
                state = state,
                patch = patchState,
                onBack = { showDebug = false },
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

            else -> HomeRoute(
                cgm = cgm,
                patch = patch,
                onOpenSettings = { showSettings = true },
                onChangeDevice = onChangeDevice,
            )
        }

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
        when {
            showPolicy -> showPolicy = false
            showSettings -> showSettings = false
            showDebug -> showDebug = false
            else -> context.findActivity()?.finish()
        }
    }
}

@Composable
private fun DebugConsole(
    state: CgmUiState,
    patch: PatchUiState,
    onBack: () -> Unit,
    onScanPatch: () -> Unit,
    onRead: () -> Unit,
    onForceStopRead: () -> Unit,
    onUpload: () -> Unit,
    onSyncTime: () -> Unit,
    onDelete: () -> Unit,
    onQueryHistory: (String, String) -> Unit,
    onExpandPatch: (String, String, String) -> Unit,
    onReconnect: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().background(AppColors.page)) {
        SystemBarsEffect(
            statusBarColor = AppColors.page,
            lightStatusBarIcons = true,
            navigationBarColor = AppColors.page,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconActionButton(
                icon = AppIcons.ChevronLeft,
                contentDescription = "返回首页",
                onClick = onBack,
            )
            Text(
                text = "调试控制台",
                style = AppTypography.bodyStrong,
                color = AppColors.textPrimary,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "原始命令入口",
                style = AppTypography.caption,
                color = AppColors.textMuted,
            )
        }
        CgmScreen(
            state = state,
            patch = patch,
            onScanPatch = onScanPatch,
            onRead = onRead,
            onForceStopRead = onForceStopRead,
            onUpload = onUpload,
            onSyncTime = onSyncTime,
            onDelete = onDelete,
            onQueryHistory = onQueryHistory,
            onExpandPatch = onExpandPatch,
            onReconnect = onReconnect,
            modifier = Modifier.weight(1f),
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
