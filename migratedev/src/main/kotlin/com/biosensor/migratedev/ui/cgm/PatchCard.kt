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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.decisioncore.patch.PatchArchive
import com.biosensor.migratedev.decisioncore.patch.PatchUse
import com.biosensor.migratedev.decisioncore.patch.PatchUseState

/**
 * 当前使用周期卡片。只有 activeUse 存在才渲染——「贴片必须在扫描以后出现」是结构上成立的，
 * 不靠文案约束。
 *
 * 过期/超限只把状态 chip 与对应明细行染成 error 色；不隐藏按钮、不弹窗、不拦命令。
 */
@Composable
fun PatchCard(
    use: PatchUse,
    warning: String?,
    onReplace: () -> Unit,
    onRebuild: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(use.useId) { mutableStateOf(false) }
    val alert = warning != null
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
                timeRangeText(use),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "绑定于 ${PatchArchive.formatTime(use.boundAtMillis)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (warning != null) {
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
                TextButton(onClick = onRebuild) { Text("重新整理") }
                TextButton(onClick = onReplace) { Text("更换贴片") }
            }
            if (expanded) {
                Text(
                    "ID ${use.info.patchId}\n" +
                        "型号 ${use.info.modelId ?: "—"}    标定 ${use.info.calibrationRef ?: "—"}\n" +
                        "溯源 ${use.info.traceabilityId ?: "—"}\n" +
                        "归档 【${use.info.patchId}】+【${use.boundAtMillis}】.txt\n" +
                        "已归档 ${use.archivedSegments} 段 · ${use.archivedMeasurements} 次测量 · " +
                        "${use.archivedPoints} 点\n" +
                        "设备时间 ${use.lastMeasuredAtText ?: "—"}\n" +
                        "最近上传 ${use.lastUploadAtMillis?.let(PatchArchive::formatTime) ?: "—"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun statusLabel(use: PatchUse, alert: Boolean): String = when {
    use.state != PatchUseState.ACTIVE -> "已结束"
    use.firstSyncAtMillis == null -> "未对时"
    alert -> "需更换"
    else -> "使用中"
}

private fun usageText(use: PatchUse): String {
    val start = use.firstSyncAtMillis ?: return "使用时长 未开始（首次对时后计时）"
    val end = use.lastDataPointAtMillis ?: return "已对时，等待数据"
    val used = (end - start).coerceAtLeast(0)
    val max = use.info.maxUseMinutes?.let { " / 上限 $it 分钟" } ?: ""
    return "使用时长 ${formatUsage(used)}$max"
}

private fun timeRangeText(use: PatchUse): String {
    val start = use.firstSyncAtMillis?.let(PatchArchive::formatTime) ?: "—"
    val end = use.lastDataPointAtMillis?.let(PatchArchive::formatTime) ?: "—"
    return "$start 首次对时  →  $end 最后数据点"
}

private fun formatUsage(millis: Long): String {
    val minutes = millis / 60_000
    return when {
        minutes < 1 -> "不足 1 分钟"
        minutes < 60 -> "$minutes 分钟"
        else -> "${minutes / 60} 小时 ${minutes % 60} 分"
    }
}

/** 供预览/无 MaterialTheme 的调用点复用 error 色的兜底。 */
internal val PatchAlertColor: Color get() = Color(0xFFB3261E)
