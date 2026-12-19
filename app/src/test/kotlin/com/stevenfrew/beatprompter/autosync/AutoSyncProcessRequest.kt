package com.stevenfrew.beatprompter.autosync

data class AutoSyncProcessRequest(
	val schemaVersion: Int = 1,
	val title: String,
	val artist: String,
	val variation: String,
	val segments: List<AutoSyncProcessSegment>
)
