package com.stevenfrew.beatprompter.autosync

data class AutoSyncProcessLine(
	val id: Int,
	val sourceLineNumber: Int?,
	val lyricText: String,
	val chords: List<String>,
	val comments: List<String>,
	val inChorus: Boolean,
	val beatCount: Int,
	val clockAdvanceBeats: Int,
	val bpb: Int,
	val authoredBpm: Double,
	val hasInlineBpmTag: Boolean,
	val precedingFixedNanos: Long
)
