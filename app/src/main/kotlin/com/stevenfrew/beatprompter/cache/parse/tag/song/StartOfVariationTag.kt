package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.util.splitAndTrim

sealed class StartOfVariationTag(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : ConditionalSectionTag(
	name,
	lineNumber,
	position,
) {
	override val sectionType: ConditionalSectionType = ConditionalSectionType.Variation
	data class VariationEntry(val name: String, val isOptional: Boolean)

	val variationEntries: List<VariationEntry> = value.splitAndTrim(",")
		.filter { it.isNotBlank() }
		.map {
			if (it.endsWith("?"))
				VariationEntry(it.dropLast(1), isOptional = true)
			else
				VariationEntry(it, isOptional = false)
		}

	val variations: List<String> get() = variationEntries.map { it.name }
}
