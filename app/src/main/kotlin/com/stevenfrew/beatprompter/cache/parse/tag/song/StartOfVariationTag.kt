package com.stevenfrew.beatprompter.cache.parse.tag.song

import com.stevenfrew.beatprompter.cache.parse.tag.Tag
import com.stevenfrew.beatprompter.util.splitAndTrim

abstract class StartOfVariationTag internal constructor(
	name: String,
	lineNumber: Int,
	position: Int,
	value: String
) : Tag(
	name,
	lineNumber,
	position,
) {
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
