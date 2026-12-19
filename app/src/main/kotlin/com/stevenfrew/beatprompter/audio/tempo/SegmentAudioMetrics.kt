package com.stevenfrew.beatprompter.audio.tempo

/**
 * Optional audio diagnostics for a [SyncAudioSegment], allowing [BpmSyncRewriter] to run standard
 * song-vs-audio coverage warnings (unsynced lines past audio end, song longer than audio, and
 * leftover audio beats when [onsetTimesSeconds] is populated).
 */
data class SegmentAudioMetrics(
	val durationSeconds: Double,
	val onsetTimesSeconds: List<Double> = emptyList()
)
