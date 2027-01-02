package com.stevenfrew.beatprompter.cache.parse.tag.drums

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.drums.DrumFillBehavior

/**
 * Tag inside a drum pattern file setting the default fill selection behavior (`{fill_behavior:cycle|random}`).
 */
@OncePerLine
@TagName("fill_behavior", "fillbehavior")
@TagType(Type.Directive)
class FillBehaviorTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val behavior: DrumFillBehavior = when (value.trim().lowercase()) {
		"cycle" -> DrumFillBehavior.Cycle
		"random" -> DrumFillBehavior.Random
		else -> throw MalformedTagException(R.string.drums_invalid_directive, value)
	}
}
