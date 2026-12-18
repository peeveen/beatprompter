package com.stevenfrew.beatprompter.autosync

data class AutoSyncProcessResponse(
	val bpmByLineId: Map<Int, Double> = emptyMap(),
	val syncedSegmentIndices: Set<Int> = emptySet(),
	val warnings: List<AutoSyncProcessWarning> = emptyList()
)
