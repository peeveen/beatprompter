package com.stevenfrew.beatprompter.audio.tempo

/**
 * Shared post-processor that applies any [AutoSyncMatcher]'s [AutoSyncMatchResult] back onto a
 * [SyncableSong], producing rewritten `{bpm}` tags and standard song-vs-audio coverage warnings.
 */
object BpmSyncRewriter {
	fun apply(
		song: SyncableSong,
		matchResult: AutoSyncMatchResult,
		lineSeparator: String = "\n"
	): BpmRewriteOutput {
		val syncedSegments = matchResult.effectiveSyncedSegments(song)
		val segmentsByIndex = song.segments.associateBy { it.segmentIndex }
		val timingsByLineId = mutableMapOf<Int, SyncLineTiming>()
		for (segIndex in syncedSegments) {
			val segment = segmentsByIndex[segIndex] ?: continue
			for (timing in segment.computeLineTimings { matchResult.bpmByLineId[it.id] ?: it.authoredBpm })
				timingsByLineId[timing.line.id] = timing
		}

		val session = BpmSyncSession()
		for (event in song.rewritePlan.events)
			when (event) {
				is BpmRewriteEvent.AudioTrackStarted ->
					if (event.segmentIndex in syncedSegments) {
						val metrics = matchResult.segmentAudioMetrics[event.segmentIndex]
							?: segmentsByIndex[event.segmentIndex]?.audioDurationSeconds?.let {
								SegmentAudioMetrics(it)
							}
						session.onAudioTrackStarted(event.audioName, metrics)
					} else
						session.onAudioTrackStopped(checkLeftoverAudio = false)

				is BpmRewriteEvent.AudioTrackStopped ->
					session.onAudioTrackStopped(event.checkLeftoverAudio)

				is BpmRewriteEvent.NonBeatBpmTag ->
					session.onNonBeatBpmTag(event.authoredBpm)

				is BpmRewriteEvent.DirectiveOnlyBpmLine ->
					session.onDirectiveOnlyBpmLine(event.lineNumber, event.authoredBpm)

				is BpmRewriteEvent.BeatLine -> {
					val timing = if (event.lineId != null && event.segmentIndex in syncedSegments)
						timingsByLineId[event.lineId]
					else
						null
					session.onBeatLine(
						lineNumber = event.lineNumber,
						hasInlineBpmTag = event.hasInlineBpmTag,
						authoredBpm = event.authoredBpm,
						effectiveBpm = timing?.effectiveBpm ?: event.authoredBpm,
						isSynced = timing != null,
						audioElapsedSeconds = timing?.startSeconds ?: 0.0,
						audioEndSeconds = timing?.endSeconds ?: 0.0,
						bpb = event.bpb
					)
				}
			}

		val warnings = (session.finishSong() + matchResult.warnings).distinct()
		val content = session.buildRewrittenSongContent(song.originalLines, lineSeparator)
		return BpmRewriteOutput(content, warnings)
	}
}
