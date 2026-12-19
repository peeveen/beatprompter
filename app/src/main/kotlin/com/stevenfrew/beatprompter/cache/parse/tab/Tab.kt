package com.stevenfrew.beatprompter.cache.parse.tab

import com.stevenfrew.beatprompter.cache.parse.tag.song.TabMode

data class Tab(
	val mode: TabMode,
	val stringNames: List<String>,
	val notes: List<TabNote>,
	val minFret: Int,
	val maxFret: Int,
	val minStringIndex: Int,
	val maxStringIndex: Int,
	val totalColumns: Int,
	val stepDelayMillis: Long = 400L
)
