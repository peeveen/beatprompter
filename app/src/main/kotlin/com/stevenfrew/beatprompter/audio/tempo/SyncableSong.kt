package com.stevenfrew.beatprompter.audio.tempo

import com.stevenfrew.beatprompter.cache.SourceLine

/**
 * Parsed, variation-resolved representation of a song's audio-backed beat timeline, passed as
 * input to an [AutoSyncMatcher].
 *
 * Matchers produce an [AutoSyncMatchResult] containing per-line effective BPMs keyed by
 * [SyncBeatLine.id]; [applyMatchResult] (or [BpmSyncRewriter.apply]) then deterministically
 * rewrites `{bpm}` tags in [originalLines] and runs standard song-vs-audio coverage checks.
 */
class SyncableSong internal constructor(
	val title: String,
	val artist: String,
	val variation: String,
	val originalLines: List<SourceLine>,
	val segments: List<SyncAudioSegment>,
	internal val rewritePlan: BpmRewritePlan
) {
	constructor(
		title: String,
		artist: String,
		variation: String,
		originalLines: List<SourceLine>,
		segments: List<SyncAudioSegment>
	) : this(title, artist, variation, originalLines, segments, BpmRewritePlan.fromSegments(segments))

	fun applyMatchResult(
		result: AutoSyncMatchResult,
		lineSeparator: String = "\n"
	): BpmRewriteOutput = BpmSyncRewriter.apply(this, result, lineSeparator)
}
