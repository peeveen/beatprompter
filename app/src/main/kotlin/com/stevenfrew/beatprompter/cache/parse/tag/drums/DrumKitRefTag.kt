package com.stevenfrew.beatprompter.cache.parse.tag.drums

import com.stevenfrew.beatprompter.cache.parse.tag.OncePerFile
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

/**
 * Tag inside a drum pattern file that selects its default drum kit (`{kit:KitName}`).
 */
@OncePerFile
@OncePerLine
@TagName("kit")
@TagType(Type.Directive)
class DrumKitRefTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val kitName: String = value.trim()
}
