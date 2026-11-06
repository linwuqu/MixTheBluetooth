package com.biosensor.migratedev.ui.cgm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun CgmCommandBar(
    onRead: () -> Unit,
    onForceStopRead: () -> Unit,
    onUpload: () -> Unit,
    onSyncTime: () -> Unit,
    onDelete: () -> Unit,
    readEnabled: Boolean = true,
    uploadEnabled: Boolean = true,
    syncTimeEnabled: Boolean = true,
    deleteEnabled: Boolean = true,
) {
    val hapticFeedback = LocalHapticFeedback.current
    var suppressClickAfterForceStop by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    if (suppressClickAfterForceStop) suppressClickAfterForceStop = false
                    else onRead()
                },
                enabled = readEnabled,
                modifier = Modifier.weight(1f).pointerInput(onForceStopRead, readEnabled) {
                    awaitEachGesture {
                        if (!readEnabled) return@awaitEachGesture
                        awaitFirstDown(requireUnconsumed = false)
                        val released = withTimeoutOrNull(FORCE_STOP_HOLD_MILLIS) {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.none { it.pressed }) break
                            }
                            true
                        }
                        if (released == null) {
                            suppressClickAfterForceStop = true
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                            onForceStopRead()
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { it.consume() }
                                if (event.changes.none { it.pressed }) break
                            }
                        }
                    }
                }
            ) { Text("读缓存") }
            Button(
                onClick = onUpload,
                enabled = uploadEnabled,
                modifier = Modifier.weight(1f)
            ) { Text("上传分析") }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onSyncTime,
                enabled = syncTimeEnabled,
                modifier = Modifier.weight(1f)
            ) { Text("对时") }
            OutlinedButton(
                onClick = onDelete,
                enabled = deleteEnabled,
                modifier = Modifier.weight(1f)
            ) { Text("删除") }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun CgmCommandBarPreview() {
    CgmCommandBar(
        onRead = {}, onForceStopRead = {}, onUpload = {}, onSyncTime = {}, onDelete = {}
    )
}

private const val FORCE_STOP_HOLD_MILLIS = 3_000L
