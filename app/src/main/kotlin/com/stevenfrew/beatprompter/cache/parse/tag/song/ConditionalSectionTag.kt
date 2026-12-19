package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.Tag

sealed class ConditionalSectionTag(
	name: String,
	lineNumber: Int,
	position: Int
) : Tag(name, lineNumber, position) {
	abstract val sectionType: ConditionalSectionType
}
