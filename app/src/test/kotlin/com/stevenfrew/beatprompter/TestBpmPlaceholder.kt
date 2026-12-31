package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.Cache
import com.stevenfrew.beatprompter.cache.CachedCloudCollection
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.FragmentFile
import com.stevenfrew.beatprompter.cache.MidiAliasFile
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.FragmentFileParser
import com.stevenfrew.beatprompter.cache.parse.MidiAliasFileParser
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.song.Song
import com.stevenfrew.beatprompter.song.line.TextLine
import java.io.File
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestBpmPlaceholder {
	init {
		TestUtils.init()
	}

	private val defaultAliasFile: MidiAliasFile by lazy {
		val assetsFile = File("src/main/assets/default_midi_aliases.txt")
		val cachedFile = CachedFile(assetsFile, "default_aliases", assetsFile.name, Date(), "default_hash", emptyList())
		MidiAliasFileParser(cachedFile).parse()
	}

	private fun parseSong(
		songText: String,
		variation: String? = null,
		fragments: Map<String, String> = emptyMap(),
		aliasContent: String? = null
	): Pair<Song, List<ContentParsingError>> {
		val previousCollection = Cache.cachedCloudItems
		return try {
			Cache.cachedCloudItems = CachedCloudCollection().apply {
				add(defaultAliasFile)
				if (aliasContent != null) {
					val aliasFile = File.createTempFile("test_bpm_alias", ".txt").apply {
						deleteOnExit()
						writeText(aliasContent.trimIndent())
					}
					val cachedAlias = CachedFile(aliasFile, "bpm_alias", aliasFile.name, Date(), "ha", emptyList())
					add(MidiAliasFileParser(cachedAlias).parse())
				}
				fragments.forEach { [name, content] ->
					val fragFile = File.createTempFile("test_bpm_frag_$name", ".txt").apply {
						deleteOnExit()
						writeText("{fragment: $name}\n${content.trimIndent()}")
					}
					val cachedFrag = CachedFile(fragFile, "frag_$name", fragFile.name, Date(), "hf_$name", emptyList())
					add(FragmentFileParser(cachedFrag).parse())
				}
			}
			val songFile = File.createTempFile("test_bpm_placeholder", ".txt").apply {
				deleteOnExit()
				writeText(songText.trimIndent())
			}
			TestUtils.parseSong(songFile, variation = variation)
		} finally {
			Cache.cachedCloudItems = previousCollection
		}
	}

	private fun textLines(song: Song): List<String> =
		song.lines.filterIsInstance<TextLine>().map { it.text }

	@Test
	fun testWholeAndFractionalBpmValues() {
		val [wholeSong, wholeErrors] = parseSong(
			"""
			{title: Whole BPM}
			{bpm: 120}
			Tempo is [[bpm]] / [[BPM]] / [[bpmInteger]] / [[BPMINTEGER]]
			"""
		)
		assertTrue(wholeErrors.isEmpty(), "Unexpected errors: $wholeErrors")
		assertEquals(listOf("Tempo is 120 / 120 / 120 / 120"), textLines(wholeSong))

		val [roundUpSong, roundUpErrors] = parseSong(
			"""
			{title: Fractional Round Up BPM}
			{bpm: 123.6}
			Tempo is [[bpm]] / [[bpmInteger]]
			"""
		)
		assertTrue(roundUpErrors.isEmpty(), "Unexpected errors: $roundUpErrors")
		assertEquals(listOf("Tempo is 123.6 / 124"), textLines(roundUpSong))

		val [roundDownSong, roundDownErrors] = parseSong(
			"""
			{title: Fractional Round Down BPM}
			{bpm: 123.4}
			Tempo is [[bpm]] / [[bpmInteger]]
			"""
		)
		assertTrue(roundDownErrors.isEmpty(), "Unexpected errors: $roundDownErrors")
		assertEquals(listOf("Tempo is 123.4 / 123"), textLines(roundDownSong))

		val [trailingZeroSong, trailingErrors] = parseSong(
			"""
			{title: Trailing Zero BPM}
			{bpm: 120.50}
			Tempo is [[bpm]] / [[bpmInteger]]
			"""
		)
		assertTrue(trailingErrors.isEmpty(), "Unexpected errors: $trailingErrors")
		assertEquals(listOf("Tempo is 120.5 / 121"), textLines(trailingZeroSong))
	}

	@Test
	fun testNoBpmDefaultsToZero() {
		val [song, errors] = parseSong(
			"""
			{title: Manual Song}
			Tempo is [[bpm]] / [[bpm?]] / [[bpmInteger]] / [[bpmInteger?]]
			"""
		)
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		assertEquals(listOf("Tempo is 0 / 0 / 0 / 0"), textLines(song))
	}

	@Test
	fun testBpmPlaceholderBeforeTagAndUnchangedByMidSongBpmChange() {
		val [song, errors] = parseSong(
			"""
			{title: Initial BPM Test}
			{c: Intro [[bpm]] ([[bpmInteger]])}
			{bpm: 120.4}
			Line one [[bpm]] / [[bpmInteger]]
			{bpm: 150}
			Line two [[bpm]] / [[bpmInteger]]
			"""
		)
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		assertEquals(listOf("Line one 120.4 / 120", "Line two 120.4 / 120"), textLines(song))
	}

	@Test
	fun testPerVariationBpm() {
		val songText = """
			{title: Variation BPM Test}
			{variations: Fast, Slow, Acoustic}
			{varstart: Fast}
			{bpm: 160}
			{varend}
			{varstart: Slow}
			{bpm: 82.5}
			{varend}
			Tempo is [[bpm]] / [[bpmInteger]]
		"""
		val [fastSong, fastErrors] = parseSong(songText, variation = "Fast")
		assertTrue(fastErrors.isEmpty(), "Unexpected errors: $fastErrors")
		assertEquals(listOf("Tempo is 160 / 160"), textLines(fastSong))

		val [slowSong, slowErrors] = parseSong(songText, variation = "Slow")
		assertTrue(slowErrors.isEmpty(), "Unexpected errors: $slowErrors")
		assertEquals(listOf("Tempo is 82.5 / 83"), textLines(slowSong))

		val [acousticSong, acousticErrors] = parseSong(songText, variation = "Acoustic")
		assertTrue(acousticErrors.isEmpty(), "Unexpected errors: $acousticErrors")
		assertEquals(listOf("Tempo is 0 / 0"), textLines(acousticSong))
	}

	@Test
	fun testBpmIntegerWithMidiAliasExpressionOnFractionalBpm() {
		val aliasContent = """
			{midi_aliases: Tempo}
			{midi_alias: set_tempo}
			{midi_control_change:30,(?1 - 50) >> 7}
			{midi_control_change:31,(?1 - 50) & 7Fh}
		"""
		val [song, errors] = parseSong(
			"""
			{title: MIDI BPM Test}
			{set_tempo: [[bpmInteger]]}
			{bpm: 160.6}
			Line one
			""",
			aliasContent = aliasContent
		)
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		// round(160.6) = 161; 161 - 50 = 111 -> MSB=0, LSB=111
		assertEquals(
			listOf(listOf(0xB0.toByte(), 30, 0), listOf(0xB0.toByte(), 31, 111)),
			song.initialMidiMessages.map { it.bytes.toList() }
		)
	}

	@Test
	fun testBpmVariablesAreReservedNames() {
		for (reserved in listOf("bpm", "bpmInteger")) {
			val [_, errors] = parseSong(
				"""
				{title: Reserved BPM Test}
				{var: $reserved, 120}
				Line one
				"""
			)
			assertTrue(errors.isNotEmpty(), "Expected reserved variable name error for {var: $reserved, ...}")
		}
	}

	@Test
	fun testBpmInIncludeFragmentAndDependencyDiscovery() {
		val previousCollection = Cache.cachedCloudItems
		try {
			val fragFile = File.createTempFile("test_bpm_frag_129", ".txt").apply {
				deleteOnExit()
				writeText("{fragment: TempoFrag_129}\nIncluded at 129 BPM")
			}
			val cachedFrag = CachedFile(fragFile, "frag_129", fragFile.name, Date(), "h_129", emptyList())
			val parsedFrag: FragmentFile = FragmentFileParser(cachedFrag).parse()

			val collection = CachedCloudCollection().apply {
				add(defaultAliasFile)
				add(parsedFrag)
			}
			Cache.cachedCloudItems = collection

			val songFile = File.createTempFile("test_bpm_include_song", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{title: Include BPM Test}
					{include: TempoFrag_[[bpmInteger]]}
					{bpm: 128.6}
					Main line
					""".trimIndent()
				)
			}
			val cachedSong = CachedFile(songFile, "song_bpm_inc", songFile.name, Date(), "hs", emptyList())
			val parsedSongFile = SongInfoParser(cachedSong).parse()
			assertTrue(parsedSongFile.errors.isEmpty(), "Unexpected SongInfo errors: ${parsedSongFile.errors}")
			collection.add(parsedSongFile)

			val referencedFragments = collection.getReferencedFragmentFiles(parsedSongFile)
			assertEquals(listOf("TempoFrag_129"), referencedFragments.map { it.fragmentName })

			val [song, errors] = TestUtils.parseSong(songFile)
			assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
			assertEquals(listOf("Included at 129 BPM", "Main line"), textLines(song))
		} finally {
			Cache.cachedCloudItems = previousCollection
		}
	}
}
