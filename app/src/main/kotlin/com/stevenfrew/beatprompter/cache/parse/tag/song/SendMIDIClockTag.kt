package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.OncePerFile
import com.stevenfrew.beatprompter.cache.parse.tag.Tag
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@OncePerFile
@TagName("send_midi_clock", "sendmidiclock")
@TagType(Type.Directive)
/**
 * Tag that instructs the app whether to output MIDI clock signals at the same tempo as the song.
 */
class SendMIDIClockTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String = ""
) : Tag(name, lineNumber, position) {
	val send: Boolean =
		if (value.isBlank()) true else TagParsingUtility.parseBooleanValue(value)
}
