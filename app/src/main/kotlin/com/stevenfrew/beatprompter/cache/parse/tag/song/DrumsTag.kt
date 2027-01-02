package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.R
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerFile
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type
import com.stevenfrew.beatprompter.util.splitAndTrim

/**
 * Song tag selecting the drum pattern file (`{drums:Name}`) with an optional kit override
 * (`{drums:Name, KitName}`). Mutually exclusive with `{audio}` in the same song.
 */
@OncePerFile
@OncePerLine
@TagName("drums")
@TagType(Type.Directive)
class DrumsTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val drumFileName: String
	val kitOverride: String?

	init {
		val parts = value.splitAndTrim(",").filter { it.isNotEmpty() }
		if (parts.isEmpty() || parts.size > 2)
			throw MalformedTagException(R.string.drums_invalid_directive, value)
		drumFileName = parts[0]
		kitOverride = parts.getOrNull(1)
	}
}
