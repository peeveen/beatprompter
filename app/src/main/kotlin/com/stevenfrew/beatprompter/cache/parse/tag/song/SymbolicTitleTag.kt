package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.OncePerFile
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.ValueTag
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@OncePerFile
@TagName("symbolictitle", "symtitle")
@TagType(Type.Directive)
/**
 * Tag that defines a symbolic title for a song file.
 */
class SymbolicTitleTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	val symbolicTitle: String
) : ValueTag(name, lineNumber, position, symbolicTitle)
