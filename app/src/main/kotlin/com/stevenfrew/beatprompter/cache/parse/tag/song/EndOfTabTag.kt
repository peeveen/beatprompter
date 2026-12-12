package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.Tag
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@TagName("end_of_tab", "endoftab", "eot")
@TagType(Type.Directive)
/**
 * Tag that marks the end of a guitar tablature section.
 */
class EndOfTabTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	sourceFile: String? = null
) : Tag(name, lineNumber, position, sourceFile)
