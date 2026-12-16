package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.Unconditional
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@Unconditional
@TagName("tag")
@TagType(Type.Directive)
/**
 * Tag that defines a category that this song will be grouped under in the filter menu.
 */
class TagTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	val tag: String
) : ValueTag(name, lineNumber, position, tag)
