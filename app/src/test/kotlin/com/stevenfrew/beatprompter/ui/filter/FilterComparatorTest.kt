package com.stevenfrew.beatprompter.ui.filter

import com.stevenfrew.beatprompter.TestUtils
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class FilterComparatorTest {
	init {
		TestUtils.toString()
	}

	@Test
	fun testFilterSortingOrder() {
		val folderFilter = FolderFilter("Folder 1", emptyList())
		val tagFilter = TagFilter("Tag 1", emptyList())
		val variationFilter = VariationFilter("Var 1", emptyList())
		val setList1 = SetListFilter("Setlist A", emptyList())
		val setList2 = SetListFilter("Setlist B", emptyList())
		val fragmentFiles = FragmentFilesFilter()
		val midiAlias = MidiAliasFilesFilter()
		val midiCmd = MidiCommandsFilter()
		val ug = UltimateGuitarFilter()

		val filters = listOf(
			ug,
			setList2,
			midiCmd,
			folderFilter,
			fragmentFiles,
			setList1,
			midiAlias,
			variationFilter,
			tagFilter,
		)

		val sorted = filters.sortedWith(FilterComparator.instance)

		val expectedOrder = listOf(
			folderFilter,
			tagFilter,
			variationFilter,
			setList1,
			setList2,
			fragmentFiles,
			midiAlias,
			midiCmd,
			ug,
		)

		assertEquals(expectedOrder, sorted)
	}

	@Test
	fun testComparatorTransitivityAndAntiSymmetry() {
		val setList = SetListFilter("Setlist 1", emptyList())
		val fragmentFiles = FragmentFilesFilter()
		val midiAlias = MidiAliasFilesFilter()
		val midiCmd = MidiCommandsFilter()
		val ug = UltimateGuitarFilter()

		val comparator = FilterComparator.instance

		// Anti-symmetry: compare(A, B) == -compare(B, A)
		assertTrue(comparator.compare(setList, ug) < 0)
		assertTrue(comparator.compare(ug, setList) > 0)

		assertTrue(comparator.compare(setList, fragmentFiles) < 0)
		assertTrue(comparator.compare(fragmentFiles, setList) > 0)

		assertTrue(comparator.compare(fragmentFiles, midiAlias) < 0)
		assertTrue(comparator.compare(midiAlias, fragmentFiles) > 0)

		assertTrue(comparator.compare(setList, midiAlias) < 0)
		assertTrue(comparator.compare(midiAlias, setList) > 0)

		assertTrue(comparator.compare(setList, midiCmd) < 0)
		assertTrue(comparator.compare(midiCmd, setList) > 0)

		assertTrue(comparator.compare(midiAlias, midiCmd) < 0)
		assertTrue(comparator.compare(midiCmd, midiAlias) > 0)

		assertTrue(comparator.compare(midiCmd, ug) < 0)
		assertTrue(comparator.compare(ug, midiCmd) > 0)
	}

	@Test
	fun testFragmentFilesFilterPropertiesAndEquality() {
		val first = FragmentFilesFilter()
		val second = FragmentFilesFilter()
		assertFalse(first.canSort)
		assertEquals(first, second)
		assertEquals(first.hashCode(), second.hashCode())
		assertNotEquals<Filter>(first, MidiAliasFilesFilter())
	}
}
