package com.stevenfrew.beatprompter.ui

import com.stevenfrew.beatprompter.midi.palette.MidiCommandPalette

object MidiCommandPaletteLayout {
	fun computeRowSizes(buttonCount: Int, isLandscape: Boolean): List<Int> {
		val count = buttonCount.coerceIn(0, MidiCommandPalette.MAX_BUTTONS)
		if (count == 0)
			return emptyList()
		val rows = if (isLandscape) when (count) {
			in 1..3 -> 1
			in 4..8 -> 2
			in 9..12 -> 3
			else -> 4
		} else when (count) {
			1 -> 1
			2 -> 2
			3 -> 3
			4 -> 2
			5, 6 -> 3
			7, 8 -> 4
			9 -> 3
			else -> 4
		}
		val base = count / rows
		val extra = count % rows
		return List(rows) { rowIndex -> if (rowIndex < extra) base + 1 else base }
	}
}
