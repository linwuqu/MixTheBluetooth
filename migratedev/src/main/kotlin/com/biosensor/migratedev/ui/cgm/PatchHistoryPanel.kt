package com.biosensor.migratedev.ui.cgm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryItem
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryResult
import com.biosensor.migratedev.decisioncore.patch.PatchHistoryState
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val TEXT_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

@Composable
fun PatchHistoryPanel(
    history: PatchHistoryState,
    measurements: Map<String, PatchHistoryResult>,
    onQuery: (fromText: String, toText: String) -> Unit,
    onExpand: (patchId: String, fromText: String, toText: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = remember { LocalDate.now() }
    var fromText by remember { mutableStateOf(today.atStartOfDay().format(TEXT_FORMAT)) }
    var toText by remember { mutableStateOf(today.atTime(LocalTime.MAX).format(TEXT_FORMAT)) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "历史时间按设备时钟记录；未对时时可能不准",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = fromText,
            onValueChange = { fromText = it },
            label = { Text("开始  yyyy-MM-dd HH:mm:ss") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = toText,
            onValueChange = { toText = it },
            label = { Text("结束  yyyy-MM-dd HH:mm:ss") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = false, onClick = {
                fromText = LocalDate.now().atStartOfDay().format(TEXT_FORMAT)
                toText = LocalDate.now().atTime(LocalTime.MAX).format(TEXT_FORMAT)
            }, label = { Text("今天") })
            FilterChip(selected = false, onClick = {
                fromText = LocalDate.now().minusDays(6).atStartOfDay().format(TEXT_FORMAT)
                toText = LocalDate.now().atTime(LocalTime.MAX).format(TEXT_FORMAT)
            }, label = { Text("近 7 天") })
            FilterChip(selected = false, onClick = {
                fromText = LocalDate.now().minusDays(29).atStartOfDay().format(TEXT_FORMAT)
                toText = LocalDate.now().atTime(LocalTime.MAX).format(TEXT_FORMAT)
            }, label = { Text("近 30 天") })
        }
        TextButton(onClick = { onQuery(fromText, toText) }) { Text("查询") }
        when (history) {
            PatchHistoryState.Idle -> Text(
                "选择时间范围后查询",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            PatchHistoryState.Loading -> CircularProgressIndicator()

            PatchHistoryState.NotConfigured -> Card {
                Text(
                    "历史查询需要后端接口，当前版本尚未接入。\n" +
                        "本机数据按日期保存在 cgm/<账号>/<设备>/ 目录，可先读缓存再上传。",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            is PatchHistoryState.Failed -> Text(
                "查询失败：${history.reason}",
                color = MaterialTheme.colorScheme.error
            )

            is PatchHistoryState.Loaded -> if (history.items.isEmpty()) {
                Text(
                    "该时间范围内没有数据",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                history.items.forEach { item ->
                    HistoryItemCard(
                        item = item,
                        measurement = measurements[item.patchId],
                        onExpand = {
                            onExpand(item.patchId, history.fromText, history.toText)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryItemCard(
    item: PatchHistoryItem,
    measurement: PatchHistoryResult?,
    onExpand: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                "贴片 ${item.shortId} · 批次 ${item.lotNo ?: "—"}",
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                "厂商 ${item.manufacturer ?: "—"}",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "${formatPatchTime(item.createdAtMillis)} 绑定 ~ " +
                    (item.lastDataPointAtMillis?.let(::formatPatchTime) ?: "—"),
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                "首次对时 ${item.firstSyncAtMillis?.let(::formatPatchTime) ?: "—"} · " +
                    "结束 ${item.endedAtMillis?.let(::formatPatchTime) ?: "使用中"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onExpand) { Text("展开测量") }
            when (measurement) {
                is PatchHistoryResult.Ok -> measurement.items.forEach { detail ->
                    Text(
                        "${detail.shortId} · 绑定 ${formatPatchTime(detail.createdAtMillis)} · " +
                            "最后数据点 " +
                            (detail.lastDataPointAtMillis?.let(::formatPatchTime) ?: "—"),
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                PatchHistoryResult.NotConfigured -> Unit
                is PatchHistoryResult.Failed -> Text(
                    "测量明细失败：${measurement.reason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )

                null -> Unit
            }
        }
    }
}

internal fun parseHistoryTime(text: String): Long? = runCatching {
    LocalDateTime.parse(text, TEXT_FORMAT).atZone(java.time.ZoneId.systemDefault())
        .toInstant().toEpochMilli()
}.getOrNull()
