package com.biosensor.migratedev.port.cgm

import com.biosensor.migratedev.decisioncore.cgm.*
import com.biosensor.migratedev.orchestrator.cgm.SequentialCgmParsePipeline
import com.biosensor.migratedev.port.adapter.bluetoothport.*
import com.biosensor.migratedev.port.adapter.localport.FileSpace
import com.biosensor.migratedev.port.adapter.localport.file.OkioFileStore
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CgmAppendIntegrationTest {
    @get:Rule val temporary = TemporaryFolder()

    private val patchId = "550e8400-e29b-41d4-a716-446655440000"

    @Test
    fun `real sample appends to a real file and repeated read leaves it unchanged`() = runBlocking {
        val sample = File("../docs/02-支持信息/数据样例/2026-07-15CGM_Cache_data.txt")
        val pipeline = SequentialCgmParsePipeline()
        val received = mutableListOf<CgmRecord>()
        upgradedFirstPush(sample.readLines())
            .joinToString("\n", postfix = "\n")
            .toByteArray(Charsets.ISO_8859_1)
            .toList().chunked(100)
            .forEach { received += pipeline.parse(it.toByteArray()) }
        val validated = CacheValidators.validate(received)
        assertTrue(validated.reason, validated.complete)
        val files = OkioFileStore(FileSystem.SYSTEM, FileSpace.entries.associateWith {
            temporary.root.resolve(it.name).absolutePath.toPath()
        })
        val bluetooth = object : BluetoothPort {
            override fun execute(effect: BluetoothEffect): Flow<BluetoothEvent> = flowOf()
            override fun scanDevices(): Flow<BluetoothDeviceInfo> = flowOf()
        }
        val port = CgmPortAdapter(bluetooth, files)
        val session = CgmSession("s1", "AA:01", userId = "user-1")
        val first = port.execute(
            CgmReadEffect.WriteFile(session, validated.groups)
        ).toList().single() as CgmReadEvent.FileWritten
        val target = temporary.root.resolve("RECEIVED/${first.path}")
        val original = target.readText()
        assertFalse(original.contains("Start Playback"))
        assertFalse(original.contains("Playback all done"))
        assertEquals(validated.records.joinToString("\n", postfix = "\n") { it.text }, original)
        val repeated = port.execute(
            CgmReadEffect.WriteFile(session.copy(id = "s2"), validated.groups)
        ).toList().single() as CgmReadEvent.FileWritten
        assertEquals(0, repeated.result!!.addedPoints)
        assertEquals(first.result!!.addedPoints, repeated.result!!.duplicatePoints)
        assertEquals(original, target.readText())
        val newSegment = listOf(
            CgmRecord.Log(999, 1, 95, "2026-10-09 12:00:00", "LOG:999,1,95,2026-10-09 12:00:00")) +
            validated.records.drop(1).take(95) +
            listOf(
                CgmRecord.Log(1000, 2, 1, "2026-10-09 12:00:00", "LOG:1000,2,1,2026-10-09 12:00:00"),
                CgmRecord.Ca(1, "1.0", "CA:1,1.0"),
            ) +
            CgmRecord.Summarize(
                patchId, "2026-10-09 12:00:00", listOf("1.0", "2.0"),
                "$patchId:2026-10-09 12:00:00 1.0 2.0")
        val newGroups = (CgmGroups.parse(newSegment) as GroupParseResult.Ok).groups
        val appended = port.execute(
            CgmReadEffect.WriteFile(session.copy(id = "s3"), newGroups)
        ).toList().single() as CgmReadEvent.FileWritten
        assertEquals(96, appended.result!!.addedPoints)
        assertEquals(first.result!!.totalPoints + 96, appended.result!!.totalPoints)
        assertEquals(original + newSegment.joinToString("\n", postfix = "\n") { it.text }, target.readText())
    }

    /** 样本是旧固件原文：摘要换成 UUID 前缀，尾部缺摘要的组补一条（校验规则要求每组一条）。 */
    private fun upgradedFirstPush(lines: List<String>): List<String> {
        val output = mutableListOf<String>()
        var currentType1Time: String? = null
        var summarySinceType1 = true
        for (line in lines) {
            val log = CgmRecordParser.parse(line) as? CgmRecord.Log
            if (log != null && log.type == 1) {
                if (currentType1Time != null && !summarySinceType1) {
                    output += "$patchId:$currentType1Time 0 0"
                }
                currentType1Time = log.measuredAt
                summarySinceType1 = false
                output += line
                continue
            }
            if (line.startsWith("summarize:")) {
                output += line.replaceFirst("summarize:", "$patchId:")
                summarySinceType1 = true
                continue
            }
            if (line == "Playback all done") {
                if (currentType1Time != null && !summarySinceType1) {
                    output += "$patchId:$currentType1Time 0 0"
                }
                output += line
                break
            }
            output += line
        }
        return output
    }
}
