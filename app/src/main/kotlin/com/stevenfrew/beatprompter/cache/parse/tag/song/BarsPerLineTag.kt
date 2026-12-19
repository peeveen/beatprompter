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
@TagName("bpl", "barsperline", "bars_per_line")
@TagType(Type.Directive)
/**
 * Tag that defines (or redefines) how many bars there are in each line of a song file from
 * this point onwards.
 */
class BarsPerLineTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val bpl = TagParsingUtility.parseIntegerValue(value, 1, 32)
}
