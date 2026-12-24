package com.stevenfrew.beatprompter.ui.filter

import com.stevenfrew.beatprompter.TestUtils
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.SongFile
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.cache.parse.TextContentProvider
import com.stevenfrew.beatprompter.midi.MidiTrigger
import com.stevenfrew.beatprompter.midi.SongTrigger
import com.stevenfrew.beatprompter.song.SongInfo
import com.stevenfrew.beatprompter.song.VariationSongInfo
import java.io.File
import java.util.Date
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class TestSongFilterMatcher {
	init {
		TestUtils.init()
	}

	private class FakeSongInfo(
		override val id: String,
		override val variationSongInfo: Map<String, VariationSongInfo>,
		override val defaultVariation: String = variationSongInfo.keys.first(),
	) : SongInfo {
		override val title: String = id
		override val artist: String = ""
		override val normalizedTitle: String = id.lowercase()
		override val normalizedArtist: String = ""
		override val sortableTitle: String = id.lowercase()
		override val sortableArtist: String = ""
		override val icon: String? = null
		override val rating: Int = 0
		override val year: Int? = null
		override val votes: Int = 0
		override val lastModified: Date = Date(0)
		override val lines: Int = 1
		override val programChangeTrigger: MidiTrigger
			get() = throw UnsupportedOperationException()
		override val songSelectTrigger: MidiTrigger
			get() = throw UnsupportedOperationException()
		override val chords: List<String> = emptyList()
		override val errors: List<ContentParsingError> = emptyList()
		override val songContentProvider: TextContentProvider
			get() = throw UnsupportedOperationException()

		override fun matchesTrigger(trigger: SongTrigger): Boolean = false
	}

	private val looperOnly = FakeSongInfo(
		"looperOnly",
		linkedMapOf("Default" to VariationSongInfo(tags = setOf("Rock", "Looper"))),
	)
	private val looperInSoloOnly = FakeSongInfo(
		"looperInSoloOnly",
		linkedMapOf(
			"Solo" to VariationSongInfo(tags = setOf("Rock", "Looper")),
			"FullBand" to VariationSongInfo(tags = setOf("Rock")),
		),
		defaultVariation = "Solo",
	)
	private val acousticOnly = FakeSongInfo(
		"acousticOnly",
		linkedMapOf("Acoustic" to VariationSongInfo(tags = setOf("Folk"))),
	)
	private val acousticAndElectric = FakeSongInfo(
		"acousticAndElectric",
		linkedMapOf(
			"Acoustic" to VariationSongInfo(tags = setOf("Rock")),
			"Electric" to VariationSongInfo(tags = setOf("Rock")),
		),
		defaultVariation = "Acoustic",
	)
	private val xmasFilterOnly = FakeSongInfo(
		"xmasFilterOnly",
		linkedMapOf("Default" to VariationSongInfo(tags = setOf("Christmas", "Rock"))),
	)

	private val allSongs: List<Pair<SongInfo, String?>> = listOf(
		looperOnly to null,
		looperInSoloOnly to null,
		acousticOnly to null,
		acousticAndElectric to null,
		xmasFilterOnly to null,
	)
	private val filterOnlyIds = setOf("xmasFilterOnly")

	private fun filterIds(
		songs: List<Pair<SongInfo, String?>> = allSongs,
		isAllSongsFilter: Boolean = true,
		tags: Map<String, FilterSelectionState> = emptyMap(),
		variations: Map<String, FilterSelectionState> = emptyMap(),
	): List<String> =
		SongFilterMatcher.filterSongs(
			songs = songs,
			isAllSongsFilter = isAllSongsFilter,
			isFilterOnly = { it.id in filterOnlyIds },
			tagSelections = tags.mapKeys { TagFilter(it.key, emptyList()) },
			variationSelections = variations.mapKeys { VariationFilter(it.key, emptyList()) },
		).map { it.first.id }

	private fun resolveVar(
		songInfo: SongInfo,
		explicitVariation: String? = null,
		tags: Map<String, FilterSelectionState> = emptyMap(),
		variations: Map<String, FilterSelectionState> = emptyMap(),
	): String =
		SongFilterMatcher.resolveVariation(
			songInfo = songInfo,
			explicitVariation = explicitVariation,
			tagSelections = tags.mapKeys { TagFilter(it.key, emptyList()) },
			variationSelections = variations.mapKeys { VariationFilter(it.key, emptyList()) },
		)

	@Test
	fun testSelectionStateCyclesIncludeExcludeNone() {
		assertEquals(FilterSelectionState.Include, FilterSelectionState.None.next())
		assertEquals(FilterSelectionState.Exclude, FilterSelectionState.Include.next())
		assertEquals(FilterSelectionState.None, FilterSelectionState.Exclude.next())
	}

	@Test
	fun testExcludeTagKeepsSongWithNonTaggedVariationAndResolvesToEligibleVariation() {
		val excludeLooper = mapOf("Looper" to FilterSelectionState.Exclude)

		// looperOnly is hidden; looperInSoloOnly stays because FullBand doesn't have Looper;
		// xmasFilterOnly stays hidden because no include filter is active on All Songs
		assertEquals(
			listOf("looperInSoloOnly", "acousticOnly", "acousticAndElectric"),
			filterIds(tags = excludeLooper),
		)

		// Default variation is Solo (which has Looper), so short-tap resolves to FullBand instead
		assertEquals("FullBand", resolveVar(looperInSoloOnly, tags = excludeLooper))
	}

	@Test
	fun testIncludeTagSelectsMatchingVariation() {
		val includeLooper = mapOf("Looper" to FilterSelectionState.Include)

		assertEquals(
			listOf("looperOnly", "looperInSoloOnly"),
			filterIds(tags = includeLooper),
		)
		// Even if FullBand were default, including Looper resolves to Solo
		val fullBandDefault = FakeSongInfo(
			"fullBandDefault",
			linkedMapOf(
				"FullBand" to VariationSongInfo(tags = setOf("Rock")),
				"Solo" to VariationSongInfo(tags = setOf("Rock", "Looper")),
			),
			defaultVariation = "FullBand",
		)
		assertEquals("Solo", resolveVar(fullBandDefault, tags = includeLooper))
	}

	@Test
	fun testExcludeVariationKeepsSongWithOtherVariationsAndResolvesToOther() {
		val excludeAcoustic = mapOf("Acoustic" to FilterSelectionState.Exclude)

		// acousticOnly is hidden; acousticAndElectric stays because Electric is not excluded
		assertEquals(
			listOf("looperOnly", "looperInSoloOnly", "acousticAndElectric"),
			filterIds(variations = excludeAcoustic),
		)
		assertEquals("Electric", resolveVar(acousticAndElectric, variations = excludeAcoustic))

		// Excluding both Acoustic and Electric hides acousticAndElectric too
		assertEquals(
			listOf("looperOnly", "looperInSoloOnly"),
			filterIds(
				variations = mapOf(
					"Acoustic" to FilterSelectionState.Exclude,
					"Electric" to FilterSelectionState.Exclude,
				)
			),
		)
	}

	@Test
	fun testCombinedVariationIncludeAndTagExcludeEvaluatedPerVariation() {
		// Solo variation of looperInSoloOnly has Looper, so Include Solo + Exclude Looper excludes it
		// even though FullBand doesn't have Looper
		assertEquals(
			emptyList(),
			filterIds(
				tags = mapOf("Looper" to FilterSelectionState.Exclude),
				variations = mapOf("Solo" to FilterSelectionState.Include),
			),
		)
		// Include FullBand + Exclude Looper keeps looperInSoloOnly
		assertEquals(
			listOf("looperInSoloOnly"),
			filterIds(
				tags = mapOf("Looper" to FilterSelectionState.Exclude),
				variations = mapOf("FullBand" to FilterSelectionState.Include),
			),
		)
	}

	@Test
	fun testSetListExplicitVariationIsSacrosanct() {
		val setListSongs: List<Pair<SongInfo, String?>> = listOf(
			looperInSoloOnly to "Solo",
			looperInSoloOnly to "FullBand",
		)
		val excludeLooper = mapOf("Looper" to FilterSelectionState.Exclude)

		// Locked Solo entry is excluded (not switched to FullBand); locked FullBand entry remains
		val filtered = SongFilterMatcher.filterSongs(
			songs = setListSongs,
			isAllSongsFilter = false,
			isFilterOnly = { false },
			tagSelections = excludeLooper.mapKeys { TagFilter(it.key, emptyList()) },
			variationSelections = emptyMap(),
		)
		assertEquals(listOf(looperInSoloOnly to "FullBand"), filtered)

		// resolveVariation never overrides an explicit setlist variation
		assertEquals("Solo", resolveVar(looperInSoloOnly, explicitVariation = "Solo", tags = excludeLooper))
	}

	@Test
	fun testFilterOnlyRevealedOnlyByIncludeFilters() {
		assertEquals(
			listOf("looperOnly", "looperInSoloOnly", "acousticAndElectric", "xmasFilterOnly"),
			filterIds(tags = mapOf("Rock" to FilterSelectionState.Include)),
		)
		// Include Rock + Exclude Christmas hides xmasFilterOnly again
		assertEquals(
			listOf("looperOnly", "looperInSoloOnly", "acousticAndElectric"),
			filterIds(
				tags = mapOf(
					"Rock" to FilterSelectionState.Include,
					"Christmas" to FilterSelectionState.Exclude,
				)
			),
		)
	}

	@Test
	fun testSongInfoParserTracksPerVariationTagsAndXmlRoundTrip() {
		val songFile = File.createTempFile("test_per_variation_tags", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Per Variation Tags Song}
				{artist: Test Artist}
				{variations: FullBand, Solo}
				{tag: Rock}
				{start_of_variation: Solo}
				{tag: Looper}
				{end_of_variation}
				{start_of_variation: FullBand}
				{tag: Band}
				{end_of_variation}
				Line one
				""".trimIndent()
			)
		}
		val cachedFile = CachedFile(songFile, "id_var_tags", songFile.name, Date(), "hash_var_tags", emptyList())
		val parsed = SongInfoParser(cachedFile).parse()

		assertEquals(setOf("Rock", "Band"), parsed.getTags("FullBand"))
		assertEquals(setOf("Rock", "Looper"), parsed.getTags("Solo"))
		assertEquals(setOf("Rock", "Band", "Looper"), parsed.tags)

		// XML serialization round-trip preserves per-variation tags
		val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument()
		val songElement = doc.createElement("song")
		parsed.writeToXML(doc, songElement)
		val restored = SongFile.readSongInfoFromAttributes(songElement, cachedFile)
		assertNotNull(restored)
		assertEquals(setOf("Rock", "Band"), restored.getTags("FullBand"))
		assertEquals(setOf("Rock", "Looper"), restored.getTags("Solo"))
		assertEquals(setOf("Rock", "Band", "Looper"), restored.tags)

		// Legacy top-level <tags> element forces cache invalidation (returns null)
		val legacyTagElement = doc.createElement("tags").apply { textContent = "Rock" }
		songElement.appendChild(legacyTagElement)
		assertNull(SongFile.readSongInfoFromAttributes(songElement, cachedFile))
	}
}
