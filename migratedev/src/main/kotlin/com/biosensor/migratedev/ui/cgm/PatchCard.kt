package com.biosensor.migratedev.ui.cgm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.decisioncore.patch.PatchUse

@Composable
fun PatchCard(
    use: PatchUse,
    warnings: List<String>,
    onReplace: () -> Unit,
    modifier: Modifier = Modifier,
    replaceEnabled: Boolean = true,
) {
    var expanded by remember(use.patchId, use.createdAtMillis) { mutableStateOf(false) }
    val alert = warnings.isNotEmpty()
    Card(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "贴片 ${use.shortId}",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = statusLabel(use, alert),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (alert) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary
                )
            }
            Text(
                "批次 ${use.info.lotNo ?: "—"}    厂商 ${use.info.manufacturer ?: "—"}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "制造 ${use.info.manufacturedOn ?: "—"}    有效期 ${use.info.expiresOn ?: "—"}",
                style = MaterialTheme.typography.bodySmall,
                color = if (alert) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                usageText(use),
                style = MaterialTheme.typography.bodySmall,
                color = if (use.overLimit()) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                syncText(use),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            warnings.forEach { warning ->
                Text(
                    warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "收起" else "详情")
                }
                TextButton(onClick = onReplace, enabled = replaceEnabled) { Text("更换贴片") }
            }
            if (expanded) {
                Text(
                    "ID ${use.patchId}\n" +
                        "型号 ${use.info.modelId ?: "—"}    溯源 ${use.info.traceabilityId ?: "—"}\n" +
                        "绑定于 ${formatPatchTime(use.createdAtMillis)}\n" +
                        "首次对时 ${use.firstSyncAtMillis?.let(::formatPatchTime) ?: "—"}\n" +
                        "最后数据点 ${use.lastDataPointAtMillis?.let(::formatPatchTime) ?: "—"}\n" +
                        "结束于 ${use.endedAtMillis?.let(::formatPatchTime) ?: "使用中"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun statusLabel(use: PatchUse, alert: Boolean): String = when {
    !use.active -> "已结束"
    use.firstSyncAtMillis == null -> "未对时"
    alert -> "需更换"
    else -> "使用中"
}

private fun usageText(use: PatchUse): String {
    val start = use.firstSyncAtMillis ?: return "使用时长 未开始（首次对时后计时）"
    val end = use.lastDataPointAtMillis ?: return "已对时，等待数据"
    val used = (end - start).coerceAtLeast(0)
    val max = use.info.maxUseMinutes?.let { " / 上限 ${formatDuration(it * 60_000L)}" } ?: ""
    return "使用时长 ${formatDuration(used)}$max"
}

private fun syncText(use: PatchUse): String =
    "首次同步时间 " + (use.firstSyncAtMillis?.let(::formatPatchClock) ?: "—")
