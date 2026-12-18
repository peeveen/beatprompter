package com.stevenfrew.beatprompter.audio.tempo

import com.stevenfrew.beatprompter.cache.parse.ContentParsingError

/**
 * Per-line BPM matching output produced by an [AutoSyncMatcher].
 *
 * @param bpmByLineId Map from [SyncBeatLine.id] to effective BPM.
 * @param syncedSegmentIndices Indices of [SyncAudioSegment]s that were successfully synced. If left
 *        empty, any segment containing at least one line ID present in [bpmByLineId] is treated as
 *        synced.
 * @param segmentAudioMetrics Optional per-segment audio duration/onset info for coverage warnings.
 * @param warnings Optional matcher-specific warnings to include alongside standard coverage warnings.
 */
data class AutoSyncMatchResult(
	val bpmByLineId: Map<Int, Double>,
	val syncedSegmentIndices: Set<Int> = emptySet(),
	val segmentAudioMetrics: Map<Int, SegmentAudioMetrics> = emptyMap(),
	val warnings: List<ContentParsingError> = emptyList()
) {
	internal fun effectiveSyncedSegments(song: SyncableSong): Set<Int> =
		syncedSegmentIndices.ifEmpty {
			song.segments
				.asSequence()
				.filter { seg -> seg.lines.any { it.id in bpmByLineId } }
				.map { it.segmentIndex }
				.toSet()
		}

	companion object {
		val Empty = AutoSyncMatchResult(emptyMap())
	}
}
