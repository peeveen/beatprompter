package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.util.splitAndTrim

sealed class MidiDeviceSectionTag(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ConditionalSectionTag(
	name,
	lineNumber,
	position,
) {
	override val sectionType: ConditionalSectionType = ConditionalSectionType.MidiDevice
	val devices: List<String> = value.splitAndTrim(",").filter { it.isNotBlank() }
}
