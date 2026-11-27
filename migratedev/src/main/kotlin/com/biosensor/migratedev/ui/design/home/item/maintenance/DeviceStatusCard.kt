package com.biosensor.migratedev.ui.design.home.item.maintenance

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.home.model.DeviceState
import com.biosensor.migratedev.ui.design.home.model.HomeDeviceUi
import com.biosensor.migratedev.ui.design.icon.AppIcons
import com.biosensor.migratedev.ui.design.token.AppBrushes
import com.biosensor.migratedev.ui.design.token.AppColors
import com.biosensor.migratedev.ui.design.token.AppDimens
import com.biosensor.migratedev.ui.design.token.AppTypography

@Composable
fun DeviceStatusCard(
    device: HomeDeviceUi,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    val connected = device.state == DeviceState.Connected
    val stateColor = if (connected) {
        AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha)
    } else {
        AppColors.icon
    }
    Box(
        modifier = modifier
            .width(AppDimens.cardWidth)
            .height(116.dp)
            .clip(AppBrushes.cardShape)
            .clickable(onClick = onClick)
            .background(AppColors.white90),
    ) {
        Text(
            text = "设备状态",
            modifier = Modifier
                .offset(x = AppDimens.space16, y = AppDimens.space16)
                .width(172.dp),
            style = AppTypography.headingCard,
            color = AppColors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Box(
            modifier = Modifier
                .offset(x = 232.dp, y = 26.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(if (connected) AppColors.connected else AppColors.disconnected),
        )
        Text(
            text = device.stateText(),
            modifier = Modifier
                .offset(x = 244.dp, y = 19.dp)
                .width(52.dp),
            style = AppTypography.caption,
            color = stateColor,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
        Text(
            text = device.deviceId,
            modifier = Modifier
                .offset(x = AppDimens.space16, y = 48.dp)
                .width(296.dp),
            style = AppTypography.bodyStrong,
            color = if (device.state == DeviceState.Unpaired) {
                AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha)
            } else {
                AppColors.textPrimary
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            imageVector = AppIcons.Signal,
            contentDescription = null,
            modifier = Modifier
                .offset(x = AppDimens.space16, y = 86.dp)
                .size(AppDimens.icon12),
            tint = AppColors.icon,
        )
        Text(
            text = device.signalText,
            modifier = Modifier
                .offset(x = 36.dp, y = 84.dp)
                .width(92.dp),
            style = AppTypography.caption,
            color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            imageVector = AppIcons.Battery,
            contentDescription = null,
            modifier = Modifier
                .offset(x = 186.dp, y = 86.dp)
                .size(AppDimens.icon12),
            tint = AppColors.icon,
        )
        Text(
            text = device.batteryText,
            modifier = Modifier
                .offset(x = 206.dp, y = 84.dp)
                .width(90.dp),
            style = AppTypography.caption,
            color = AppColors.textPrimary.copy(alpha = AppDimens.secondaryTextAlpha),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            imageVector = AppIcons.ChevronRight,
            contentDescription = null,
            modifier = Modifier
                .offset(x = 280.dp, y = 20.dp)
                .size(AppDimens.icon12),
            tint = AppColors.icon,
        )
    }
}

private fun HomeDeviceUi.stateText(): String = when (state) {
    DeviceState.Connected -> "已连接"
    DeviceState.Disconnected -> "已断开"
    DeviceState.Unpaired -> "未连接"
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 148)
@Composable
private fun DeviceStatusCardConnectedPreview() {
    DeviceStatusCard(
        device = HomeDeviceUi(
            state = DeviceState.Connected,
            deviceId = "HIB592NU5415",
        ),
        modifier = Modifier.padding(16.dp),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 148)
@Composable
private fun DeviceStatusCardDisconnectedPreview() {
    DeviceStatusCard(
        device = HomeDeviceUi(
            state = DeviceState.Disconnected,
            deviceId = "HIB592NU5415",
        ),
        modifier = Modifier.padding(16.dp),
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 148)
@Composable
private fun DeviceStatusCardUnpairedPreview() {
    DeviceStatusCard(
        device = HomeDeviceUi(
            state = DeviceState.Unpaired,
            deviceId = "尚未连接设备",
        ),
        modifier = Modifier.padding(16.dp),
    )
}
