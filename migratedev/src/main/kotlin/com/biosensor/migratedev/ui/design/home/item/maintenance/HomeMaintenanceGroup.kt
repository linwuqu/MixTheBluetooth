package com.biosensor.migratedev.ui.design.home.item.maintenance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.ui.design.home.model.DeviceState
import com.biosensor.migratedev.ui.design.home.model.HomeDeviceUi
import com.biosensor.migratedev.ui.design.home.model.HomePatchUi
import com.biosensor.migratedev.ui.design.home.model.PatchProgressState
import com.biosensor.migratedev.ui.design.token.AppDimens

@Composable
fun HomeMaintenanceGroup(
    patch: HomePatchUi,
    device: HomeDeviceUi,
    modifier: Modifier = Modifier,
    onDeviceClick: () -> Unit = {},
) {
    Column(
        modifier = modifier.width(AppDimens.cardWidth),
        verticalArrangement = Arrangement.spacedBy(AppDimens.space12),
    ) {
        PatchProgressCard(patch = patch)
        DeviceStatusCard(device = device, onClick = onDeviceClick)
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFF4FBFB, widthDp = 360, heightDp = 264)
@Composable
private fun HomeMaintenanceGroupPreview() {
    HomeMaintenanceGroup(
        patch = HomePatchUi(
            state = PatchProgressState.Active,
            statusText = "贴片1 · 使用中",
            usedFraction = 0.56f,
            usedText = "已使用56%",
            remainingText = "剩余5h17m",
        ),
        device = HomeDeviceUi(
            state = DeviceState.Connected,
            deviceId = "HIB592NU5415",
        ),
        modifier = Modifier.padding(16.dp),
    )
}
