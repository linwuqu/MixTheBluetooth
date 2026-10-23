package com.biosensor.migratedev.ui.connection

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.translation.connection.DeviceItemUi

/** 三格强、两格中、一格弱;低于中档就只剩一格,无读数时三格全灰。 */
private const val RSSI_STRONG = -60
private const val RSSI_MEDIUM = -75

/**
 * 设备卡片:名称 +「上次连接」标记 + 地址/RSSI + 右侧信号格。
 *
 * 扫描结果不自动连接——用户自己点哪台就连哪台;上次连过的那台只做标记并排在最前。
 */
@Composable
fun DeviceCard(
    device: DeviceItemUi, enabled: Boolean, onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        device.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (device.isRemembered) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "（上次连接）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text(
                    buildString {
                        append(device.id)
                        device.rssi?.let {
                            append("  RSSI ")
                            append(it)
                        }
                    }, style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(Modifier.width(12.dp))
            RssiBars(device.rssi)
        }
    }
}

/** RSSI 信号格:强 ≥ -60 → 3 格,中 ≥ -75 → 2 格,其余 1 格。 */
@Composable
private fun RssiBars(rssi: Int?) {
    val level = when {
        rssi == null -> 0
        rssi >= RSSI_STRONG -> 3
        rssi >= RSSI_MEDIUM -> 2
        else -> 1
    }
    val activeColor = when (level) {
        3 -> MaterialTheme.colorScheme.primary
        2 -> MaterialTheme.colorScheme.tertiary
        1 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.outline
    }
    val idleColor = MaterialTheme.colorScheme.outlineVariant
    val description = when (level) {
        3 -> "信号强"
        2 -> "信号中"
        1 -> "信号弱"
        else -> "信号未知"
    }
    Canvas(
        modifier = Modifier
            .size(width = 20.dp, height = 16.dp)
            .semantics { contentDescription = description }
    ) {
        val gap = size.width * 0.12f
        val barWidth = (size.width - gap * 2) / 3
        listOf(0.45f, 0.72f, 1f).forEachIndexed { index, fraction ->
            val barHeight = size.height * fraction
            drawRoundRect(
                color = if (index < level) activeColor else idleColor,
                topLeft = Offset(index * (barWidth + gap), size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 4, barWidth / 4),
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun DeviceCardPreview() {
    MaterialTheme {
        DeviceCard(
            device = DeviceItemUi("AA:01", "BT24-S", -40, isRemembered = true),
            enabled = true,
            onClick = {})
    }
}
