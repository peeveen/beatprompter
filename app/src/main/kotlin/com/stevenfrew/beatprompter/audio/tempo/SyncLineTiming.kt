package com.stevenfrew.beatprompter.audio.tempo

/**
 * Computed audio-relative timestamps for a [SyncBeatLine] under a given [effectiveBpm].
 */
data class SyncLineTiming(
	val line: SyncBeatLine,
	val effectiveBpm: Double,
	val startSeconds: Double,
	val endSeconds: Double
)
