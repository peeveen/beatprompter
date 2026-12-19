package com.stevenfrew.beatprompter.midi.palette

data class MidiCommandPaletteButton(
	val commandName: String,
	val label: String? = null,
	val color: Int? = null,
	val lineNumber: Int = -1
)
