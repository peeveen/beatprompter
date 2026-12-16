package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.DisallowedLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.NoOtherLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.StartedBy
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@StartedBy(StartOfUserExclusionTag::class)
@TagName(
	"userxend",
	"userx_end",
	"userexend",
	"userex_end",
	"userxstop",
	"userx_stop",
	"userexstop",
	"userex_stop",
	"end_of_user_exclusion",
	"endofuserexclusion"
)
@TagType(Type.Directive)
@OncePerLine
@NoOtherLineContent(DisallowedLineContent.Anything)
/**
 * Tag that defines the end of a user exclusion section.
 */
class EndOfUserExclusionTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int
) : ConditionalSectionTag(name, lineNumber, position) {
	override val sectionType: ConditionalSectionType = ConditionalSectionType.User
}
