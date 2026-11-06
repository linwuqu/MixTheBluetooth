package com.biosensor.migratedev.translation.cgm

import com.biosensor.migratedev.decisioncore.patch.PatchUseSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 07 §9 命令可用性矩阵：纯函数逐格验证，界面与翻译层共用同一判据。 */
class CgmCommandAvailabilityTest {

    private fun patch(
        synced: Boolean = true,
        expired: Boolean = false,
        overLimit: Boolean = false,
        active: Boolean = true,
    ) = PatchUseSnapshot(
        patchId = "patch-1",
        active = active,
        firstSyncAtMillis = if (synced) 1_000L else null,
        lastDataPointAtMillis = null,
        expired = expired,
        overLimit = overLimit,
    )

    @Test
    fun `no patch leaves only the scanner path`() {
        val availability = cgmCommandAvailability(null, online = true)

        assertFalse(availability.read)
        assertFalse(availability.upload)
        assertFalse(availability.syncTime)
        assertFalse(availability.delete)
        assertFalse(availability.replacePatch)
        assertEquals("请先扫描贴片", availability.reason)
    }

    @Test
    fun `an unsynced patch opens time sync and replacement only`() {
        val availability = cgmCommandAvailability(patch(synced = false), online = true)

        assertFalse(availability.read)
        assertFalse(availability.upload)
        assertTrue(availability.syncTime)
        assertFalse(availability.delete)
        assertTrue(availability.replacePatch)
        assertEquals("首次对时后才能读缓存、上传或删除", availability.reason)
    }

    @Test
    fun `an unsynced and expired patch can only be replaced`() {
        val availability = cgmCommandAvailability(
            patch(synced = false, expired = true), online = true)

        assertFalse(availability.syncTime)
        assertTrue(availability.replacePatch)
        assertEquals("贴片已过期，只能更换新贴片", availability.reason)
    }

    @Test
    fun `an unsynced patch offline cannot sync`() {
        val availability = cgmCommandAvailability(patch(synced = false), online = false)

        assertFalse(availability.syncTime)
        assertTrue(availability.replacePatch)
    }

    @Test
    fun `an active patch opens every command`() {
        val availability = cgmCommandAvailability(patch(), online = true)

        assertTrue(availability.read)
        assertTrue(availability.upload)
        assertTrue(availability.syncTime)
        assertTrue(availability.delete)
        assertTrue(availability.replacePatch)
        assertNull(availability.reason)
    }

    @Test
    fun `expired or over limit closes time sync but keeps data commands`() {
        for (snapshot in listOf(patch(expired = true), patch(overLimit = true))) {
            val availability = cgmCommandAvailability(snapshot, online = true)

            assertTrue(availability.read)
            assertTrue(availability.upload)
            assertFalse(availability.syncTime)
            assertTrue(availability.delete)
            assertTrue(availability.replacePatch)
            assertEquals("贴片已到期或超过使用时长，不能再对时", availability.reason)
        }
    }

    @Test
    fun `offline keeps local upload but closes device commands`() {
        val availability = cgmCommandAvailability(patch(), online = false)

        assertFalse(availability.read)
        assertTrue(availability.upload)
        assertFalse(availability.syncTime)
        assertFalse(availability.delete)
        assertTrue(availability.replacePatch)
        assertEquals("蓝牙已掉线，请点状态文字重连", availability.reason)
    }

    @Test
    fun `any running command disables the whole bar including replacement`() {
        val cases = listOf(
            Triple(true, false, false),
            Triple(false, true, false),
            Triple(false, false, true),
        )
        for ((reading, uploading, shorting) in cases) {
            val availability = cgmCommandAvailability(
                patch(), online = true,
                readRunning = reading, uploadRunning = uploading, shortRunning = shorting,
            )
            assertFalse(availability.read)
            assertFalse(availability.upload)
            assertFalse(availability.syncTime)
            assertFalse(availability.delete)
            assertFalse(availability.replacePatch)
            assertEquals("正在执行命令，请等待完成", availability.reason)
        }
    }
}
