package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.drums.DrumFillBehavior

/**
 * Song tag overriding the drum file's fill selection behavior (`{drum_fill_behavior:cycle|random}`).
 */
@OncePerLine
@TagName("drum_fill_behavior", "drumfillbehavior")
@TagType(Type.Directive)
class DrumFillBehaviorTag internal constructor(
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
