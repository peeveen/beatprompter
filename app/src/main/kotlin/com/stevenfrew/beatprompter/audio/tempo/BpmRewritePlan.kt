package com.stevenfrew.beatprompter.audio.tempo

internal data class BpmRewritePlan(val events: List<BpmRewriteEvent>) {
	companion object {
		fun fromSegments(segments: List<SyncAudioSegment>): BpmRewritePlan =
			BpmRewritePlan(
				buildList {
					for (seg in segments) {
						add(BpmRewriteEvent.AudioTrackStarted(seg.segmentIndex, seg.audioName))
						for (line in seg.lines)
							add(
								BpmRewriteEvent.BeatLine(
									lineId = line.id,
									segmentIndex = seg.segmentIndex,
									lineNumber = line.sourceLineNumber,
									hasInlineBpmTag = line.hasInlineBpmTag,
									authoredBpm = line.authoredBpm,
									bpb = line.bpb
								)
							)
					}
				}
			)
	}
}
