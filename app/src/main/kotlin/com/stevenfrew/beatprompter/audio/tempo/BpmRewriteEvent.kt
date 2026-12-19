package com.stevenfrew.beatprompter.audio.tempo

internal sealed interface BpmRewriteEvent {
	data class AudioTrackStarted(val segmentIndex: Int, val audioName: String) : BpmRewriteEvent
	data class AudioTrackStopped(val checkLeftoverAudio: Boolean) : BpmRewriteEvent
	data class NonBeatBpmTag(val authoredBpm: Double) : BpmRewriteEvent
	data class DirectiveOnlyBpmLine(val lineNumber: Int?, val authoredBpm: Double) : BpmRewriteEvent
	data class BeatLine(
		val lineId: Int?,
		val segmentIndex: Int?,
		val lineNumber: Int?,
		val hasInlineBpmTag: Boolean,
		val authoredBpm: Double,
		val bpb: Int
	) : BpmRewriteEvent
}
