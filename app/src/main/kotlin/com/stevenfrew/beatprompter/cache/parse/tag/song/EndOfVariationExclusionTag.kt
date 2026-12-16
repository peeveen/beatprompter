package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.DisallowedLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.NoOtherLineContent
import com.stevenfrew.beatprompter.cache.parse.tag.OncePerLine
import com.stevenfrew.beatprompter.cache.parse.tag.StartedBy
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.TagType
import com.stevenfrew.beatprompter.cache.parse.tag.find.Type

@StartedBy(StartOfVariationExclusionTag::class)
@TagName(
	"varxend",
	"varx_end",
	"varexend",
	"varex_end",
	"varxstop",
	"varx_stop",
	"varexstop",
	"varex_stop",
	"end_of_variation_exclusion",
	"endofvariationexclusion"
)
@TagType(Type.Directive)
@OncePerLine
@NoOtherLineContent(DisallowedLineContent.Anything)
/**
 * Tag that defines the end of a variation exclusion section.
 */
class EndOfVariationExclusionTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int
) : ConditionalSectionTag(name, lineNumber, position) {
	override val sectionType: ConditionalSectionType = ConditionalSectionType.Variation
}
