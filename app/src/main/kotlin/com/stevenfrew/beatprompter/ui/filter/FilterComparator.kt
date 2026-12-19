package com.stevenfrew.beatprompter.ui.filter

class FilterComparator private constructor() : Comparator<Filter> {
	override fun compare(p0: Filter?, p1: Filter?): Int {
		if (p0 == null) return if (p1 == null) 0 else -1
		if (p1 == null) return 1

		val rank0 = getRank(p0)
		val rank1 = getRank(p1)

		return if (rank0 != rank1)
			rank0.compareTo(rank1)
		else
			p0.name.compareTo(p1.name)
	}

	private fun getRank(filter: Filter): Int = when (filter) {
		is AllSongsFilter -> 0
		is TemporarySetListFilter -> 1
		is FolderFilter -> 2
		is TagFilter -> 3
		is VariationFilter -> 4
		is SetListFilter -> 5
		is FragmentFilesFilter -> 6
		is MidiAliasFilesFilter -> 7
		is MidiCommandsFilter -> 8
		is MidiCommandPalettesFilter -> 9
		is UltimateGuitarFilter -> 10
		else -> 11
	}

	companion object {
		val instance = FilterComparator()
	}
}
