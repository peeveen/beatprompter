package com.stevenfrew.beatprompter.drums

/**
 * A single beat timestamp and active tempo (BPM) captured from the song timeline for drum syncing.
 */
data class DrumBeatPoint(
	val timeNanos: Long,
	val bpm: Double
)
