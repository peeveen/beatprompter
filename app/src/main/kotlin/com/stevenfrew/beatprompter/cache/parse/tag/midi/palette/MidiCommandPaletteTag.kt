package com.stevenfrew.beatprompter.cache.parse.tag.midi.palette

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@OncePerLine
@TagName("midi_command_palette", "midicommandpalette")
@TagType(Type.Directive)
class MidiCommandPaletteTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val paletteName: String
	val order: Int?

	init {
		val parts = value.split(",").map { it.trim() }
		if (parts.size > 2)
			throw MalformedTagException(R.string.midi_command_palette_too_many_parameters)
		paletteName = parts[0]
		order = if (parts.size > 1 && parts[1].isNotEmpty())
			TagParsingUtility.parseIntegerValue(parts[1], Int.MIN_VALUE, Int.MAX_VALUE)
		else
			null
	}
}
