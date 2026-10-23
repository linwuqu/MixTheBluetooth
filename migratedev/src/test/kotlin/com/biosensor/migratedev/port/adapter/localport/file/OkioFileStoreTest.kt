package com.biosensor.migratedev.port.adapter.localport.file

import com.biosensor.migratedev.port.adapter.localport.FileDeleteResult
import com.biosensor.migratedev.port.adapter.localport.FileSpace
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.fakefilesystem.FakeFileSystem
import okio.use
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class OkioFileStoreTest {
    private lateinit var fileSystem: FakeFileSystem
    private lateinit var store: OkioFileStore

    @Before
    fun setUp() {
        fileSystem = FakeFileSystem()
        store = OkioFileStore(
            fileSystem = fileSystem,
            roots = mapOf(
                FileSpace.LOGS to "/app/logs".toPath(),
                FileSpace.RECEIVED to "/app/received".toPath(),
                FileSpace.OUTGOING to "/app/outgoing".toPath(),
                FileSpace.CACHE to "/app/cache".toPath()
            )
        )
    }

    @After
    fun tearDown() {
        fileSystem.checkNoOpenFiles()
        fileSystem.close()
    }

    @Test
    fun `write read list and delete stay inside selected file space`() {
        store.write(FileSpace.LOGS, "workflow/connection.log")
            .buffer()
            .use { it.writeUtf8("connected") }

        val text = store.read(
            FileSpace.LOGS,
            "workflow/connection.log"
        ).buffer().use { it.readUtf8() }

        assertEquals("connected", text)
        assertEquals(
            listOf("workflow/connection.log"),
            store.list(FileSpace.LOGS, "workflow")
                .map { it.relativePath }
        )
        assertEquals(
            FileDeleteResult.Done,
            store.delete(
                FileSpace.LOGS,
                "workflow/connection.log"
            )
        )
        assertEquals(
            FileDeleteResult.None,
            store.delete(
                FileSpace.LOGS,
                "workflow/connection.log"
            )
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `relative path cannot escape its file space`() {
        store.write(FileSpace.LOGS, "../outgoing/secret.bin")
    }

    @Test
    fun `legacy files are copied to the new root without overwriting existing ones`() {
        val legacy = "/data/received".toPath()
        val external = "/sdcard/Android/data/pkg/files/received".toPath()
        write(legacy.resolve("cgm/patches/old.txt"), "old")
        write(legacy.resolve("cgm/device.txt"), "device")
        write(external.resolve("cgm/patches/old.txt"), "new")

        val copied = migrateLegacyTree(fileSystem, legacy, external)

        assertEquals(1, copied)
        assertEquals("new", read(external.resolve("cgm/patches/old.txt")))
        assertEquals("device", read(external.resolve("cgm/device.txt")))
    }

    @Test
    fun `migrating a missing legacy directory does nothing`() {
        assertEquals(
            0,
            migrateLegacyTree(
                fileSystem,
                "/missing".toPath(),
                "/sdcard/Android/data/pkg/files/received".toPath(),
            )
        )
    }

    private fun write(path: Path, text: String) {
        path.parent?.let(fileSystem::createDirectories)
        fileSystem.sink(path).buffer().use { it.writeUtf8(text) }
    }

    private fun read(path: Path): String =
        fileSystem.source(path).buffer().use { it.readUtf8() }
}
