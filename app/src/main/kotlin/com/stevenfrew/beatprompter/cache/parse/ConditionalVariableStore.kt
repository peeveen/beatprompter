package com.stevenfrew.beatprompter.cache.parse

import com.stevenfrew.beatprompter.cache.parse.tag.song.ConditionalSectionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.ConditionalSectionType

class ConditionalVariableStore(
	private val unevaluatedSectionTypes: Set<ConditionalSectionType> = setOf(ConditionalSectionType.MidiDevice)
) : IVariableStore {
	private val variables =
		mutableMapOf<String, LinkedHashMap<List<ConditionalSectionTag>, LinkedHashSet<String>>>()

	override fun setVariableValue(
		varName: String,
		varValue: String,
		currentConditionalTags: List<ConditionalSectionTag>,
		isConditionalBranch: Boolean
	) {
		val key = varName.lowercase()
		val unevaluatedTags = currentConditionalTags.filter { it.sectionType in unevaluatedSectionTypes }
		when {
			isConditionalBranch ->
				variables.getOrPut(key) { linkedMapOf() }
					.getOrPut(unevaluatedTags) { linkedSetOf() }
					.add(varValue)

			unevaluatedTags.isEmpty() ->
				variables[key] = linkedMapOf(emptyList<ConditionalSectionTag>() to linkedSetOf(varValue))

			else ->
				variables.getOrPut(key) { linkedMapOf() }[unevaluatedTags] = linkedSetOf(varValue)
		}
	}

	override fun getVariableValues(varName: String): List<String>? =
		variables[varName.lowercase()]?.values?.flatten()?.distinct()
}
