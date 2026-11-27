package com.biosensor.migratedev.ui.cgm

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.decisioncore.cgm.CgmCommandPurpose
import com.biosensor.migratedev.decisioncore.cgm.CgmFileAppendResult
import com.biosensor.migratedev.decisioncore.cgm.CgmReadPhase
import com.biosensor.migratedev.decisioncore.cgm.ValidationCheck
import com.biosensor.migratedev.decisioncore.upload.CgmResult
import com.biosensor.migratedev.decisioncore.upload.PredictionStats
import com.biosensor.migratedev.decisioncore.upload.ResultPoint
import com.biosensor.migratedev.decisioncore.upload.ResultUnit
import com.biosensor.migratedev.translation.cgm.CgmConnectionStatus
import com.biosensor.migratedev.translation.cgm.CgmDataSummary
import com.biosensor.migratedev.translation.cgm.CgmShortResult
import com.biosensor.migratedev.translation.cgm.CgmUiState
import com.biosensor.migratedev.translation.cgm.cgmCommandAvailability
import com.biosensor.migratedev.translation.patch.PatchUiState

private enum class CgmScreenTab(val title: String) {
    CACHE("缓存数据"),
    RESULT("分析结果"),
    HISTORY("历史数据")
}

@Composable
fun CgmScreen(
    state: CgmUiState,
    patch: PatchUiState,
    onScanPatch: () -> Unit,
    onRead: () -> Unit,
    onForceStopRead: () -> Unit,
    onUpload: () -> Unit,
    onSyncTime: () -> Unit,
    onDelete: () -> Unit,
    onQueryHistory: (fromText: String, toText: String) -> Unit,
    onExpandPatch: (patchId: String, fromText: String, toText: String) -> Unit,
    onReconnect: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var tab by remember { mutableStateOf(CgmScreenTab.CACHE) }
    LaunchedEffect(state.uploadPhase) {
        if (state.uploadPhase.running) tab = CgmScreenTab.RESULT
    }

    var dialogDismissed by remember(patch.activeUse, patch.loaded) { mutableStateOf(false) }
    val patchLocked = patch.bindingRequired
    val commandRunning = state.readPhase.running ||
        state.uploadPhase.running || state.shortRunning
    val availability = cgmCommandAvailability(
        patch = patch.snapshot,
        online = state.connectionStatus == CgmConnectionStatus.Connected,
        readRunning = state.readPhase.running,
        uploadRunning = state.uploadPhase.running,
        shortRunning = state.shortRunning,
    )

    if (patchLocked && !dialogDismissed && !patch.scanning) {
        AlertDialog(
            onDismissRequest = { dialogDismissed = true },
            title = { Text("请先绑定贴片") },
            text = {
                Text(
                    "贴片用于标识本次测试数据。绑定前不能读缓存、对时、删除或上传。\n\n" +
                        "使用时长从首次对时开始，到最后一次收到数据点结束。"
                )
            },
            confirmButton = {
                TextButton(onClick = onScanPatch) { Text("扫码绑定") }
            },
            dismissButton = {
                TextButton(onClick = { dialogDismissed = true }) { Text("稍后") }
            }
        )
    }

    val listState = rememberLazyListState()
    val scrollScope = rememberCoroutineScope()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header") {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("缓存明文流", style = MaterialTheme.typography.headlineSmall)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onScanPatch,
                            enabled = !commandRunning,
                        ) {
                            Text(if (patch.activeUse == null) "扫码绑定" else "更换贴片")
                        }
                        CgmConnectionIndicator(state.connectionStatus, onReconnect)
                    }
                }

                if (patch.sessionError != null) {
                    PatchBanner(
                        text = "读取贴片信息失败：${patch.sessionError}",
                        error = true,
                    )
                }
                if (patchLocked) {
                    PatchBanner(
                        text = "未绑定贴片，命令暂不可用",
                        error = false,
                        actionLabel = "去扫码",
                        onAction = {
                            dialogDismissed = false
                            onScanPatch()
                        }
                    )
                }
                if (patch.message != null) {
                    Text(
                        text = patch.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (patch.warnings.isNotEmpty()) {
                    PatchBanner(
                        text = patch.warnings.joinToString("\n"),
                        error = true,
                        actionLabel = "更换贴片",
                        onAction = onScanPatch,
                    )
                }
                patch.activeUse?.let { use ->
                    Spacer(Modifier.height(8.dp))
                    PatchCard(
                        use = use,
                        warnings = patch.warnings,
                        onReplace = onScanPatch,
                        replaceEnabled = availability.replacePatch,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Box {
                    CgmCommandBar(
                        onRead = onRead,
                        onForceStopRead = onForceStopRead,
                        onUpload = onUpload,
                        onSyncTime = onSyncTime,
                        onDelete = onDelete,
                        readEnabled = availability.read || state.readPhase.running,
                        uploadEnabled = availability.upload,
                        syncTimeEnabled = availability.syncTime,
                        deleteEnabled = availability.delete,
                    )
                    if (patchLocked) {
                        Box(
                            Modifier
                                .matchParentSize()
                                .clickable { dialogDismissed = false }
                        )
                    }
                }
                if (!patchLocked && patch.sessionError == null && !commandRunning &&
                    patch.snapshot != null && !patch.snapshot.synced &&
                    availability.reason != null
                ) {
                    Text(
                        text = availability.reason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                CgmStatusArea(state)
            }
        }
        item(key = "tabs") {
            TabRow(selectedTabIndex = tab.ordinal) {
                CgmScreenTab.entries.forEach { entry ->
                    Tab(
                        selected = entry == tab,
                        onClick = { tab = entry },
                        text = { Text(entry.title) }
                    )
                }
            }
        }
        when (tab) {
            CgmScreenTab.CACHE -> cgmDataBoardItems(
                state = state,
                listState = listState,
                scrollScope = scrollScope,
                firstItemIndex = CACHE_CONTENT_START_INDEX,
            )

            CgmScreenTab.RESULT -> item(key = "result") {
                CgmResultPanel(
                    state = state,
                    activeUse = patch.activeUse,
                    onUpload = onUpload,
                )
            }

            CgmScreenTab.HISTORY -> item(key = "history") {
                PatchHistoryPanel(
                    history = patch.history,
                    measurements = patch.measurements,
                    onQuery = onQueryHistory,
                    onExpand = onExpandPatch,
                )
            }
        }
    }
}

private const val CACHE_CONTENT_START_INDEX = 2

@Composable
private fun PatchBanner(
    text: String,
    error: Boolean,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (error) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.secondaryContainer
            }
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = text,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = if (error) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                }
            )
            if (actionLabel != null && onAction != null) {
                TextButton(onClick = onAction) { Text(actionLabel) }
            }
        }
    }
}

@Composable
private fun CgmConnectionIndicator(status: CgmConnectionStatus, onReconnect: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (status == CgmConnectionStatus.Reconnecting) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        }
        Text(
            text = when (status) {
                CgmConnectionStatus.Connected -> "已连接"
                CgmConnectionStatus.Reconnecting -> "重连中"
                CgmConnectionStatus.Disconnected -> "已掉线"
            },
            color = when (status) {
                CgmConnectionStatus.Connected -> MaterialTheme.colorScheme.primary
                CgmConnectionStatus.Reconnecting -> MaterialTheme.colorScheme.tertiary
                CgmConnectionStatus.Disconnected -> MaterialTheme.colorScheme.error
            },
            modifier = if (status == CgmConnectionStatus.Disconnected) {
                Modifier.clickable(onClickLabel = "重新连接", onClick = onReconnect)
            } else {
                Modifier
            }
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun CgmScreenPreview() {
    MaterialTheme {
        CgmScreen(
            state = CgmUiState(
                readPhase = CgmReadPhase.STOPPED,
                readMessage = "读取完成",
                progressPoints = 4,
                roundCount = 3,
                dataLines = listOf(
                    "Start Playback",
                    "LOG:1,1,1,2026-07-15 08:00:00",
                    "EIS1:1,60,1,2,3,4",
                    "LOG:2,4,1,2026-07-15 08:00:10",
                    "EIS2:1,60,5,6,7,8",
                    "LOG:3,2,2,2026-07-15 08:00:20",
                    "CA:1,100", "CA:2,101",
                    "Playback all done"
                ),
                shortResult = null,
                summary = CgmDataSummary(
                    recordCount = 9, eis1Points = 1, eis2Points = 1, caPoints = 2, segments = 3,
                    firstTime = "2026-07-15 08:00:00", lastTime = "2026-07-15 08:00:20",
                    measurements = 1
                ),
                validationChecks = listOf(
                    ValidationCheck("回放边界", true, "START 和 END 齐全"),
                    ValidationCheck("LOG:1 EIS1 / 点数", true, "声明 1 点，实际 1 点"),
                    ValidationCheck("LOG:2 EIS2 / 点数", true, "声明 1 点，实际 1 点"),
                    ValidationCheck("LOG:3 CA / seq", true, "seq 从 1 连续到 2")
                ),
                storageResult = CgmFileAppendResult(
                    "cgm/user-1/AA_01/2026-07-15.txt", 3, 2, 2, 2, 4,
                    addedSummaries = 1, duplicateSummaries = 1,
                    addedGroups = 1, duplicateGroups = 1, groupCount = 2
                ),
                sessionId = "preview", deviceId = "AA:01",
                result = CgmResult(
                    resultId = 99, jobId = 42, datasetId = 7,
                    unitCount = 1, pointCount = 2,
                    stats = PredictionStats(3.0, 9.0, 6.0, 1.0),
                    units = listOf(
                        ResultUnit(
                            unit = 1, title = "第一单元", pointCount = 2, mard = 0.12,
                            points = listOf(
                                ResultPoint(1, 60, "2026-07-15 08:00:00", 4.0, 4.2),
                                ResultPoint(2, 70, "2026-07-15 08:01:00", 6.5, 6.1)
                            )
                        )
                    )
                )
            ),
            patch = PatchUiState(loaded = true, bindingRequired = true),
            onScanPatch = {},
            onRead = {}, onForceStopRead = {}, onUpload = {}, onSyncTime = {}, onDelete = {},
            onQueryHistory = { _, _ -> },
            onExpandPatch = { _, _, _ -> }
        )
    }
}
