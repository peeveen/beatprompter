package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.DisallowedLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.EndedBy
import com.stevenfrew.beatprompter.cache.parse.tag.NoOtherLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@EndedBy(EndOfUserExclusionTag::class)
@TagName(
	"userxstart",
	"userx_start",
	"userexstart",
	"userex_start",
	"start_of_user_exclusion",
	"startofuserexclusion"
)
@TagType(Type.Directive)
@OncePerLine
@NoOtherLineContent(DisallowedLineContent.Anything)
/**
 * Tag that defines the start of a user exclusion section.
 */
class StartOfUserExclusionTag internal constructor(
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
