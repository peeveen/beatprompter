package com.stevenfrew.beatprompter.cache.parse.tab

data class TabNote(
	val stringIndex: Int,
	val fret: Int,
	val fretText: String,
	val columnIndex: Int,
	val technique: TabTechnique = TabTechnique.None
)
