package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.Cache
import com.stevenfrew.beatprompter.cache.CachedCloudCollection
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.MidiAliasFile
import com.stevenfrew.beatprompter.cache.MidiCommandPaletteFile
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.MidiAliasFileParser
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.song.MidiEventTag
import com.stevenfrew.beatprompter.song.Song
import java.io.File
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TestWildcardMidiAlias {
	init {
		TestUtils.init()
	}

	private fun createMidiAliasFile(id: String, content: String): MidiAliasFile {
		val tempFile = File.createTempFile("test_wildcard_alias_$id", ".txt").apply {
			deleteOnExit()
			writeText(content.trimIndent())
		}
		val cachedFile = CachedFile(tempFile, id, tempFile.name, Date(), "hash_$id", emptyList())
		return MidiAliasFileParser(cachedFile).parse()
	}

	private fun parseSongWithAliases(
		aliasFiles: List<MidiAliasFile>,
		songText: String,
		variation: String? = null
	): Pair<Song, List<ContentParsingError>> {
		val previousCollection = Cache.cachedCloudItems
		return try {
			Cache.cachedCloudItems = CachedCloudCollection().apply {
				aliasFiles.forEach { add(it) }
			}
			val songFile = File.createTempFile("test_wildcard_song", ".txt").apply {
				deleteOnExit()
				writeText(songText.trimIndent())
			}
			TestUtils.parseSong(songFile, variation = variation)
		} finally {
			Cache.cachedCloudItems = previousCollection
		}
	}

	private fun resolveAllBytes(aliasFiles: List<MidiAliasFile>, name: String, value: String = ""): List<List<Byte>> =
		MidiEventTag.parseMIDIEvent(name, value, 1, aliasFiles.map { it.aliasSet })
			.first
			.flatMap { it.messages }
			.map { it.bytes.toList() }

	private fun resolveFirstBytes(aliasFiles: List<MidiAliasFile>, name: String, value: String = ""): ByteArray =
		MidiEventTag.parseMIDIEvent(name, value, 1, aliasFiles.map { it.aliasSet })
			.first
			.flatMap { it.messages }
			.single().bytes

	@Test
	fun testWildcardMatchesVariationsAndExactMatchWinsRegardlessOfOrder() {
		val aliases = createMidiAliasFile(
			"songs",
			"""
			{midi_aliases: Songs}
			{midi_alias: MySong_*}
			{midi_send: 0xC0, 10}
			{midi_alias: *_Acoustic}
			{midi_send: 0xC0, 15}
			{midi_alias: MySong_Acoustic}
			{midi_send: 0xC0, 20}
			"""
		)
		assertTrue(aliases.errors.isEmpty(), "Unexpected errors: ${aliases.errors}")

		val songText = """
			{title: My Song}
			{variations: Live, Acoustic, Band}
			{[[symtitle]]_[[variation]]}
			Line one
		"""

		val [liveSong, liveErrors] = parseSongWithAliases(listOf(aliases), songText, variation = "Live")
		assertTrue(liveErrors.isEmpty(), "Unexpected errors: $liveErrors")
		assertContentEquals(byteArrayOf(0xC0.toByte(), 10), liveSong.initialMidiMessages.single().bytes)

		val [bandSong, bandErrors] = parseSongWithAliases(listOf(aliases), songText, variation = "Band")
		assertTrue(bandErrors.isEmpty(), "Unexpected errors: $bandErrors")
		assertContentEquals(byteArrayOf(0xC0.toByte(), 10), bandSong.initialMidiMessages.single().bytes)

		// Exact match overrides all wildcards (both MySong_* and *_Acoustic)
		val [acousticSong, acousticErrors] = parseSongWithAliases(listOf(aliases), songText, variation = "Acoustic")
		assertTrue(acousticErrors.isEmpty(), "Unexpected errors: $acousticErrors")
		assertContentEquals(byteArrayOf(0xC0.toByte(), 20), acousticSong.initialMidiMessages.single().bytes)
	}

	@Test
	fun testExactMatchInLaterAliasSetBeatsWildcardInEarlierAliasSet() {
		val wildcardSet = createMidiAliasFile(
			"wild",
			"""
			{midi_aliases: WildSet}
			{midi_alias: Song_*}
			{midi_send: 0xC0, 1}
			"""
		)
		val exactSet = createMidiAliasFile(
			"exact",
			"""
			{midi_aliases: ExactSet}
			{midi_alias: Song_Solo}
			{midi_send: 0xC0, 2}
			"""
		)
		assertContentEquals(
			byteArrayOf(0xC0.toByte(), 2),
			resolveFirstBytes(listOf(wildcardSet, exactSet), "Song_Solo")
		)
		assertContentEquals(
			byteArrayOf(0xC0.toByte(), 1),
			resolveFirstBytes(listOf(wildcardSet, exactSet), "Song_Full")
		)
	}

	@Test
	fun testMultipleMatchingWildcardsSendAllMessagesAndEscapeRegexMetacharacters() {
		val aliases = createMidiAliasFile(
			"multi",
			"""
			{midi_aliases: Multi}
			{midi_alias: *_Live}
			{midi_send: 0xC0, 1}
			{midi_alias: Song.Name_*}
			{midi_send: 0xC0, 2}
			{midi_alias: Song_*_Intro}
			{midi_send: 0xC0, 3}
			"""
		)
		assertTrue(aliases.errors.isEmpty(), "Unexpected errors: ${aliases.errors}")

		// Song.Name_Live matches both *_Live and Song.Name_* -> both messages sent in order
		assertEquals(
			listOf(listOf(0xC0.toByte(), 1), listOf(0xC0.toByte(), 2)),
			resolveAllBytes(listOf(aliases), "Song.Name_Live")
		)
		// Literal dot in Song.Name_* must not act as regex wildcard for SongXName_Live
		assertEquals(
			listOf(listOf(0xC0.toByte(), 1)),
			resolveAllBytes(listOf(aliases), "SongXName_Live")
		)
		// Infix wildcard matches
		assertEquals(
			listOf(listOf(0xC0.toByte(), 3)),
			resolveAllBytes(listOf(aliases), "Song_Acoustic_Intro")
		)
		// Unmatched name still throws
		assertFailsWith<MalformedTagException> {
			resolveAllBytes(listOf(aliases), "OtherSong_Acoustic")
		}
	}

	@Test
	fun testMultipleWildcardsAcrossActiveAndInactiveAliasSets() {
		val activeSet = createMidiAliasFile(
			"active",
			"""
			{midi_aliases: ActiveSet, true}
			{midi_alias: MySong_*}
			{midi_send: 0xC0, 1}
			"""
		)
		val inactiveSet = createMidiAliasFile(
			"inactive",
			"""
			{midi_aliases: InactiveSet, false}
			{midi_alias: *_Live}
			{midi_send: 0xC0, 2}
			"""
		)
		val songText = """
			{title: My Song}
			{variations: Live}
			{[[symtitle]]_[[variation]]}
			Line one
		"""
		val [song, errors] = parseSongWithAliases(listOf(activeSet, inactiveSet), songText, variation = "Live")
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		// Active wildcard still fires even though inactive wildcard also matched
		assertEquals(
			listOf(listOf(0xC0.toByte(), 1)),
			song.initialMidiMessages.map { it.bytes.toList() }
		)

		val bothActiveSongText = """
			{title: My Song}
			{variations: Live}
			{activate_midi_aliases: InactiveSet}
			{[[symtitle]]_[[variation]]}
			Line one
		"""
		val [bothSong, bothErrors] = parseSongWithAliases(listOf(activeSet, inactiveSet), bothActiveSongText, variation = "Live")
		assertTrue(bothErrors.isEmpty(), "Unexpected errors: $bothErrors")
		assertEquals(
			listOf(listOf(0xC0.toByte(), 1), listOf(0xC0.toByte(), 2)),
			bothSong.initialMidiMessages.map { it.bytes.toList() }
		)
	}

	@Test
	fun testWildcardRespectsParameterCountAndRecursiveMultiMatchAndDiamond() {
		val aliases = createMidiAliasFile(
			"params",
			"""
			{midi_aliases: Params}
			{midi_alias: SharedHelper}
			{midi_send: 0xC0, 77}
			{midi_alias: Patch_*}
			{midi_send: 0xC0, 5}
			{SharedHelper}
			{midi_alias: *_Live}
			{midi_send: 0xC0, 6}
			{SharedHelper}
			{midi_alias: Patch_*}
			{midi_send: 0xC0, ?1}
			{midi_alias: Wrapper}
			{Patch_Acoustic: 42}
			{midi_alias: MultiWrapper}
			{Patch_Live}
			"""
		)
		assertTrue(aliases.errors.isEmpty(), "Unexpected errors: ${aliases.errors}")

		// Both 0-param wildcards match Patch_Live and both invoke SharedHelper (diamond, not circular)
		assertEquals(
			listOf(
				listOf(0xC0.toByte(), 5),
				listOf(0xC0.toByte(), 77),
				listOf(0xC0.toByte(), 6),
				listOf(0xC0.toByte(), 77)
			),
			resolveAllBytes(listOf(aliases), "Patch_Live")
		)
		assertEquals(
			listOf(
				listOf(0xC0.toByte(), 5),
				listOf(0xC0.toByte(), 77),
				listOf(0xC0.toByte(), 6),
				listOf(0xC0.toByte(), 77)
			),
			resolveAllBytes(listOf(aliases), "MultiWrapper")
		)
		// 1-param call only matches the 1-param Patch_* wildcard
		assertContentEquals(byteArrayOf(0xC0.toByte(), 99), resolveFirstBytes(listOf(aliases), "Patch_Live", "99"))
		assertContentEquals(byteArrayOf(0xC0.toByte(), 42), resolveFirstBytes(listOf(aliases), "Wrapper"))
	}

	@Test
	fun testCircularWildcardReferenceThrowsCleanErrorInsteadOfStackOverflow() {
		val aliases = createMidiAliasFile(
			"cycle",
			"""
			{midi_aliases: Cycle}
			{midi_alias: Loop_*}
			{Loop_Inner}
			"""
		)
		assertTrue(aliases.errors.isEmpty(), "Unexpected errors: ${aliases.errors}")

		assertFailsWith<MalformedTagException> {
			resolveFirstBytes(listOf(aliases), "Loop_Start")
		}
	}

	@Test
	fun testBareWildcardAndWildcardCommandRejectedAndExcludedFromPalettes() {
		val bareStar = createMidiAliasFile(
			"bare1",
			"""
			{midi_aliases: Bare1}
			{midi_alias: *}
			{midi_send: 0xC0, 1}
			"""
		)
		assertTrue(bareStar.errors.isNotEmpty(), "Expected error for bare '*' alias name")
		assertTrue(bareStar.aliasSet.aliases.isEmpty())

		val multiStar = createMidiAliasFile(
			"bare2",
			"""
			{midi_aliases: Bare2}
			{midi_alias: ***}
			{midi_send: 0xC0, 1}
			"""
		)
		assertTrue(multiStar.errors.isNotEmpty(), "Expected error for '***' alias name")
		assertTrue(multiStar.aliasSet.aliases.isEmpty())

		val wildcardCommand = createMidiAliasFile(
			"cmd",
			"""
			{midi_aliases: Cmd}
			{midi_alias: Song_*, Song Command}
			{midi_send: 0xC0, 1}
			"""
		)
		assertTrue(wildcardCommand.errors.isNotEmpty(), "Expected error for wildcard alias used as MIDI command")
		assertEquals(1, wildcardCommand.aliasSet.aliases.size)
		assertNull(wildcardCommand.aliasSet.aliases.single().commandName)
		assertNull(MidiCommandPaletteFile.resolveAlias("Song_*", listOf(wildcardCommand.aliasSet)))
	}
}
