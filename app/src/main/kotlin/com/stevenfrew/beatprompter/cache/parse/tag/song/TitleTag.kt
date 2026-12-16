package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.OncePerFile
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.Unconditional
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@OncePerFile
@Unconditional
@TagName("title", "t")
@TagType(Type.Directive)
/**
 * Tag that defines the title of this song.
 */
class TitleTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	val title: String
) : ValueTag(name, lineNumber, position, title)
