package com.stevenfrew.beatprompter.audio.tempo

/**
 * Extracted onset timeline for an audio file.
 */
data class OnsetProfile(
	val onsets: List<Onset>,
	val durationSeconds: Double
)
