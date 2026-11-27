package com.biosensor.migratedev.ui.patch

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.biosensor.scanner.ScannerView
import com.biosensor.scanner.api.BarcodeFormat
import com.biosensor.scanner.api.ScanResult
import com.biosensor.scanner.api.ScannerConfig
import com.biosensor.scanner.api.ScannerError
import com.biosensor.scanner.api.ScannerListener

@Suppress("DEPRECATION")
@Composable
fun PatchScanScreen(
    message: String?,
    onCodeScanned: (text: String?, rawBytes: ByteArray?) -> Unit,
    onClose: (reason: String?) -> Unit,
) {
    var accessReady by rememberSaveable { mutableStateOf(false) }
    CameraAccessGate(
        onAccessReady = { accessReady = true },
        onPermissionDenied = { onClose(PERMISSION_DENIED) },
    )
    if (!accessReady) return

    val view = LocalView.current
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity, view) {
        val window = activity?.window
        val oldStatus = window?.statusBarColor
        val oldNav = window?.navigationBarColor
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val oldLightStatus = controller?.isAppearanceLightStatusBars ?: true
        val oldLightNav = controller?.isAppearanceLightNavigationBars ?: true
        if (window != null) {
            window.statusBarColor = Color.Black.toArgb()
            window.navigationBarColor = Color.Black.toArgb()
            controller?.isAppearanceLightStatusBars = false
            controller?.isAppearanceLightNavigationBars = false
        }
        onDispose {
            if (window != null && oldStatus != null) {
                window.statusBarColor = oldStatus
                window.navigationBarColor = oldNav ?: oldStatus
                controller?.isAppearanceLightStatusBars = oldLightStatus
                controller?.isAppearanceLightNavigationBars = oldLightNav
            }
        }
    }

    BackHandler(onBack = { onClose(null) })

    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnCodeScanned = rememberUpdatedState(onCodeScanned)
    val scanner = remember { mutableStateOf<ScannerView?>(null) }
    val scannerError = remember { mutableStateOf<String?>(null) }
    val hasFlash = remember { mutableStateOf(false) }
    val torchOn = remember { mutableStateOf(false) }

    val listener = remember {
        object : ScannerListener {
            override fun onScannerReady(hasFlashUnit: Boolean) {
                hasFlash.value = hasFlashUnit
            }

            override fun onScanResult(result: ScanResult) = deliver(result)

            override fun onCodeSelected(result: ScanResult) = deliver(result)

            override fun onScannerError(error: ScannerError) {
                scannerError.value = error.message
            }

            private fun deliver(result: ScanResult) {
                scannerError.value = null
                latestOnCodeScanned.value(result.text, result.rawBytes)
            }
        }
    }

    LaunchedEffect(lifecycleOwner, scanner.value) {
        scanner.value?.bindToLifecycle(lifecycleOwner)
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { context ->
                ScannerView(context).apply {
                    config = ScannerConfig(
                        formats = setOf(BarcodeFormat.DATA_MATRIX),
                        maxSymbolsPerFrame = MAX_CODES_ON_SCREEN,
                        tapToSelect = true,
                    )
                    scannerListener = listener
                    scanner.value = this
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { view ->
                view.scannerListener = null
                view.release()
            }
        )

        Column(modifier = Modifier.align(Alignment.TopStart).padding(20.dp)) {
            Text(
                "扫描贴片",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "对准贴片上的码。画面里有多枚时,点一下要绑的那枚;点别处是对焦",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.85f)
            )
        }

        ScanFooter(
            complaint = message ?: scannerError.value,
            hasFlash = hasFlash.value,
            torchOn = torchOn.value,
            onToggleTorch = {
                val next = !torchOn.value
                torchOn.value = next
                scanner.value?.setTorch(next)
            },
            onClose = { onClose(null) },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun ScanFooter(
    complaint: String?,
    hasFlash: Boolean,
    torchOn: Boolean,
    onToggleTorch: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (complaint != null) {
            Text(
                text = complaint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.errorContainer,
                        RoundedCornerShape(8.dp)
                    )
                    .padding(12.dp)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (hasFlash) {
                OutlinedButton(onClick = onToggleTorch) {
                    Text(if (torchOn) "关闭闪光灯" else "打开闪光灯")
                }
            }
            Button(onClick = onClose) { Text("跳过") }
        }
    }
}

private const val PERMISSION_DENIED = "没有相机权限,无法扫码"

private const val MAX_CODES_ON_SCREEN = 6

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
