package com.biosensor.migratedev.ui.design.home.route

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biosensor.migratedev.translation.cgm.CgmIntent
import com.biosensor.migratedev.translation.cgm.CgmTranslation
import com.biosensor.migratedev.translation.patch.PatchIntent
import com.biosensor.migratedev.translation.patch.PatchTranslation
import com.biosensor.migratedev.ui.design.home.model.HomeActionKind
import com.biosensor.migratedev.ui.design.home.model.HomeActions
import com.biosensor.migratedev.ui.design.home.model.HomeBannerUi
import com.biosensor.migratedev.ui.design.home.model.HomeGuideAction
import com.biosensor.migratedev.ui.design.home.model.HomePermissionKind
import com.biosensor.migratedev.ui.design.home.outline.HomeScreen
import java.time.LocalDate

@Composable
fun HomeRoute(
    cgm: CgmTranslation,
    patch: PatchTranslation,
    onOpenSettings: () -> Unit = {},
    onChangeDevice: () -> Unit = {},
    modifier: Modifier = Modifier,
    clock: () -> Long = System::currentTimeMillis,
    today: () -> LocalDate = LocalDate::now,
) {
    val cgmState by cgm.uiState.collectAsStateWithLifecycle()
    val patchState by patch.uiState.collectAsStateWithLifecycle()
    var dismissedDialog by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    var cameraGranted by remember { mutableStateOf(context.hasCameraPermission()) }
    LaunchedEffect(Unit) { cgm.submit(CgmIntent.HomeEntered) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                cameraGranted = context.hasCameraPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val mapped = remember(cgmState, patchState, cameraGranted) {
        HomeUiStateMapper.map(
            cgmState, patchState, clock(), today(), cameraGranted
        )
    }
    val mappedDialogKey = mapped.dialog?.let { "${it.title}|${it.body}" }
    val state = if (mapped.dialog != null && dismissedDialog == mappedDialogKey) {
        mapped.copy(dialog = null)
    } else {
        mapped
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

                    HomeActionKind.SyncTime -> cgm.submit(CgmIntent.SyncTime)
                    HomeActionKind.Update -> cgm.submit(CgmIntent.Refresh)
                    HomeActionKind.Reconnect -> cgm.submit(CgmIntent.Reconnect)
                    else -> Unit
                }
            },
            onBannerAction = { banner ->
                when (banner) {
                    is HomeBannerUi.Guide -> when (banner.action) {
                        HomeGuideAction.ScanPatch -> patch.submit(PatchIntent.OpenScanner)
                        HomeGuideAction.SyncTime -> cgm.submit(CgmIntent.SyncTime)
                        HomeGuideAction.RetryConnect -> cgm.submit(CgmIntent.Reconnect)
                        HomeGuideAction.OpenDeviceList -> onChangeDevice()
                    }

                    is HomeBannerUi.Permission ->
                        if (banner.kind == HomePermissionKind.Camera) {
                            patch.submit(PatchIntent.OpenScanner)
                        }

                    else -> Unit
                }
            },
            onDeviceClick = onChangeDevice,
            onDialogPrimary = {
                when {
                    mapped.dialog?.primaryLabel == "重新对时" -> {
                        dismissedDialog = null
                        cgm.submit(CgmIntent.SyncTime)
                    }

                    mapped.dialog?.primaryLabel?.startsWith("重新") == true -> {
                        dismissedDialog = null
                        cgm.submit(CgmIntent.Refresh)
                    }

                    else -> dismissedDialog = mappedDialogKey
                }
            },
            onDialogSecondary = { dismissedDialog = mappedDialogKey },
            onDismissOverlay = { dismissedDialog = mappedDialogKey },
        ),
    )
}

private fun Context.hasCameraPermission(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
