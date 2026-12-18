package com.stevenfrew.beatprompter.autosync

data class AutoSyncProcessSegment(
	val segmentIndex: Int,
	val audioFilePath: String,
	val audioName: String,
	val audioDurationSeconds: Double?,
	val onsets: List<AutoSyncProcessOnset>,
	val baselineBpmByLineId: Map<Int, Double>,
	val lines: List<AutoSyncProcessLine>
)
