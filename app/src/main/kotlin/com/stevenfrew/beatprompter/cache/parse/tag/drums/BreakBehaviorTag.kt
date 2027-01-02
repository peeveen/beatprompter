package com.stevenfrew.beatprompter.cache.parse.tag.drums

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.drums.DrumBreakBehavior

/**
 * Tag inside a drum pattern file setting the default break behavior (`{break_behavior:ring|cut}`).
 */
@OncePerLine
@TagName("break_behavior", "breakbehavior")
@TagType(Type.Directive)
class BreakBehaviorTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val behavior: DrumBreakBehavior = when (value.trim().lowercase()) {
		"ring" -> DrumBreakBehavior.Ring
		"cut" -> DrumBreakBehavior.Cut
		else -> throw MalformedTagException(R.string.drums_invalid_directive, value)
	}
}
