package com.stevenfrew.beatprompter.audio.tempo

import com.stevenfrew.beatprompter.util.Utils
import java.io.File

/**
 * A contiguous beat-scrollable region backed by a single `{audio:...}` file.
 * Songs with medleys or `{audio:none}` / `{beatstop}` breaks may contain multiple segments.
 */
data class SyncAudioSegment(
	val segmentIndex: Int,
	val audioFile: File,
	val audioName: String,
	val audioDurationSeconds: Double?,
	val lines: List<SyncBeatLine>
) {
	val totalBeats: Int get() = lines.sumOf { it.beatCount }

	/**
	 * Computes exact audio-relative start and end timestamps (in seconds from the start of
	 * [audioFile]) for every [SyncBeatLine] in this segment using [bpmForLine].
	 */
	fun computeLineTimings(
		bpmForLine: (SyncBeatLine) -> Double = { it.authoredBpm }
	): List<SyncLineTiming> {
		val timings = ArrayList<SyncLineTiming>(lines.size)
		var elapsedNanos = 0L
		for (line in lines) {
			elapsedNanos += line.precedingFixedNanos
			val bpm = bpmForLine(line).takeIf { it > 0.0 } ?: line.authoredBpm
			val beatNanos = Utils.nanosecondsPerBeat(bpm)
			val startSeconds = elapsedNanos / 1_000_000_000.0
			val endSeconds = (elapsedNanos + (line.beatCount * beatNanos)) / 1_000_000_000.0
			timings.add(SyncLineTiming(line, bpm, startSeconds, endSeconds))
			elapsedNanos += line.clockAdvanceBeats * beatNanos
		}
		return timings
	}
}
