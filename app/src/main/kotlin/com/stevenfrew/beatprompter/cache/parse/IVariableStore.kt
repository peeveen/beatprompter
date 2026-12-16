package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.cache.parse.tag.song.ConditionalSectionTag

interface IVariableStore {
	fun setVariableValue(
		varName: String,
		varValue: String,
		currentConditionalTags: List<ConditionalSectionTag> = emptyList(),
		isConditionalBranch: Boolean = false
	)

	fun getVariableValues(varName: String): List<String>?
}
