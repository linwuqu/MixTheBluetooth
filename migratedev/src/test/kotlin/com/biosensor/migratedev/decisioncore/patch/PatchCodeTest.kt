package com.biosensor.migratedev.decisioncore.patch

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 贴片码 V1（二进制 TLV）：编解码往返、边界与拒绝原因。 */
class PatchCodeTest {

    private val uuid = "550e8400-e29b-41d4-a716-446655440000"

    private fun sample(
        manufacturer: String = "DEMO-VENDOR",
        traceability: String? = "TRACE-001",
    ) = PatchCode(
        patchId = uuid,
        modelId = 1,
        lotNo = "DEMO-260701",
        manufacturedOn = LocalDate.parse("2026-07-01"),
        expiresOn = LocalDate.parse("2027-07-01"),
        maxUseMinutes = 120,
        manufacturer = manufacturer,
        traceabilityId = traceability,
    )

    private fun ok(bytes: ByteArray): PatchCode =
        (PatchCodec.decode(bytes) as PatchCodeResult.Ok).code

    private fun rejected(bytes: ByteArray): String =
        (PatchCodec.decode(bytes) as PatchCodeResult.Rejected).reason

    @Test
    fun `encode decode round trips every V1 field`() {
        val code = ok(PatchCodec.encode(sample()))

        assertEquals(uuid, code.patchId)
        assertEquals(1, code.modelId)
        assertEquals("DEMO-260701", code.lotNo)
        assertEquals(LocalDate.parse("2026-07-01"), code.manufacturedOn)
        assertEquals(LocalDate.parse("2027-07-01"), code.expiresOn)
        assertEquals(120, code.maxUseMinutes)
        assertEquals("DEMO-VENDOR", code.manufacturer)
        assertEquals("TRACE-001", code.traceabilityId)
    }

    @Test
    fun `bytes start with CG magic and declared length`() {
        val bytes = PatchCodec.encode(sample())

        assertEquals('C'.code, bytes[0].toInt())
        assertEquals('G'.code, bytes[1].toInt())
        assertEquals(PROTOCOL_VERSION, bytes[2].toInt())
        assertEquals(0, bytes[3].toInt())
        val payloadLength = ((bytes[6].toInt() and 0xFF) shl 8) or (bytes[7].toInt() and 0xFF)
        assertEquals(bytes.size, PATCH_HEADER_SIZE + payloadLength)
    }

    @Test
    fun `manufacturer accepts 30 Chinese characters`() {
        val vendor = "测".repeat(30)

        val code = ok(PatchCodec.encode(sample(manufacturer = vendor)))

        assertEquals(vendor, code.manufacturer)
        assertEquals(90, vendor.toByteArray(Charsets.UTF_8).size)
    }

    @Test
    fun `manufacturer over 90 bytes is rejected by encoder`() {
        val failure = runCatching {
            PatchCodec.encode(sample(manufacturer = "测".repeat(31)))
        }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun `reserved calibration tag is skipped without failing the code`() {
        val decoded = ok(encodedWith(tlv(0x07, "DEMO-CAL".toByteArray())))

        assertEquals(uuid, decoded.patchId)
    }

    @Test
    fun `optional extension tags are skipped without failing the code`() {
        val decoded = ok(encodedWith(tlv(0x20, "hello".toByteArray())))

        assertEquals(uuid, decoded.patchId)
    }

    @Test
    fun `duplicate skipped tag is still rejected`() {
        val field = tlv(0x07, byteArrayOf(1))

        val reason = rejected(encodedWith(field, field))

        assertTrue(reason, reason.contains("重复"))
    }

    @Test
    fun `critical unknown extension asks for app upgrade`() {
        val reason = rejected(encodedWith(tlv(0x80, byteArrayOf(0))))

        assertTrue(reason, reason.contains("升级 App"))
    }

    @Test
    fun `legacy text code is rejected as not the current V1`() {
        val reason = (decodePatchCode(
            "CGPATCH/1|patchId=550e8400", null
        ) as PatchCodeResult.Rejected).reason

        assertTrue(reason, reason.contains("旧版文本贴片码"))
    }

    @Test
    fun `other barcodes are rejected as not a patch code`() {
        assertEquals(
            "这不是贴片码",
            (decodePatchCode("https://example.com", null) as PatchCodeResult.Rejected).reason
        )
    }

    @Test
    fun `blank input is rejected`() {
        assertEquals(
            "没有扫到内容",
            (decodePatchCode(null, null) as PatchCodeResult.Rejected).reason
        )
        assertEquals(
            "没有扫到内容",
            (decodePatchCode("   ", byteArrayOf()) as PatchCodeResult.Rejected).reason
        )
    }

    @Test
    fun `raw bytes win when both text and bytes are present`() {
        val bytes = PatchCodec.encode(sample())

        val result = decodePatchCode("garbage", bytes) as PatchCodeResult.Ok

        assertEquals(uuid, result.code.patchId)
    }

    @Test
    fun `encoded binary as lossless text is decoded via ISO 8859-1`() {
        val bytes = PatchCodec.encode(sample())

        val result = decodePatchCode(
            String(bytes, Charsets.ISO_8859_1), null
        ) as PatchCodeResult.Ok

        assertEquals(uuid, result.code.patchId)
    }

    @Test
    fun `short header is rejected`() {
        assertTrue(rejected(byteArrayOf(0x43, 0x47, 1)).contains("长度不足"))
    }

    @Test
    fun `wrong magic is rejected`() {
        val bytes = PatchCodec.encode(sample()).copyOf()
        bytes[0] = 'X'.code.toByte()

        assertEquals("这不是贴片码", rejected(bytes))
    }

    @Test
    fun `unknown version names the version`() {
        val bytes = PatchCodec.encode(sample()).copyOf()
        bytes[2] = 9

        val reason = rejected(bytes)
        assertTrue(reason, reason.contains("9"))
    }

    @Test
    fun `payload length mismatch is rejected`() {
        val bytes = PatchCodec.encode(sample()).copyOf()
        bytes[7] = ((bytes[7].toInt() and 0xFF) + 1).toByte()

        assertTrue(rejected(bytes).contains("长度不符"))
    }

    @Test
    fun `missing required field names the field`() {
        // 只保留 PATCH_ID 的载荷：手工拼一个最短码
        val id = java.util.UUID.fromString(uuid)
        val buffer = java.nio.ByteBuffer.allocate(16).putLong(id.mostSignificantBits)
            .putLong(id.leastSignificantBits).array()
        val body = byteArrayOf(0x01, 16) + buffer

        val reason = rejected(header(body.size) + body)

        assertTrue(reason, reason.contains("缺少必填字段"))
    }

    @Test
    fun `duplicate tag is rejected`() {
        val body = byteArrayOf(0x01, 0x00, 0x01, 0x00)

        assertTrue(rejected(header(body.size) + body).contains("重复"))
    }

    @Test
    fun `manufacture date after expiry is rejected`() {
        val code = sample().copy(
            manufacturedOn = LocalDate.parse("2027-08-01"),
            expiresOn = LocalDate.parse("2027-07-01"),
        )

        val failure = runCatching { PatchCodec.encode(code) }.exceptionOrNull()

        assertTrue(failure is IllegalArgumentException)
    }

    @Test
    fun `optional fields absent stay null`() {
        val code = sample(traceability = null).copy(modelId = null)

        val decoded = ok(PatchCodec.encode(code))

        assertNull(decoded.modelId)
        assertNull(decoded.traceabilityId)
    }

    /** 在合法样例的载荷末尾追加字段，重组头部的长度。 */
    private fun encodedWith(vararg fields: ByteArray): ByteArray {
        val original = PatchCodec.encode(sample())
        val payload = fields.fold(
            original.copyOfRange(PATCH_HEADER_SIZE, original.size)
        ) { acc, field -> acc + field }
        return header(payload.size) + payload
    }

    private fun tlv(tag: Int, value: ByteArray): ByteArray =
        byteArrayOf(tag.toByte(), value.size.toByte()) + value

    private fun header(payloadLength: Int): ByteArray = byteArrayOf(
        0x43, 0x47, 1, 0, 0, 0,
        ((payloadLength shr 8) and 0xFF).toByte(),
        (payloadLength and 0xFF).toByte(),
    )
}
