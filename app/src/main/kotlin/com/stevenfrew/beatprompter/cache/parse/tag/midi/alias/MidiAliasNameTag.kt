package com.stevenfrew.beatprompter.cache.parse.tag.midi.alias

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.util.splitAndTrim

@OncePerLine
@TagName("midi_alias", "midialias")
@TagType(Type.Directive)
/**
 * Tag that defines a MIDI alias name.
 */
class MidiAliasNameTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val aliasName: String
	val commandName: String?

	init {
		val bits = value.splitAndTrim(",")
		aliasName = bits[0]
		if (aliasName.endsWith("?"))
			throw MalformedTagException(R.string.midi_alias_name_cannot_end_with_question_mark)
		if (aliasName.contains('*') && aliasName.all { it == '*' })
			throw MalformedTagException(R.string.midi_alias_name_cannot_be_only_wildcards)
		commandName = if (bits.size > 1 && bits[1].isNotEmpty())
			bits[1]
		else
			null
	}
}
