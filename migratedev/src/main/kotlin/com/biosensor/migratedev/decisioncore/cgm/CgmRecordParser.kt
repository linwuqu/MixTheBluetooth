package com.biosensor.migratedev.decisioncore.cgm

object CgmRecordParser {

    private val EIS_PATTERN = Regex("""EIS([12]):(\d+),(\d+),([^,]+),([^,]+),([^,]+),([^,]+)""")
    private val EIS_PREFIX = Regex("""^EIS\d*:""")
    private val CA_PATTERN = Regex("""CA:(\d+),([^,]+)""")
    private val LOG_PATTERN = Regex("""LOG:(\d+),(\d+),(\d+),(.*)""")
    private val SUMMARY_PATTERN = Regex(
        """^(summarize|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}):""" +
            """(\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2})\s+(.+)$"""
    )
    private val SUMMARY_PREFIX = Regex(
        """^(?:summarize|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}):"""
    )

    fun parse(line: String): CgmRecord? = when (line) {
        "Start Playback" -> CgmRecord.Marker(MarkerKind.START, line)
        "Playback all done" -> CgmRecord.Marker(MarkerKind.END, line)
        else -> when {
            line.startsWith("LOG:") -> parseLog(line) ?: CgmRecord.Invalid(line)
            SUMMARY_PREFIX.containsMatchIn(line) -> parseSummary(line) ?: CgmRecord.Invalid(line)
            EIS_PREFIX.containsMatchIn(line) || line.startsWith("CA:") ->
                parsePoint(line) ?: CgmRecord.Invalid(line)
            else -> null
        }
    }

    private fun parsePoint(line: String): CgmRecord? {
        val eis = EIS_PATTERN.matchEntire(line)
        if (eis != null) {
            return CgmRecord.Eis(
                seq = eis.groupValues[2].toIntOrNull() ?: return null,
                ts = eis.groupValues[3].toIntOrNull() ?: return null,
                v1 = eis.groupValues[4],
                v2 = eis.groupValues[5],
                v3 = eis.groupValues[6],
                v4 = eis.groupValues[7],
                text = line,
                channel = eis.groupValues[1].toIntOrNull() ?: return null,
            )
        }
        val ca = CA_PATTERN.matchEntire(line) ?: return null
        return CgmRecord.Ca(
            seq = ca.groupValues[1].toIntOrNull() ?: return null,
            value = ca.groupValues[2],
            text = line,
        )
    }

    private fun parseLog(line: String): CgmRecord.Log? {
        val match = LOG_PATTERN.matchEntire(line) ?: return null
        return CgmRecord.Log(
            round = match.groupValues[1].toIntOrNull() ?: return null,
            type = match.groupValues[2].toIntOrNull() ?: return null,
            pointCount = match.groupValues[3].toIntOrNull() ?: return null,
            measuredAt = match.groupValues[4],
            text = line,
        )
    }

    private fun parseSummary(line: String): CgmRecord.Summarize? {
        val match = SUMMARY_PATTERN.matchEntire(line) ?: return null
        val prefix = match.groupValues[1]
        return CgmRecord.Summarize(
            patchId = prefix.takeUnless { it.equals("summarize", ignoreCase = true) }?.lowercase(),
            measuredAt = match.groupValues[2],
            values = match.groupValues[3].trim().split(Regex("\\s+")).filter { it.isNotEmpty() },
            text = line,
        )
    }
}
