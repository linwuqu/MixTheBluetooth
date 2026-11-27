package com.biosensor.migratedev.ui.connection

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.translation.connection.ConnectionPhase
import com.biosensor.migratedev.translation.connection.ConnectionUiState
import com.biosensor.migratedev.translation.connection.DeviceItemUi
import com.biosensor.migratedev.ui.design.component.item.button.BannerActionButton
import com.biosensor.migratedev.ui.design.component.item.button.IconActionButton
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.outline.SystemBarsEffect
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

@Composable
fun ConnectionScreen(
    state: ConnectionUiState,
    pendingDeviceId: String?,
    onRefresh: () -> Unit,
    onDeviceSelected: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scanning = state.phase == ConnectionPhase.Scanning ||
        state.phase == ConnectionPhase.Connecting
    val canSelect = state.phase == ConnectionPhase.Scanning ||
        state.phase == ConnectionPhase.Failed
    val pendingName = state.devices.firstOrNull { it.id == pendingDeviceId }?.name
    SystemBarsEffect(
        statusBarColor = AppColors.page,
        lightStatusBarIcons = true,
        navigationBarColor = AppColors.page,
    )

    Column(modifier.fillMaxSize().background(AppColors.page)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .padding(top = 20.dp),
        ) {
            IconActionButton(
                icon = AppIcons.ChevronLeft,
                contentDescription = "返回首页",
                onClick = onBack,
                modifier = Modifier.padding(start = AppDimens.space8),
            )
            Text(
                text = "设备连接",
                modifier = Modifier.align(Alignment.Center),
                style = AppTypography.headingCard,
                color = AppColors.textPrimary,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(AppDimens.space8))
            BluetoothRadar()
            Spacer(Modifier.height(AppDimens.space8))
            Text(
                text = statusTitle(state),
                style = AppTypography.bodyStrong,
                color = AppColors.textPrimary,
            )
            Text(
                text = statusDescription(state, pendingName),
                modifier = Modifier
                    .padding(top = AppDimens.space4)
                    .padding(horizontal = AppDimens.space24),
                style = AppTypography.caption,
                color = AppColors.textMuted,
            )
            Spacer(Modifier.height(AppDimens.space20))

            if (state.phase == ConnectionPhase.Failed && state.message != null) {
                ScanFailureBanner(
                    text = state.message,
                    onRetry = onRefresh,
                )
                Spacer(Modifier.height(AppDimens.space12))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = AppDimens.space16, end = AppDimens.space8)
                    .height(44.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "附近设备",
                    modifier = Modifier.weight(1f),
                    style = AppTypography.body,
                    color = AppColors.textPrimary,
                )
                IconActionButton(
                    icon = AppIcons.Refresh,
                    contentDescription = "刷新",
                    onClick = onRefresh,
                    enabled = state.phase == ConnectionPhase.Scanning ||
                        state.phase == ConnectionPhase.Failed,
                    tint = AppColors.icon,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AppDimens.space16),
                verticalArrangement = Arrangement.spacedBy(AppDimens.space10),
            ) {
                if (state.devices.isEmpty()) {
                    EmptyDevices(scanning)
                } else {
                    state.devices.forEach { device ->
                        val connecting = state.phase == ConnectionPhase.Connecting &&
                            device.id == pendingDeviceId
                        val connected = state.phase == ConnectionPhase.Connected &&
                            device.id == state.rememberedDeviceId
                        DeviceRow(
                            device = device,
                            connecting = connecting,
                            connected = connected,
                            canSelect = canSelect && !connecting,
                            onClick = { onDeviceSelected(device.id) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(AppDimens.space24))
            Text(
                text = "连接成功后进入首页 · 本机一次只连接一台设备",
                modifier = Modifier.padding(horizontal = AppDimens.space24),
                style = AppTypography.caption,
                color = AppColors.textMuted,
            )
            Spacer(Modifier.height(AppDimens.space24))
        }
    }
}

@Composable
private fun BluetoothRadar() {
    Box(
        modifier = Modifier
            .size(200.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    0f to AppColors.white,
                    0.55f to AppColors.control,
                    1f to AppColors.page,
                )
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(142.dp)
                .border(1.dp, AppColors.controlBorder, CircleShape)
        )
        Box(
            modifier = Modifier
                .size(92.dp)
                .clip(CircleShape)
                .background(AppColors.white),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = AppIcons.Bluetooth,
                contentDescription = null,
                modifier = Modifier.size(46.dp),
                tint = AppColors.textGlucose,
            )
        }
    }
}

@Composable
private fun DeviceRow(
    device: DeviceItemUi,
    connecting: Boolean,
    connected: Boolean,
    canSelect: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(65.dp)
            .clip(RoundedCornerShape(AppDimens.radius12))
            .background(AppColors.white)
            .padding(start = AppDimens.space16, end = AppDimens.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.name,
                style = AppTypography.bodyStrong,
                color = AppColors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = signalText(device.rssi),
                style = AppTypography.caption,
                color = AppColors.textMuted,
                maxLines = 1,
            )
        }
        ConnectButton(
            connecting = connecting,
            connected = connected,
            enabled = canSelect,
            onClick = onClick,
        )
    }
}

@Composable
private fun ConnectButton(
    connecting: Boolean,
    connected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val active = connecting || connected
    Box(
        modifier = Modifier
            .width(82.dp)
            .height(32.dp)
            .clip(RoundedCornerShape(AppDimens.radius16))
            .background(
                if (active || enabled) AppColors.brand else AppColors.disabledSurface
            )
            .clickable(enabled = enabled && !active, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        when {
            connecting -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(11.dp),
                    strokeWidth = 1.5.dp,
                    color = AppColors.white,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "连接中",
                    style = AppTypography.caption,
                    color = AppColors.white,
                )
            }

            else -> Text(
                text = if (connected) "已连接" else "连接",
                style = AppTypography.caption,
                color = if (active || enabled) AppColors.white else AppColors.disabledText,
            )
        }
    }
}

@Composable
private fun EmptyDevices(scanning: Boolean) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(96.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (scanning) "正在搜索附近设备…" else "没有发现设备",
            style = AppTypography.caption,
            color = AppColors.textMuted,
        )
    }
}

@Composable
private fun ScanFailureBanner(text: String, onRetry: () -> Unit) {
    Row(
        modifier = Modifier
            .width(AppDimens.cardWidth)
            .height(56.dp)
            .clip(RoundedCornerShape(AppDimens.radius12))
            .background(AppColors.white)
            .padding(horizontal = AppDimens.space12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(AppColors.notificationAlert)
        )
        Spacer(Modifier.width(AppDimens.space12))
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            style = AppTypography.caption,
            color = AppColors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(AppDimens.space8))
        BannerActionButton("重试", onRetry)
    }
}

private fun statusTitle(state: ConnectionUiState): String =
    when (state.phase) {
        ConnectionPhase.AwaitingBluetoothAccess -> "等待蓝牙授权"
        ConnectionPhase.Scanning -> "设备搜索中"
        ConnectionPhase.Connecting -> "设备连接中"
        ConnectionPhase.Connected -> "设备已连接"
        ConnectionPhase.Failed -> "连接失败"
        ConnectionPhase.EndingSession, ConnectionPhase.LogoutReady -> "正在退出"
    }

private fun statusDescription(state: ConnectionUiState, pendingName: String?): String =
    when (state.phase) {
        ConnectionPhase.AwaitingBluetoothAccess -> "请在系统弹窗中允许蓝牙"
        ConnectionPhase.Scanning -> "请确保设备已开启并靠近手机"
        ConnectionPhase.Connecting -> "正在连接 ${pendingName ?: "设备"}…"
        ConnectionPhase.Connected -> "当前设备 ${state.rememberedDeviceId ?: pendingName ?: ""}"
        ConnectionPhase.Failed -> state.message ?: "请检查蓝牙后重试"
        ConnectionPhase.EndingSession, ConnectionPhase.LogoutReady -> "请稍候"
    }

private fun signalText(rssi: Int?): String = when {
    rssi == null -> "信号未知"
    rssi >= -55 -> "信号强"
    rssi >= -70 -> "信号中"
    else -> "信号弱"
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 800)
@Composable
private fun ConnectionScreenPreview() {
    ConnectionScreen(
        state = ConnectionUiState(
            phase = ConnectionPhase.Scanning,
            devices = listOf(
                DeviceItemUi("AA:01", "HIB592NU5415", -40, isRemembered = true),
                DeviceItemUi("BB:02", "JUGB8426JUG", -55, isRemembered = false),
                DeviceItemUi("CC:03", "HUYL9268K85", -75, isRemembered = false),
            ),
            rememberedDeviceId = "AA:01",
            isRefreshing = false,
            message = null,
        ),
        pendingDeviceId = null,
        onRefresh = {},
        onDeviceSelected = {},
        onBack = {},
    )
}
