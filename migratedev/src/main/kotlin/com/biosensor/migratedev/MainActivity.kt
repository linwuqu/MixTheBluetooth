package com.biosensor.migratedev

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.biosensor.migratedev.port.adapter.localport.file.CgmDocumentStore
import com.biosensor.migratedev.ui.AppMain
import com.biosensor.migratedev.ui.design.token.MigrateDevTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val appGraph get() = (application as MigrateDevApplication).appGraph
    private var archiveReady by mutableStateOf(false)
    private var checkingArchive by mutableStateOf(false)
    private var archiveMessage by mutableStateOf("请选择手机内部存储的 Documents 目录。重装后请重新选择同一个目录。")
    private val openDocuments = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) prepareArchive { appGraph.cgmDocuments.select(uri) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (appGraph.cgmDocuments.hasAccess()) prepareArchive()
        setContent {
            MigrateDevTheme {
                if (archiveReady) {
                    AppMain(appGraph)
                } else {
                    AlertDialog(
                        onDismissRequest = {},
                        title = { Text("测量文件归档") },
                        text = { Text(if (checkingArchive) "正在核对并保留旧测量文件…" else archiveMessage) },
                        confirmButton = {
                            TextButton(
                                enabled = !checkingArchive,
                                onClick = {
                                    val initial = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                        CgmDocumentStore.initialUri()
                                    } else null
                                    openDocuments.launch(initial)
                                }
                            ) { Text("选择 Documents") }
                        },
                        dismissButton = {
                            if (appGraph.cgmDocuments.hasAccess() && !checkingArchive) {
                                TextButton(onClick = { prepareArchive() }) { Text("重试") }
                            }
                        }
                    )
                }
            }
        }
    }

    private fun prepareArchive(select: () -> Unit = {}) {
        checkingArchive = true
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    select()
                    appGraph.cgmDocuments.preserveLegacyFiles()
                }
                archiveReady = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                archiveMessage = failure.message ?: "测量文件归档失败，请重试"
            } finally {
                checkingArchive = false
            }
        }
    }
}
