package com.biosensor.migratedev.ui.design.preview

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.biosensor.migratedev.translation.connection.ConnectionPhase
import com.biosensor.migratedev.translation.connection.ConnectionUiState
import com.biosensor.migratedev.translation.connection.DeviceItemUi
import com.biosensor.migratedev.ui.connection.ConnectionScreen
import com.biosensor.migratedev.ui.design.token.MigrateDevTheme

/** 仅 debug：连接页三态截图入口。 */
class ConnectionPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = intent.getStringExtra(EXTRA_STATE).orEmpty()
        val devices = listOf(
            DeviceItemUi("AA:01", "HIB592NU5415", -40, isRemembered = true),
            DeviceItemUi("BB:02", "JUGB8426JUG", -55, isRemembered = false),
            DeviceItemUi("CC:03", "HUYL9268K85", -75, isRemembered = false),
        )
        val state = when (mode) {
            "connecting" -> ConnectionUiState(
                phase = ConnectionPhase.Connecting,
                devices = devices,
                rememberedDeviceId = "AA:01",
                isRefreshing = false,
                message = null,
            )

            "connected" -> ConnectionUiState(
                phase = ConnectionPhase.Connected,
                devices = listOf(devices.first()),
                rememberedDeviceId = "AA:01",
                isRefreshing = false,
                message = null,
            )

            "failed" -> ConnectionUiState(
                phase = ConnectionPhase.Failed,
                devices = devices,
                rememberedDeviceId = null,
                isRefreshing = false,
                message = "蓝牙扫描失败，请重试",
            )

            else -> ConnectionUiState(
                phase = ConnectionPhase.Scanning,
                devices = devices,
                rememberedDeviceId = "AA:01",
                isRefreshing = false,
                message = null,
            )
        }
        setContent {
            MigrateDevTheme {
                ConnectionScreen(
                    state = state,
                    pendingDeviceId = if (mode == "connecting") "AA:01" else null,
                    onRefresh = {},
                    onDeviceSelected = {},
                    onBack = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    companion object {
        const val EXTRA_STATE = "state"
    }
}
