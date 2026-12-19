package com.stevenfrew.beatprompter.ui.filter

import com.stevenfrew.beatprompter.TestUtils
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class FilterComparatorTest {
	init {
		TestUtils.init()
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
		val midiPalettes = MidiCommandPalettesFilter()
		val ug = UltimateGuitarFilter()

		val filters = listOf(
			ug,
			setList2,
			midiPalettes,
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
			midiPalettes,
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
		val midiPalettes = MidiCommandPalettesFilter()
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

		assertTrue(comparator.compare(midiCmd, midiPalettes) < 0)
		assertTrue(comparator.compare(midiPalettes, midiCmd) > 0)

		assertTrue(comparator.compare(midiPalettes, ug) < 0)
		assertTrue(comparator.compare(ug, midiPalettes) > 0)

		assertTrue(comparator.compare(midiCmd, ug) < 0)
		assertTrue(comparator.compare(ug, midiCmd) > 0)
	}

	@Test
	fun testMidiCommandPalettesFilterPropertiesAndEquality() {
		val first = MidiCommandPalettesFilter()
		val second = MidiCommandPalettesFilter()
		assertFalse(first.canSort)
		assertFalse(first.hasErrors)
		assertEquals(first, second)
		assertEquals(first.hashCode(), second.hashCode())
		assertNotEquals<Filter>(first, MidiCommandsFilter())
	}

	@Test
	fun testFragmentFilesFilterPropertiesAndEquality() {
		val first = FragmentFilesFilter()
		val second = FragmentFilesFilter()
		assertFalse(first.canSort)
		assertFalse(first.hasErrors)
		assertEquals(first, second)
		assertEquals(first.hashCode(), second.hashCode())
		assertNotEquals<Filter>(first, MidiAliasFilesFilter())
	}

	@Test
	fun testSetListFileFilterHasErrors() {
		val tempDir = kotlin.io.path.createTempDirectory("setlist_error_test").toFile()
		try {
			val songDiskFile = java.io.File(tempDir, "song.txt").apply {
				writeText("{title:Known Song}\n{artist:Band}\nHello")
			}
			val cachedSong = com.stevenfrew.beatprompter.cache.CachedFile(
				songDiskFile, "s1", songDiskFile.name, java.util.Date(), "hs1", emptyList()
			)
			val songFile = com.stevenfrew.beatprompter.cache.parse.SongInfoParser(cachedSong).parse()

			val cleanSetDiskFile = java.io.File(tempDir, "clean_set.txt").apply {
				writeText("{set:Clean Set}\nKnown Song===Band")
			}
			val cleanSet = com.stevenfrew.beatprompter.cache.parse.SetListFileParser(
				com.stevenfrew.beatprompter.cache.CachedFile(
					cleanSetDiskFile, "set1", cleanSetDiskFile.name, java.util.Date(), "h1", emptyList()
				)
			).parse()
			assertFalse(SetListFileFilter(cleanSet, listOf(songFile)).hasErrors)

			val missingSongSetDiskFile = java.io.File(tempDir, "missing_set.txt").apply {
				writeText("{set:Missing Set}\nUnknown Song")
			}
			val missingSongSet = com.stevenfrew.beatprompter.cache.parse.SetListFileParser(
				com.stevenfrew.beatprompter.cache.CachedFile(
					missingSongSetDiskFile, "set2", missingSongSetDiskFile.name, java.util.Date(), "h2", emptyList()
				)
			).parse()
			assertTrue(SetListFileFilter(missingSongSet, listOf(songFile)).hasErrors)

			val errorSetDiskFile = java.io.File(tempDir, "error_set.txt").apply {
				writeText("{set:First}\n{set:Duplicate}\nKnown Song===Band")
			}
			val errorSet = com.stevenfrew.beatprompter.cache.parse.SetListFileParser(
				com.stevenfrew.beatprompter.cache.CachedFile(
					errorSetDiskFile, "set3", errorSetDiskFile.name, java.util.Date(), "h3", emptyList()
				)
			).parse()
			assertTrue(errorSet.errors.isNotEmpty())
			assertTrue(SetListFileFilter(errorSet, listOf(songFile)).hasErrors)
		} finally {
			tempDir.deleteRecursively()
		}
	}
}
