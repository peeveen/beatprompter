package com.stevenfrew.beatprompter.midi

import kotlin.math.roundToInt

class TapTempoCalculator(
	private val minBpm: Int = MIN_BPM,
	private val maxBpm: Int = MAX_BPM,
	private val resetTimeoutMs: Long = RESET_TIMEOUT_MS,
	private val maxIntervals: Int = MAX_INTERVALS
) {
	private val intervals = ArrayDeque<Long>()
	private var lastTapTimeMs: Long? = null

	fun tap(timestampMs: Long): Int? {
		val previous = lastTapTimeMs
		lastTapTimeMs = timestampMs
		if (previous == null)
			return null
		val intervalMs = timestampMs - previous
		if (intervalMs <= 0L || intervalMs > resetTimeoutMs) {
			intervals.clear()
			return null
		}
		if (intervals.size == maxIntervals)
			intervals.removeFirst()
		intervals.addLast(intervalMs)
		return (60_000.0 / intervals.average()).roundToInt().coerceIn(minBpm, maxBpm)
	}

	fun reset() {
		intervals.clear()
		lastTapTimeMs = null
	}

	companion object {
		const val MIN_BPM = 50
		const val MAX_BPM = 240
		const val DEFAULT_BPM = 120
		const val RESET_TIMEOUT_MS = 2000L
		const val MAX_INTERVALS = 6
	}
}
