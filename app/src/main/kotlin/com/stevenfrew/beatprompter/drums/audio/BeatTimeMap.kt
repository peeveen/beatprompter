package com.stevenfrew.beatprompter.drums.audio

import com.stevenfrew.beatprompter.drums.DrumBeatPoint
import kotlin.math.floor
import kotlin.math.roundToLong

/**
 * Piecewise-linear mapping between continuous beat positions and nanosecond timestamps derived
 * from the song's [DrumBeatPoint] timeline (handling tempo changes and extrapolating beyond the
 * first/last recorded beat using the adjacent or fallback BPM).
 */
class BeatTimeMap(
	beatTimeline: List<DrumBeatPoint>,
	fallbackBpm: Double
) {
	private val points = beatTimeline.sortedBy { it.timeNanos }
	private val safeFallbackBpm = if (fallbackBpm > 0.0) fallbackBpm else DEFAULT_BPM

	val beatCount: Int get() = points.size

	/** Converts a continuous beat position into a song timestamp in nanoseconds. */
	fun beatToTimeNanos(beat: Double): Long {
		if (points.isEmpty())
			return (beat * beatDurationNanos(safeFallbackBpm)).roundToLong()
		if (points.size == 1)
			return points[0].timeNanos + (beat * beatDurationNanos(validBpm(points[0].bpm))).roundToLong()
		if (beat <= 0.0)
			return points[0].timeNanos + (beat * beatDurationNanos(validBpm(points[0].bpm))).roundToLong()
		val lastIndex = points.size - 1
		if (beat >= lastIndex.toDouble()) {
			val extra = beat - lastIndex.toDouble()
			return points[lastIndex].timeNanos + (extra * beatDurationNanos(validBpm(points[lastIndex].bpm))).roundToLong()
		}
		val idx = floor(beat).toInt().coerceIn(0, lastIndex - 1)
		val frac = beat - idx
		val t0 = points[idx].timeNanos
		val dt = points[idx + 1].timeNanos - t0
		return if (dt > 0L)
			t0 + (dt * frac).roundToLong()
		else
			t0 + (frac * beatDurationNanos(validBpm(points[idx].bpm))).roundToLong()
	}

	fun timeNanosToBeat(timeNanos: Long): Double {
		if (points.isEmpty())
			return timeNanos.toDouble() / beatDurationNanos(safeFallbackBpm)
		if (points.size == 1)
			return (timeNanos - points[0].timeNanos).toDouble() / beatDurationNanos(validBpm(points[0].bpm))
		if (timeNanos <= points[0].timeNanos)
			return (timeNanos - points[0].timeNanos).toDouble() / beatDurationNanos(validBpm(points[0].bpm))
		val lastIndex = points.size - 1
		if (timeNanos >= points[lastIndex].timeNanos) {
			val extraNanos = (timeNanos - points[lastIndex].timeNanos).toDouble()
			return lastIndex.toDouble() + extraNanos / beatDurationNanos(validBpm(points[lastIndex].bpm))
		}
		var low = 0
		var high = lastIndex - 1
		while (low <= high) {
			val mid = (low + high) ushr 1
			val tMid = points[mid].timeNanos
			val tNext = points[mid + 1].timeNanos
			when {
				timeNanos < tMid -> high = mid - 1
				timeNanos >= tNext -> low = mid + 1
				else -> {
					val dt = tNext - tMid
					return if (dt > 0L)
						mid.toDouble() + (timeNanos - tMid).toDouble() / dt.toDouble()
					else
						mid.toDouble()
				}
			}
		}
		return low.toDouble()
	}

	fun bpmAtBeat(beat: Double): Double {
		if (points.isEmpty())
			return safeFallbackBpm
		val idx = floor(beat).toInt().coerceIn(0, points.size - 1)
		return validBpm(points[idx].bpm)
	}

	fun bpmAtTimeNanos(timeNanos: Long): Double = bpmAtBeat(timeNanosToBeat(timeNanos))

	private fun validBpm(bpm: Double): Double = if (bpm > 0.0) bpm else safeFallbackBpm

	companion object {
		private const val DEFAULT_BPM = 120.0
		private const val NANOS_PER_MINUTE = 60_000_000_000.0
		private fun beatDurationNanos(bpm: Double): Double = NANOS_PER_MINUTE / bpm
	}
}
