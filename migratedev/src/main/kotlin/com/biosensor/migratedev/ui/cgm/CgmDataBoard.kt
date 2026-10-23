package com.biosensor.migratedev.ui.cgm

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.biosensor.migratedev.decisioncore.cgm.CgmReadPhase
import com.biosensor.migratedev.translation.cgm.CgmUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 缓存页的全部条目：标题行 + 基本信息 + 校验 + 文件保存 + 完整数据。
 *
 * 不再自己持有 LazyColumn——整个页面（头部、页签、看板）共用一个滚动容器，
 * 这里只向宿主列表追加条目，18k+ 行数据仍按需组合。
 * [firstItemIndex] 是本区块第一条在宿主列表中的下标，用于“数据开头/末尾”跳转；
 * 接收新数据时不强制跳到底部，便于检查前面的数据。
 */
fun LazyListScope.cgmDataBoardItems(
    state: CgmUiState,
    listState: LazyListState,
    scrollScope: CoroutineScope,
    firstItemIndex: Int,
) {
    // 每条校验都是一个 Lazy 条目;失败原因在同一个条目里换行,不额外占用条目
    val checkRows = state.validationChecks.size.coerceAtLeast(1)
    // 本区块内:标题行 + 基本信息 + 校验标题 + 校验行(checkRows) + 文件保存 + 完整数据标题
    val dataStartIndex = firstItemIndex + 5 + checkRows
    val scrollTo: (Int) -> Unit = { target ->
        scrollScope.launch { listState.scrollToItem(target) }
    }

    item(key = "cache.board.title") {
        Column {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Text("本次数据和报告", style = MaterialTheme.typography.titleMedium)
                if (state.dataLines.isNotEmpty()) {
                    Text(
                        "数据开头",
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { scrollTo(dataStartIndex) }
                    )
                    Text(
                        "数据末尾",
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable {
                            scrollTo(dataStartIndex + state.dataLines.lastIndex)
                        }
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
        }
    }
    item(key = "cache.basic") {
        Column {
            Text("基本信息", style = MaterialTheme.typography.titleMedium)
            Text("设备：${state.deviceId ?: "—"}")
            Text("会话：${state.sessionId ?: "—"}", style = MaterialTheme.typography.bodySmall)
            Text("已接收 ${state.summary.recordCount} 条记录 · ${state.summary.segments} 段 · ${state.summary.measurements} 组")
            Text("数据点 ${state.progressPoints} · EIS1 ${state.summary.eis1Points} · EIS2 ${state.summary.eis2Points} · CA ${state.summary.caPoints}")
            Text("首段时间：${state.summary.firstTime ?: "—"}")
            Text("末段时间：${state.summary.lastTime ?: "—"}")
            Text("摘要 ${state.summary.summaries} 条 · 最近：${state.summary.lastSummaryAt ?: "—"}")
            if (state.summary.summaries > 0) {
                Text(
                    "EIS1 ${state.summary.lastSummaryEis1 ?: "—"} · " +
                        "EIS2 ${state.summary.lastSummaryEis2 ?: "—"} · " +
                        "CA ${state.summary.lastSummaryCa ?: "—"}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
    item(key = "cache.checks.title") {
        Text("校验过程", style = MaterialTheme.typography.titleMedium)
    }
    if (state.validationChecks.isEmpty()) {
        item(key = "cache.checks.empty") {
            Text(
                if (state.readPhase == CgmReadPhase.RECEIVING) "接收中，等待 END 后校验"
                else "尚未执行校验"
            )
        }
    } else {
        // 通过只报项目名,失败才展开原因——逐项细节会把这一屏刷满
        items(state.validationChecks) { check ->
            if (check.passed) {
                Text("通过 · ${check.name}", color = MaterialTheme.colorScheme.primary)
            } else {
                Column {
                    Text("失败 · ${check.name}", color = MaterialTheme.colorScheme.error)
                    Text(check.detail, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    item(key = "cache.storage") {
        Column {
            Text("文件保存", style = MaterialTheme.typography.titleMedium)
            val saved = state.storageResult
            if (saved != null) {
                Text("新增 ${saved.addedSegments} 段 / ${saved.addedPoints} 点 / ${saved.addedSummaries} 条摘要")
                Text("文件已有，跳过 ${saved.duplicateSegments} 段 / ${saved.duplicatePoints} 点 / ${saved.duplicateSummaries} 条摘要")
                Text("文件累计 ${saved.totalPoints} 点")
                SelectionContainer { Text(saved.path, style = MaterialTheme.typography.bodySmall) }
            } else {
                Text(
                    when (state.readPhase) {
                        CgmReadPhase.WRITING -> "正在与文件比较并追加"
                        CgmReadPhase.ERROR -> "保存失败，请查看错误和校验报告"
                        else -> "本次数据尚未保存"
                    }
                )
            }
        }
    }
    item(key = "cache.data.title") {
        Text("完整数据 · ${state.dataLines.size} 条", style = MaterialTheme.typography.titleMedium)
    }
    if (state.dataLines.isEmpty()) {
        item(key = "cache.data.empty") { Text("暂无数据，点击“读缓存”开始接收") }
    } else {
        itemsIndexed(state.dataLines) { index, line ->
            SelectionContainer {
                Text(
                    "${index + 1}. $line", fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
