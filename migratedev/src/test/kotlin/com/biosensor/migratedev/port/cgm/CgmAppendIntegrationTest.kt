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
    fun `pipeline output appends to a real file and repeated read leaves it unchanged`() = runBlocking {
        val pipeline = SequentialCgmParsePipeline()
        val received = mutableListOf<CgmRecord>()
        playback(group("2026-07-21 12:10:45"))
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

        val newGroup = group("2026-10-09 12:00:00")
        val newGroups = (CgmGroups.parse(newGroup) as GroupParseResult.Ok).groups
        val appended = port.execute(
            CgmReadEffect.WriteFile(session.copy(id = "s3"), newGroups)
        ).toList().single() as CgmReadEvent.FileWritten
        assertEquals(97, appended.result!!.addedPoints)
        assertEquals(first.result!!.totalPoints + 97, appended.result!!.totalPoints)
        assertEquals(
            original + newGroup.joinToString("\n", postfix = "\n") { it.text },
            target.readText()
        )
    }

    private fun playback(group: List<CgmRecord>): List<String> =
        listOf("Start Playback") + group.map { it.text } + "Playback all done"

    private fun group(time: String): List<CgmRecord> = buildList {
        add(CgmRecord.Log(1, 1, 95, time, "LOG:1,1,95,$time"))
        for (i in 1..95) {
            add(CgmRecord.Eis(
                i, 60 + (i - 1) * 10, "a", "b", "c", "d",
                "EIS1:$i,${60 + (i - 1) * 10},a,b,c,d"
            ))
        }
        add(CgmRecord.Log(2, 4, 1, time, "LOG:2,4,1,$time"))
        add(CgmRecord.Eis(1, 60, "e", "f", "g", "h", "EIS2:1,60,e,f,g,h", channel = 2))
        add(CgmRecord.Log(3, 2, 1, time, "LOG:3,2,1,$time"))
        add(CgmRecord.Ca(1, "10", "CA:1,10"))
        add(CgmRecord.Summarize(
            patchId, time, listOf("1.0", "2.0", "3.0"),
            "$patchId:$time 1.0 2.0 3.0"
        ))
    }
}
