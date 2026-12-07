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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val devices = remember(state.devices, state.rememberedDeviceId) {
        buildList {
            if (state.rememberedDeviceId != null &&
                state.devices.none { it.id == state.rememberedDeviceId }
            ) {
                add(
                    DeviceItemUi(
                        id = state.rememberedDeviceId,
                        name = "我的设备",
                        rssi = null,
                        isRemembered = true,
                    )
                )
            }
            addAll(state.devices)
        }.distinctBy { it.id }
    }
    val selected = devices.firstOrNull { it.id == selectedId }
    val selectedScanned = selected != null && state.devices.any { it.id == selected.id }
    val pendingName = devices.firstOrNull { it.id == pendingDeviceId }?.name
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
                    text = "设备列表",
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
                if (devices.isEmpty()) {
                    EmptyDevices(scanning)
                } else {
                    devices.forEach { device ->
                        val connecting = state.phase == ConnectionPhase.Connecting &&
                            device.id == (pendingDeviceId ?: selectedId)
                        val connected = state.phase == ConnectionPhase.Connected &&
                            device.id == state.rememberedDeviceId
                        val discovered = state.devices.any { it.id == device.id }
                        val failed = state.phase == ConnectionPhase.Failed &&
                            state.failedDeviceId == device.id
                        DeviceRow(
                            device = device,
                            connecting = connecting,
                            connected = connected,
                            discovered = discovered,
                            failed = failed,
                            selected = device.id == selectedId,
                            canSelect = canSelect,
                            onClick = {
                                if (device.isRemembered && discovered) {
                                    onDeviceSelected(device.id)
                                } else {
                                    selectedId = device.id
                                }
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.height(AppDimens.space24))
        }

        PrimaryWideButton(
            label = connectionButtonLabel(
                state = state,
                selected = selected,
                selectedScanned = selectedScanned,
                canSelect = canSelect,
            ),
            enabled = selected != null && canSelect,
            onClick = {
                val target = selected ?: return@PrimaryWideButton
                if (!selectedScanned) onRefresh() else onDeviceSelected(target.id)
            },
        )
        Text(
            text = "连接成功后进入首页 · 本机一次只连接一台设备",
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = AppDimens.space8, bottom = AppDimens.space16),
            style = AppTypography.caption,
            color = AppColors.textMuted,
        )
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
    discovered: Boolean,
    failed: Boolean,
    selected: Boolean,
    canSelect: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(65.dp)
            .clip(RoundedCornerShape(AppDimens.radius12))
            .background(if (selected) AppColors.control else AppColors.white)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) AppColors.brand else AppColors.white,
                shape = RoundedCornerShape(AppDimens.radius12),
            )
            .clickable(enabled = canSelect, onClick = onClick)
            .padding(start = AppDimens.space16, end = AppDimens.space16),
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
                text = when {
                    connecting -> "正在连接…"
                    connected -> "已连接"
                    failed -> "连接失败，可重试"
                    discovered -> signalText(device.rssi)
                    device.isRemembered -> "未发现，正在重连"
                    else -> "未发现"
                },
                style = AppTypography.caption,
                color = AppColors.textMuted,
                maxLines = 1,
            )
        }
        when {
            connecting -> CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 1.5.dp,
                color = AppColors.brand,
            )

            connected -> Text(
                text = "当前设备",
                style = AppTypography.captionStrong,
                color = AppColors.brand,
            )

            failed -> Text(
                text = "重试",
                style = AppTypography.captionStrong,
                color = AppColors.notificationAlert,
            )

            selected -> Text(
                text = "已选择",
                style = AppTypography.captionStrong,
                color = AppColors.textAction,
            )

            device.isRemembered -> Text(
                text = "上次连接",
                style = AppTypography.caption,
                color = AppColors.textMuted,
            )
        }
    }
}

@Composable
private fun PrimaryWideButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppDimens.space16)
            .height(48.dp)
            .clip(RoundedCornerShape(AppDimens.radius24))
            .background(if (enabled) AppColors.brand else AppColors.disabledSurface)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = AppTypography.action,
            color = if (enabled) AppColors.white else AppColors.disabledText,
        )
    }
}

private fun connectionButtonLabel(
    state: ConnectionUiState,
    selected: DeviceItemUi?,
    selectedScanned: Boolean,
    canSelect: Boolean,
): String = when {
    state.phase == ConnectionPhase.Connected -> "已连接"
    state.phase == ConnectionPhase.Connecting -> "连接中…"
    selected == null -> "请选择设备"
    !canSelect -> "请稍候…"
    !selectedScanned -> "重新扫描"
    selected.isRemembered -> "连接"
    else -> "绑定并连接"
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
        ConnectionPhase.Connecting ->
            "正在连接 ${pendingName ?: state.rememberedDeviceId ?: "设备"}…"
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
            bindingLoaded = true,
            autoConnect = true,
            isRefreshing = false,
            message = null,
        ),
        pendingDeviceId = null,
        onRefresh = {},
        onDeviceSelected = {},
        onBack = {},
    )
}
