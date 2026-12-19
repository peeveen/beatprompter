package com.stevenfrew.beatprompter.ui.filter

import com.stevenfrew.beatprompter.BeatPrompter
import com.stevenfrew.beatprompter.R

class MidiCommandPalettesFilter(override val hasErrors: Boolean = false) :
	Filter(BeatPrompter.appResources.getString(R.string.midi_command_palettes), false) {
	override fun equals(other: Any?): Boolean = other != null && other is MidiCommandPalettesFilter
	override fun hashCode(): Int = javaClass.hashCode()
}
