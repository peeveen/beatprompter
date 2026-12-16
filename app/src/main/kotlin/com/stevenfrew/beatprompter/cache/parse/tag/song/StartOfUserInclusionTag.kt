package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.DisallowedLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.EndedBy
import com.stevenfrew.beatprompter.cache.parse.tag.NoOtherLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@EndedBy(EndOfUserInclusionTag::class)
@TagName("userstart", "user_start", "start_of_user", "startofuser")
@TagType(Type.Directive)
@OncePerLine
@NoOtherLineContent(DisallowedLineContent.Anything)
/**
 * Tag that defines the start of a user inclusion section.
 */
class StartOfUserInclusionTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : UserSectionTag(
	name,
	lineNumber,
	position,
	value
)
