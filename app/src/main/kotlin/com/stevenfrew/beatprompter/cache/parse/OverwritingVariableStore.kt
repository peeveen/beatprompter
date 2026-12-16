package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.cache.parse.tag.song.ConditionalSectionTag

class OverwritingVariableStore : IVariableStore {
	private val variables = mutableMapOf<String, String>()

	override fun setVariableValue(
		varName: String,
		varValue: String,
		currentConditionalTags: List<ConditionalSectionTag>,
		isConditionalBranch: Boolean
	) {
		variables[varName.lowercase()] = varValue
	}

	override fun getVariableValues(varName: String): List<String>? =
		variables[varName.lowercase()]?.let(::listOf)
}
