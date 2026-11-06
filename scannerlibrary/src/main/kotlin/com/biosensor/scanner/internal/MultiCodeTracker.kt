package com.biosensor.scanner.internal

import com.biosensor.scanner.api.ScanResult

internal class MultiCodeTracker(
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {

    data class Box(val key: ResultKey, val result: ScanResult)

    data class Outcome(val boxes: List<Box>, val autoConfirmed: ScanResult?)

    private val streak = LinkedHashMap<ResultKey, Int>()
    private val misses = HashMap<ResultKey, Int>()
    private val latest = LinkedHashMap<ResultKey, ScanResult>()
    private val shown = LinkedHashSet<ResultKey>()

    private var needsTap = false
    private var blankFrames = 0
    private var loneKey: ResultKey? = null
    private var loneFrames = 0
    private var lastAutoKey: ResultKey? = null
    private var lastAutoAt = Long.MIN_VALUE

    @Synchronized
    fun accept(
        frame: List<ScanResult>,
        confirmationFrames: Int,
        duplicateCooldownMillis: Long,
    ): Outcome {
        val present = LinkedHashMap<ResultKey, ScanResult>()
        for (result in frame) present.putIfAbsent(ResultKey.from(result), result)

        for ((key, result) in present) {
            streak[key] = (streak[key] ?: 0) + 1
            misses.remove(key)
            latest[key] = result
        }
        for (key in streak.keys.toList()) {
            if (key in present) continue
            val missed = (misses[key] ?: 0) + 1
            misses[key] = missed
            if (missed >= MISSES_TO_DROP) forget(key)
        }

        for ((key, count) in streak) {
            if (count >= confirmationFrames) shown.add(key)
        }

        if (shown.size >= 2) needsTap = true
        blankFrames = if (present.isEmpty()) blankFrames + 1 else 0
        if (needsTap && blankFrames >= BLANK_FRAMES_TO_REARM) needsTap = false

        val lone = if (needsTap) null else shown.singleOrNull()
        if (lone != null && lone == loneKey) {
            loneFrames += 1
        } else {
            loneKey = lone
            loneFrames = if (lone != null) 1 else 0
        }

        val boxes = shown.mapNotNull { key -> latest[key]?.let { Box(key, it) } }
        return Outcome(boxes, autoConfirm(lone, confirmationFrames, duplicateCooldownMillis))
    }

    @Synchronized
    fun select(key: ResultKey): ScanResult? = if (key in shown) latest[key] else null

    @Synchronized
    fun reset() {
        streak.clear()
        misses.clear()
        latest.clear()
        shown.clear()
        needsTap = false
        blankFrames = 0
        loneKey = null
        loneFrames = 0
        lastAutoKey = null
        lastAutoAt = Long.MIN_VALUE
    }

    private fun autoConfirm(
        lone: ResultKey?,
        confirmationFrames: Int,
        duplicateCooldownMillis: Long,
    ): ScanResult? {
        if (lone == null || loneFrames < confirmationFrames * AUTO_CONFIRM_FRAME_FACTOR) return null
        val result = latest[lone] ?: return null
        val now = nowMillis()
        if (lone == lastAutoKey && elapsed(now, lastAutoAt) < duplicateCooldownMillis) return null
        lastAutoKey = lone
        lastAutoAt = now
        return result
    }

    private fun forget(key: ResultKey) {
        streak.remove(key)
        misses.remove(key)
        latest.remove(key)
        shown.remove(key)
        if (loneKey == key) {
            loneKey = null
            loneFrames = 0
        }
    }

    private fun elapsed(now: Long, then: Long): Long =
        if (then == Long.MIN_VALUE) Long.MAX_VALUE else (now - then).coerceAtLeast(0L)

    private companion object {
        const val MISSES_TO_DROP = 2

        const val BLANK_FRAMES_TO_REARM = 8

        const val AUTO_CONFIRM_FRAME_FACTOR = 4
    }
}
