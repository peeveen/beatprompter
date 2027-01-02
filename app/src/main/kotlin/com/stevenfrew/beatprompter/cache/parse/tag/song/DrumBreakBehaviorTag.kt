package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.drums.DrumBreakBehavior

/**
 * Song tag overriding the drum file's break behavior (`{drum_break_behavior:ring|cut}`).
 */
@OncePerLine
@TagName("drum_break_behavior", "drumbreakbehavior")
@TagType(Type.Directive)
class DrumBreakBehaviorTag internal constructor(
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
