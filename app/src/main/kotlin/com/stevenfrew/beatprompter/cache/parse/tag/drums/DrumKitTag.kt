package com.stevenfrew.beatprompter.cache.parse.tag.drums

import com.stevenfrew.beatprompter.cache.parse.tag.OncePerFile
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

/**
 * Tag that declares the name of a drum kit file (`{drum_kit:Name}`).
 */
@OncePerFile
@OncePerLine
@TagName("drum_kit", "drumkit")
@TagType(Type.Directive)
class DrumKitTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ValueTag(name, lineNumber, position, value) {
	val kitName: String = value.trim()
}
