package com.biosensor.migratedev.decisioncore.patch

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.UUID

data class PatchCode(
    val patchId: String,
    val modelId: Int? = null,
    val lotNo: String,
    val manufacturedOn: LocalDate? = null,
    val expiresOn: LocalDate? = null,
    val maxUseMinutes: Int? = null,
    val manufacturer: String? = null,
    val traceabilityId: String? = null,
)

sealed interface PatchCodeResult {
    data class Ok(val code: PatchCode) : PatchCodeResult

    data class Rejected(val reason: String) : PatchCodeResult
}

const val PROTOCOL_VERSION = 1
const val PATCH_MAGIC_0: Int = 0x43
const val PATCH_MAGIC_1: Int = 0x47
const val PATCH_HEADER_SIZE = 8
const val PATCH_MAX_PAYLOAD = 188
const val PATCH_MAX_TOTAL = PATCH_HEADER_SIZE + PATCH_MAX_PAYLOAD

private val BASE_DATE: LocalDate = LocalDate.of(2020, 1, 1)
private val BASE_EPOCH_DAY: Long = BASE_DATE.toEpochDay()

object PatchTag {
    const val PATCH_ID = 0x01
    const val MODEL_ID = 0x02
    const val LOT_NO = 0x03
    const val MANUFACTURED_ON = 0x04
    const val EXPIRES_ON = 0x05
    const val MAX_USE_MINUTES = 0x06
    const val RESERVED_CALIBRATION_REF = 0x07
    const val MANUFACTURER = 0x08
    const val TRACEABILITY_ID = 0x09
    const val OPTIONAL_EXTENSION_START = 0x0A
    const val OPTIONAL_EXTENSION_END = 0x7F

    val required = setOf(
        PATCH_ID, LOT_NO, MANUFACTURED_ON, EXPIRES_ON, MAX_USE_MINUTES, MANUFACTURER,
    )
}

object PatchCodec {

    fun decode(bytes: ByteArray): PatchCodeResult {
        if (bytes.size < PATCH_HEADER_SIZE) {
            return PatchCodeResult.Rejected("贴片码长度不足 ${PATCH_HEADER_SIZE} 字节")
        }
        if (bytes.size > PATCH_MAX_TOTAL) {
            return PatchCodeResult.Rejected("贴片码超过 $PATCH_MAX_TOTAL 字节")
        }
        if (bytes[0].toInt() and 0xFF != PATCH_MAGIC_0 || bytes[1].toInt() and 0xFF != PATCH_MAGIC_1) {
            return PatchCodeResult.Rejected("这不是贴片码")
        }
        val version = bytes[2].toInt() and 0xFF
        if (version != PROTOCOL_VERSION) {
            return PatchCodeResult.Rejected("不支持的贴片码版本 $version，当前只认 $PROTOCOL_VERSION")
        }
        val flags = bytes[3].toInt() and 0xFF
        if (flags and 0x01 != 0) return PatchCodeResult.Rejected("签名版贴片码暂不支持")
        if (flags and 0x02 != 0) return PatchCodeResult.Rejected("加密版贴片码暂不支持")
        if (flags != 0) return PatchCodeResult.Rejected("不支持的贴片码标志位 0x${hex(flags)}")
        val keyId = readU16(bytes, 4)
        if (keyId != 0) return PatchCodeResult.Rejected("无签名贴片码的 keyId 应为 0")

        val payloadLength = readU16(bytes, 6)
        if (payloadLength > PATCH_MAX_PAYLOAD) {
            return PatchCodeResult.Rejected("贴片码载荷超过 $PATCH_MAX_PAYLOAD 字节")
        }
        if (PATCH_HEADER_SIZE + payloadLength != bytes.size) {
            return PatchCodeResult.Rejected(
                "贴片码长度不符：头声明 $payloadLength 字节，实际 ${bytes.size - PATCH_HEADER_SIZE} 字节"
            )
        }

        val values = linkedMapOf<Int, ByteArray>()
        val seenTags = mutableSetOf<Int>()
        var offset = PATCH_HEADER_SIZE
        while (offset < bytes.size) {
            if (offset + 2 > bytes.size) {
                return PatchCodeResult.Rejected("贴片码字段头不完整（偏移 $offset）")
            }
            val tag = bytes[offset].toInt() and 0xFF
            val length = bytes[offset + 1].toInt() and 0xFF
            offset += 2
            if (offset + length > bytes.size) {
                return PatchCodeResult.Rejected("字段 0x${hex(tag)} 长度越界")
            }
            val value = bytes.copyOfRange(offset, offset + length)
            offset += length
            if (!seenTags.add(tag)) {
                return PatchCodeResult.Rejected("字段 0x${hex(tag)} 重复")
            }
            when (tag) {
                PatchTag.PATCH_ID, PatchTag.MODEL_ID, PatchTag.LOT_NO, PatchTag.MANUFACTURED_ON, PatchTag.EXPIRES_ON, PatchTag.MAX_USE_MINUTES, PatchTag.MANUFACTURER, PatchTag.TRACEABILITY_ID -> values[tag] =
                    value

                PatchTag.RESERVED_CALIBRATION_REF, in PatchTag.OPTIONAL_EXTENSION_START..PatchTag.OPTIONAL_EXTENSION_END -> Unit

                else -> return PatchCodeResult.Rejected(
                    "不支持的贴片码扩展字段 0x${hex(tag)}，请升级 App"
                )
            }
        }

        val missing = PatchTag.required - values.keys
        if (missing.isNotEmpty()) {
            val tag = missing.min()
            return PatchCodeResult.Rejected("贴片码缺少必填字段 ${fieldName(tag)}")
        }

        val patchIdBytes = values.getValue(PatchTag.PATCH_ID)
        if (patchIdBytes.size != 16) {
            return PatchCodeResult.Rejected("贴片编码必须是 16 字节 UUID")
        }
        val patchId = ByteBuffer.wrap(patchIdBytes).let { UUID(it.long, it.long).toString() }

        val lotNo = decodeText(values.getValue(PatchTag.LOT_NO), "批次号")
            ?: return PatchCodeResult.Rejected("批次号不是合法 UTF-8")
        if (lotNo.toByteArray(StandardCharsets.UTF_8).size !in 1..16) {
            return PatchCodeResult.Rejected("批次号长度应为 1–16 字节")
        }

        val manufacturer = decodeText(values.getValue(PatchTag.MANUFACTURER), "厂商信息")
            ?: return PatchCodeResult.Rejected("厂商信息不是合法 UTF-8")
        if (manufacturer.toByteArray(StandardCharsets.UTF_8).size !in 1..90) {
            return PatchCodeResult.Rejected("厂商信息长度应为 1–90 字节（约 30 个汉字）")
        }

        val modelBytes = values[PatchTag.MODEL_ID]
        if (modelBytes != null && modelBytes.size != 2) {
            return PatchCodeResult.Rejected("产品型号长度应为 2 字节")
        }
        val modelId = modelBytes?.let { readU16(it, 0) }

        val manufacturedBytes = values.getValue(PatchTag.MANUFACTURED_ON)
        if (manufacturedBytes.size != 2) return PatchCodeResult.Rejected("制造日期长度应为 2 字节")
        val expiresBytes = values.getValue(PatchTag.EXPIRES_ON)
        if (expiresBytes.size != 2) return PatchCodeResult.Rejected("有效期长度应为 2 字节")
        val manufacturedOn = readDate(manufacturedBytes)
        val expiresOn = readDate(expiresBytes)
        if (manufacturedOn > expiresOn) {
            return PatchCodeResult.Rejected("制造日期晚于有效期")
        }

        val maxUseBytes = values.getValue(PatchTag.MAX_USE_MINUTES)
        if (maxUseBytes.size != 2) return PatchCodeResult.Rejected("最大使用时长长度应为 2 字节")
        val maxUseMinutes = readU16(maxUseBytes, 0)
        if (maxUseMinutes <= 0) return PatchCodeResult.Rejected("最大使用时长必须大于 0")

        val traceabilityId = values[PatchTag.TRACEABILITY_ID]?.let { bytes ->
            optionalText(bytes, "溯源编码", 24)
                ?: return PatchCodeResult.Rejected("溯源编码不是合法 UTF-8 或超过 24 字节")
        }

        return PatchCodeResult.Ok(
            PatchCode(
                patchId = patchId,
                modelId = modelId,
                lotNo = lotNo,
                manufacturedOn = manufacturedOn,
                expiresOn = expiresOn,
                maxUseMinutes = maxUseMinutes,
                manufacturer = manufacturer,
                traceabilityId = traceabilityId,
            )
        )
    }

    fun encode(code: PatchCode): ByteArray {
        val body = ByteArrayOutputStream()
        fun tlv(tag: Int, value: ByteArray) {
            require(value.size <= 0xFF) { "字段 0x${hex(tag)} 超过 255 字节" }
            body.write(tag)
            body.write(value.size)
            body.write(value)
        }

        val uuid = UUID.fromString(code.patchId)
        tlv(
            PatchTag.PATCH_ID,
            ByteBuffer.allocate(16).putLong(uuid.mostSignificantBits)
                .putLong(uuid.leastSignificantBits).array()
        )
        code.modelId?.let { tlv(PatchTag.MODEL_ID, u16(it)) }
        val lotBytes = code.lotNo.toByteArray(StandardCharsets.UTF_8)
        require(lotBytes.size in 1..16) { "批次号长度应为 1–16 字节" }
        tlv(PatchTag.LOT_NO, lotBytes)
        val manufactured = code.manufacturedOn ?: error("manufacturedOn 必填")
        val expires = code.expiresOn ?: error("expiresOn 必填")
        require(manufactured <= expires) { "制造日期晚于有效期" }
        tlv(PatchTag.MANUFACTURED_ON, u16(encodeDate(manufactured)))
        tlv(PatchTag.EXPIRES_ON, u16(encodeDate(expires)))
        val maxUse = code.maxUseMinutes ?: error("maxUseMinutes 必填")
        require(maxUse in 1..0xFFFF) { "最大使用时长应为 1–65535 分钟" }
        tlv(PatchTag.MAX_USE_MINUTES, u16(maxUse))
        val manufacturer =
            (code.manufacturer ?: error("manufacturer 必填")).toByteArray(StandardCharsets.UTF_8)
        require(manufacturer.size in 1..90) { "厂商信息长度应为 1–90 字节" }
        tlv(PatchTag.MANUFACTURER, manufacturer)
        code.traceabilityId?.takeIf { it.isNotEmpty() }?.let {
            val text = it.toByteArray(StandardCharsets.UTF_8)
            require(text.size <= 24) { "溯源编码超过 24 字节" }
            tlv(PatchTag.TRACEABILITY_ID, text)
        }

        val payload = body.toByteArray()
        require(payload.size <= PATCH_MAX_PAYLOAD) { "贴片码载荷超过 $PATCH_MAX_PAYLOAD 字节" }
        return ByteArrayOutputStream(PATCH_HEADER_SIZE + payload.size).apply {
            write(PATCH_MAGIC_0)
            write(PATCH_MAGIC_1)
            write(PROTOCOL_VERSION)
            write(0)
            write(0); write(0)
            write((payload.size ushr 8) and 0xFF)
            write(payload.size and 0xFF)
            write(payload)
        }.toByteArray()
    }

    private fun decodeText(bytes: ByteArray, label: String): String? = try {
        StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes))
            .toString()
    } catch (_: CharacterCodingException) {
        null
    }

    private fun optionalText(bytes: ByteArray?, label: String, maxBytes: Int): String? {
        if (bytes == null) return null
        val text = decodeText(bytes, label) ?: return null
        if (text.isEmpty()) return null
        return text.takeIf { it.toByteArray(StandardCharsets.UTF_8).size <= maxBytes }
    }

    private fun readU16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun readDate(bytes: ByteArray): LocalDate =
        LocalDate.ofEpochDay(BASE_EPOCH_DAY + readU16(bytes, 0))

    private fun encodeDate(date: LocalDate): Int {
        val value = date.toEpochDay() - BASE_EPOCH_DAY
        require(value in 0..0xFFFF) { "日期 $date 超出 V1 可编码范围（2020-01-01 起 65535 天）" }
        return value.toInt()
    }

    private fun u16(value: Int): ByteArray =
        byteArrayOf(((value ushr 8) and 0xFF).toByte(), (value and 0xFF).toByte())

    private fun fieldName(tag: Int): String = when (tag) {
        PatchTag.PATCH_ID -> "贴片编号"
        PatchTag.MODEL_ID -> "产品型号"
        PatchTag.LOT_NO -> "批次号"
        PatchTag.MANUFACTURED_ON -> "制造日期"
        PatchTag.EXPIRES_ON -> "有效期"
        PatchTag.MAX_USE_MINUTES -> "最大使用时长"
        PatchTag.MANUFACTURER -> "厂商信息"
        PatchTag.TRACEABILITY_ID -> "溯源编码"
        else -> "0x${hex(tag)}"
    }
}

fun decodePatchCode(text: String?, rawBytes: ByteArray?): PatchCodeResult {
    val trimmed = text?.trim().orEmpty()
    if (rawBytes != null && rawBytes.isNotEmpty()) {
        if (rawBytes[0].toInt() and 0xFF == PATCH_MAGIC_0 && rawBytes.size >= 2 && rawBytes[1].toInt() and 0xFF == PATCH_MAGIC_1) {
            return PatchCodec.decode(rawBytes)
        }
        if (trimmed.startsWith(LEGACY_TEXT_PREFIX)) return legacyRejected()
        if (trimmed.startsWith("CG", ignoreCase = false)) {
            return PatchCodec.decode(trimmed.toByteArray(StandardCharsets.ISO_8859_1))
        }
        return PatchCodeResult.Rejected("这不是贴片码")
    }
    if (trimmed.isEmpty()) return PatchCodeResult.Rejected("没有扫到内容")
    if (trimmed.startsWith(LEGACY_TEXT_PREFIX)) return legacyRejected()
    if (trimmed.startsWith("CG")) {
        return PatchCodec.decode(trimmed.toByteArray(StandardCharsets.ISO_8859_1))
    }
    return PatchCodeResult.Rejected("这不是贴片码")
}

private const val LEGACY_TEXT_PREFIX = "CGPATCH/"

private fun legacyRejected() = PatchCodeResult.Rejected(
    "旧版文本贴片码，不是当前 V1 二进制协议，请换新码"
)

private fun hex(value: Int): String = "%02X".format(value)
