package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.Timing
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@Timing
@OncePerLine
@TagName("bpm", "beatsperminute", "beats_per_minute", "metronome")
@TagType(Type.Directive)
/**
 * Tag that defines (or redefines) the tempo of a song file from this point onwards.
 */
class BeatsPerMinuteTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val bpm = TagParsingUtility.parseDoubleValue(value, 10, 300)
}
