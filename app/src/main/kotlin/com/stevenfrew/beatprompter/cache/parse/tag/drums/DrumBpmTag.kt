package com.stevenfrew.beatprompter.cache.parse.tag.drums

import com.stevenfrew.beatprompter.cache.parse.tag.OncePerFile
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagParsingUtility
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

/**
 * Tag inside a drum pattern file defining its default tempo (`{bpm:120}`), used as a fallback
 * in Manual/Smooth mode when the song itself does not specify a BPM.
 */
@OncePerFile
@OncePerLine
@TagName("bpm", "tempo")
@TagType(Type.Directive)
class DrumBpmTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val bpm: Double = TagParsingUtility.parseDoubleValue(value, 10, 300)
}
