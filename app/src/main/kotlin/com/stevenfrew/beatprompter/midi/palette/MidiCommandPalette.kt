package com.stevenfrew.beatprompter.midi.palette

data class MidiCommandPalette(
	val name: String,
	val order: Int? = null,
	val buttons: List<MidiCommandPaletteButton> = emptyList(),
	val startLineNumber: Int = 1,
	val endLineNumber: Int = Int.MAX_VALUE
) : Comparable<MidiCommandPalette> {
	override fun compareTo(other: MidiCommandPalette): Int {
		val orderCmp = (order ?: Int.MAX_VALUE).compareTo(other.order ?: Int.MAX_VALUE)
		return if (orderCmp != 0) orderCmp else name.compareTo(other.name, ignoreCase = true)
	}

	companion object {
		const val MAX_BUTTONS = 16
	}
}
