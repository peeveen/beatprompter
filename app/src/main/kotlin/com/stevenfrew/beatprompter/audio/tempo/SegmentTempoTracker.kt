package com.stevenfrew.beatprompter.audio.tempo

/**
 * Online per-segment tempo tracker that estimates the effective BPM for consecutive beat spans
 * within a single audio recording.
 */
fun interface SegmentTempoTracker {
	fun effectiveBpmForSpan(
		audioElapsedSeconds: Double,
		beatCount: Int,
		authoredBpm: Double
	): Double
}
