package com.biosensor.migratedev.decisioncore.cgm

/**
 * 明文行解析的唯一入口。
 *
 * 新旧固件共用一套正则：
 * - `EIS:` 旧单通道；`EIS1:` / `EIS2:` 新双通道；
 * - `LOG:round,type,pointCount,measuredAt`，type 1=EIS1、4=EIS2、2=CA；
 * - `summarize:<time> <...>` 固件原文；
 * - `<uuid>:<time> <...>` App 写的每贴片归档文件。
 *
 * 数值一律保留原字符串：`42949672.95`、`-21474836.48`、`--` 都可能出现，
 * 转 Double 会丢精度或抛异常；是否合理由后端判断。
 */
object CgmRecordParser {

    val EIS_PATTERN = Regex("""EIS(?:(\d+))?:(\d+),(\d+),([^,]+),([^,]+),([^,]+),([^,]+)""")
    val CA_PATTERN = Regex("""CA:(\d+),([^,]+)""")
    val LOG_PATTERN = Regex("""LOG:(\d+),(\d+),(\d+),(.*)""")
    val SUMMARY_PATTERN = Regex(
        """^(summarize|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}):""" +
            """(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2})\s+(.+)$"""
    )
    private val SUMMARY_PREFIX = Regex(
        """^(?:summarize|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}):"""
    )

    fun parse(line: String): CgmRecord? = when (line) {
        "Start Playback" -> CgmRecord.Marker(MarkerKind.START, line)
        "Playback all done" -> CgmRecord.Marker(MarkerKind.END, line)
        else -> {
            val eis = EIS_PATTERN.matchEntire(line)
            if (eis != null) {
                val prefixChannel = eis.groupValues[1].toIntOrNull()
                CgmRecord.Eis(
                    seq = eis.groupValues[2].toIntOrNull() ?: return null,
                    ts = eis.groupValues[3].toIntOrNull() ?: return null,
                    v1 = eis.groupValues[4], v2 = eis.groupValues[5],
                    v3 = eis.groupValues[6], v4 = eis.groupValues[7],
                    text = line,
                    // EIS: 旧单通道固定 1；EIS1: / EIS2: 按前缀编号
                    channel = prefixChannel ?: 1,
                )
            } else {
                val ca = CA_PATTERN.matchEntire(line)
                if (ca != null) {
                    val seq = ca.groupValues[1].toIntOrNull() ?: return null
                    CgmRecord.Ca(seq = seq, value = ca.groupValues[2], text = line)
                } else when {
                    line.startsWith("LOG:") -> CgmRecord.Log(line)
                    // 前缀对就算摘要行；字段解析失败留给校验器报具体原因
                    SUMMARY_PREFIX.containsMatchIn(line) -> CgmRecord.Summarize(line)
                    else -> null            // 未知行(RI 等)→ 丢弃,不产生记录
                }
            }
        }
    }
}

/** `LOG:round,type,pointCount,measuredAt` 的结构化视图；解析失败返回 null。 */
data class LogFields(
    val round: Int,
    val type: Int,
    val pointCount: Int,
    val measuredAt: String,
) {
    companion object {
        fun parse(text: String): LogFields? {
            val match = CgmRecordParser.LOG_PATTERN.matchEntire(text) ?: return null
            return LogFields(
                round = match.groupValues[1].toIntOrNull() ?: return null,
                type = match.groupValues[2].toIntOrNull() ?: return null,
                pointCount = match.groupValues[3].toIntOrNull() ?: return null,
                measuredAt = match.groupValues[4],
            )
        }
    }
}

/**
 * 摘要行：`summarize:` 或 `<uuid>:` + 时间 + 2/3 个值。
 *
 * 旧固件 2 个值（EIS、CA）；新固件 3 个值（EIS1、EIS2、CA）。
 * `patchId` 只有归档文件的 `<uuid>:` 前缀才有，设备文件永远是 null。
 */
data class SummaryFields(
    val patchId: String?,
    val measuredAt: String,
    val values: List<String>,
) {
    val eis1: String? get() = values.getOrNull(0)
    val eis2: String? get() = if (values.size >= 3) values[1] else null
    val ca: String? get() = if (values.size >= 3) values[2] else values.getOrNull(1)

    /** 旧格式：2 个值，没有 EIS2。 */
    val legacy: Boolean get() = values.size < 3

    companion object {
        fun parse(text: String): SummaryFields? {
            val match = CgmRecordParser.SUMMARY_PATTERN.matchEntire(text) ?: return null
            val values = match.groupValues[3].trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (values.size < 2) return null
            val prefix = match.groupValues[1]
            return SummaryFields(
                patchId = prefix.takeIf { !it.equals("summarize", ignoreCase = true) }?.lowercase(),
                measuredAt = match.groupValues[2],
                values = values,
            )
        }
    }
}
