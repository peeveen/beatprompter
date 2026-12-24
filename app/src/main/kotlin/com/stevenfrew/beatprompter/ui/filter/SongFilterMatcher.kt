package com.stevenfrew.beatprompter.ui.filter

import com.stevenfrew.beatprompter.song.SongInfo

enum class FilterSelectionState {
	None,
	Include,
	Exclude;

	fun next(): FilterSelectionState = when (this) {
		None -> Include
		Include -> Exclude
		Exclude -> None
	}
}

object SongFilterMatcher {
	fun isVariationEligible(
		songInfo: SongInfo,
		variation: String,
		includedTags: Set<String>,
		excludedTags: Set<String>,
		includedVariations: Set<String>,
		excludedVariations: Set<String>,
	): Boolean {
		val variationTags = songInfo.getTags(variation)
		val tagIncluded = includedTags.isEmpty() || variationTags.any { it in includedTags }
		val tagNotExcluded = excludedTags.isEmpty() || variationTags.none { it in excludedTags }
		val variationIncluded = includedVariations.isEmpty() || variation in includedVariations
		val variationNotExcluded = variation !in excludedVariations
		return tagIncluded && tagNotExcluded && variationIncluded && variationNotExcluded
	}

	fun filterSongs(
		songs: List<Pair<SongInfo, String?>>,
		isAllSongsFilter: Boolean,
		isFilterOnly: (SongInfo) -> Boolean,
		tagSelections: Map<TagFilter, FilterSelectionState>,
		variationSelections: Map<VariationFilter, FilterSelectionState>,
	): List<Pair<SongInfo, String?>> {
		val includedTags = tagSelections.filterValues { it == FilterSelectionState.Include }.keys.mapTo(HashSet()) { it.name }
		val excludedTags = tagSelections.filterValues { it == FilterSelectionState.Exclude }.keys.mapTo(HashSet()) { it.name }
		val includedVariations = variationSelections.filterValues { it == FilterSelectionState.Include }.keys.mapTo(HashSet()) { it.name }
		val excludedVariations = variationSelections.filterValues { it == FilterSelectionState.Exclude }.keys.mapTo(HashSet()) { it.name }
		val hasIncludes = includedTags.isNotEmpty() || includedVariations.isNotEmpty()
		val hasAnyFilter = hasIncludes || excludedTags.isNotEmpty() || excludedVariations.isNotEmpty()

		return songs.filter { [songInfo, explicitVariation] ->
			if (!hasIncludes && isAllSongsFilter && isFilterOnly(songInfo))
				return@filter false
			if (!hasAnyFilter)
				return@filter true
			val candidateVariations =
				if (!explicitVariation.isNullOrBlank()) listOf(explicitVariation) else songInfo.variations
			candidateVariations.any { variation ->
				isVariationEligible(
					songInfo,
					variation,
					includedTags,
					excludedTags,
					includedVariations,
					excludedVariations,
				)
			}
		}
	}

	fun resolveVariation(
		songInfo: SongInfo,
		explicitVariation: String?,
		tagSelections: Map<TagFilter, FilterSelectionState>,
		variationSelections: Map<VariationFilter, FilterSelectionState>,
	): String {
		if (!explicitVariation.isNullOrBlank())
			return explicitVariation
		val includedTags = tagSelections.filterValues { it == FilterSelectionState.Include }.keys.mapTo(HashSet()) { it.name }
		val excludedTags = tagSelections.filterValues { it == FilterSelectionState.Exclude }.keys.mapTo(HashSet()) { it.name }
		val includedVariations = variationSelections.filterValues { it == FilterSelectionState.Include }.keys.mapTo(HashSet()) { it.name }
		val excludedVariations = variationSelections.filterValues { it == FilterSelectionState.Exclude }.keys.mapTo(HashSet()) { it.name }
		if (includedTags.isEmpty() && excludedTags.isEmpty() && includedVariations.isEmpty() && excludedVariations.isEmpty())
			return songInfo.defaultVariation
		if (isVariationEligible(songInfo, songInfo.defaultVariation, includedTags, excludedTags, includedVariations, excludedVariations))
			return songInfo.defaultVariation
		return songInfo.variations.firstOrNull { variation ->
			isVariationEligible(songInfo, variation, includedTags, excludedTags, includedVariations, excludedVariations)
		} ?: songInfo.defaultVariation
	}
}
