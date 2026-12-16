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
import com.stevenfrew.beatprompter.song.event.CommentEvent
import com.stevenfrew.beatprompter.song.event.LinkedEvent
import com.stevenfrew.beatprompter.song.event.MidiEvent
import com.stevenfrew.beatprompter.song.line.TextLine
import java.io.File
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestVariationPlaceholder {
	init {
		TestUtils.init()
	}

	private fun tempSongFile(name: String, content: String): File =
		File.createTempFile(name, ".txt").apply {
			deleteOnExit()
			writeText(content.trimIndent())
		}

	private fun createMidiAliasFile(id: String, content: String): MidiAliasFile {
		val tempFile = tempSongFile("test_midi_alias_$id", content)
		val cachedFile = CachedFile(tempFile, id, tempFile.name, Date(), "hash_$id", emptyList())
		return MidiAliasFileParser(cachedFile).parse()
	}

	private fun createFragmentFile(name: String, content: String): FragmentFile {
		val tempFile = tempSongFile("test_fragment_$name", content)
		val cachedFile = CachedFile(tempFile, "frag_$name", "$name.txt", Date(), "hash_$name", emptyList())
		return FragmentFileParser(cachedFile).parse()
	}

	private fun <T> withCloudCollection(
		aliasFiles: List<MidiAliasFile> = emptyList(),
		fragments: List<FragmentFile> = emptyList(),
		block: () -> T
	): T {
		val previous = Cache.cachedCloudItems
		return try {
			Cache.cachedCloudItems = CachedCloudCollection().apply {
				aliasFiles.forEach { add(it) }
				fragments.forEach { add(it) }
			}
			block()
		} finally {
			Cache.cachedCloudItems = previous
		}
	}

	private fun parseInfoErrors(name: String, content: String): List<ContentParsingError> {
		val file = tempSongFile(name, content)
		val cachedFile = CachedFile(file, name, file.name, Date(), "hash_$name", emptyList())
		return SongInfoParser(cachedFile).parse().errors
	}

	private fun collectMidiEvents(song: Song): List<MidiEvent> {
		val result = mutableListOf<MidiEvent>()
		var node: LinkedEvent? = song.currentEvent
		while (node != null) {
			if (node.event is MidiEvent)
				result.add(node.event)
			node = node.nextEvent
		}
		return result
	}

	private fun collectCommentEvents(song: Song): List<CommentEvent> {
		val result = mutableListOf<CommentEvent>()
		var node: LinkedEvent? = song.currentEvent
		while (node != null) {
			if (node.event is CommentEvent)
				result.add(node.event)
			node = node.nextEvent
		}
		return result
	}

	@Test
	fun testVariationPlaceholderInMidiAliasTags() {
		val aliases = createMidiAliasFile(
			"var_aliases",
			"""
			{midi_aliases: Rig}
			{midi_alias: ConfigureDeviceForBand}
			{midi_send: 0xC0, 1}
			{midi_alias: ConfigureDeviceForAcoustic}
			{midi_send: 0xC0, 2}
			"""
		)
		val songFile = tempSongFile(
			"test_var_midi",
			"""
			{title: Variation MIDI Song}
			{variations: Band, Acoustic}
			{ConfigureDeviceFor[[variation]]}
			Verse line 1
			{ConfigureDeviceFor[[variation]]}
			Verse line 2
			"""
		)
		withCloudCollection(aliasFiles = listOf(aliases)) {
			val [bandSong, bandErrors] = TestUtils.parseSong(songFile, variation = "Band")
			assertTrue(bandErrors.isEmpty(), "Unexpected Band errors: $bandErrors")
			assertEquals(1, bandSong.initialMidiMessages.size)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 1), bandSong.initialMidiMessages.first().bytes)
			val bandMidiEvents = collectMidiEvents(bandSong)
			assertEquals(1, bandMidiEvents.size)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 1), bandMidiEvents.first().messages.first().bytes)

			val [acousticSong, acousticErrors] = TestUtils.parseSong(songFile, variation = "Acoustic")
			assertTrue(acousticErrors.isEmpty(), "Unexpected Acoustic errors: $acousticErrors")
			assertEquals(1, acousticSong.initialMidiMessages.size)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 2), acousticSong.initialMidiMessages.first().bytes)
			val acousticMidiEvents = collectMidiEvents(acousticSong)
			assertEquals(1, acousticMidiEvents.size)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 2), acousticMidiEvents.first().messages.first().bytes)
		}
	}

	@Test
	fun testVariationPlaceholderInActivateMidiAliasesAndCommentsAndLyrics() {
		val bandSet = createMidiAliasFile(
			"band_set",
			"""
			{midi_aliases: Band, false}
			{midi_alias: BandPing}
			{midi_send: 0xB0, 10, 1}
			"""
		)
		val acousticSet = createMidiAliasFile(
			"acoustic_set",
			"""
			{midi_aliases: Acoustic, false}
			{midi_alias: AcousticPing}
			{midi_send: 0xB0, 10, 2}
			"""
		)
		val songFile = tempSongFile(
			"test_var_playback",
			"""
			{title: Variation Playback Song}
			{variations: Band, Acoustic}
			{activate_midi_aliases: [[variation]]}
			{c: Startup [[variation]]}
			Playing [[variation]]
			[[variation]]
			{c: Mid [[variation]]}
			{AcousticPing}
			Last line
			"""
		)
		withCloudCollection(aliasFiles = listOf(bandSet, acousticSet)) {
			val [acousticSong, errors] = TestUtils.parseSong(
				songFile,
				variation = "Acoustic",
				songFileValidator = { info ->
					assertTrue(info.errors.isEmpty(), "Unexpected SongInfo errors: ${info.errors}")
					assertTrue(info.chords.isEmpty(), "[[variation]] in lyrics must not be parsed as a chord: ${info.chords}")
					// 3 lyric lines * 4 default bpl = 12 bars
					assertEquals(12, info.getBars("Acoustic"))
				}
			)
			assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
			assertTrue(acousticSong.activeMidiAliasSets.any { it.name == "Acoustic" })
			assertEquals(
				listOf("Playing Acoustic", "Acoustic", "Last line"),
				acousticSong.lines.filterIsInstance<TextLine>().map { it.text }
			)
			assertEquals(listOf("Mid Acoustic"), collectCommentEvents(acousticSong).map { it.comment.text })
			val midiEvents = collectMidiEvents(acousticSong)
			assertEquals(1, midiEvents.size)
			assertContentEquals(byteArrayOf(0xB0.toByte(), 10, 2), midiEvents.first().messages.first().bytes)
		}
	}

	@Test
	fun testVariationPlaceholderResolvesToDefaultWhenNoVariationsDefined() {
		val songFile = tempSongFile(
			"test_var_default",
			"""
			{title: No Variations Song}
			Mode is [[variation]]
			"""
		)
		val [song, errors] = TestUtils.parseSong(songFile)
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		val defaultVariation = BeatPrompter.appResources.getString(R.string.defaultVariationName)
		assertEquals(
			listOf("Mode is $defaultVariation"),
			song.lines.filterIsInstance<TextLine>().map { it.text }
		)
	}

	@Test
	fun testVariationPlaceholderViaVariableAndFragmentParameter() {
		val aliases = createMidiAliasFile(
			"var_frag_aliases",
			"""
			{midi_aliases: Rig}
			{midi_alias: ConfigureDeviceForSolo}
			{midi_send: 0xC0, 7}
			"""
		)
		val setupFrag = createFragmentFile(
			"Setup",
			"""
			{fragment: Setup}
			{ConfigureDeviceFor[[%1]]}
			"""
		)
		val songFile = tempSongFile(
			"test_var_via_var_and_frag",
			"""
			{title: Var And Frag Song}
			{variations: Band, Solo}
			{var: cmd, ConfigureDeviceFor[[variation]]}
			{include: Setup, [[variation]]}
			Line 1
			{[[cmd]]}
			Line 2
			"""
		)
		withCloudCollection(aliasFiles = listOf(aliases), fragments = listOf(setupFrag)) {
			val [song, errors] = TestUtils.parseSong(songFile, variation = "Solo")
			assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
			assertEquals(1, song.initialMidiMessages.size)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 7), song.initialMidiMessages.first().bytes)
			val midiEvents = collectMidiEvents(song)
			assertEquals(1, midiEvents.size)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 7), midiEvents.first().messages.first().bytes)
		}
	}

	@Test
	fun testVariationPlaceholderDisallowedInInfoAndMetadataTags() {
		val errors = parseInfoErrors(
			"test_var_disallowed_tags",
			"""
			{title: Disallowed Variation Placeholder}
			{variations: Band, Solo}
			{include: [[variation]]_intro}
			{audio: [[symtitle]]_[[variation]].mp3}
			{image: [[variation]].png?}
			{key: [[variation]]}
			{varstart: [[variation]]}
			{varend}
			[G[[variation]]]Lyrics
			"""
		)
		val tagErrorCount = errors.count {
			it.message.contains("${R.string.variation_placeholder_not_allowed_in_tag}")
		}
		val chordErrorCount = errors.count {
			it.message.contains("${R.string.variation_placeholder_not_allowed_in_chord}")
		}
		assertEquals(5, tagErrorCount, "Expected 5 disallowed-in-tag errors, got: $errors")
		assertEquals(1, chordErrorCount, "Expected 1 disallowed-in-chord error, got: $errors")
	}

	@Test
	fun testVariationPlaceholderDisallowedWhenPassedViaFragmentIntoAudioTag() {
		val badFrag = createFragmentFile(
			"BadAudio",
			"""
			{fragment: BadAudio}
			{audio: [[%1]].mp3}
			"""
		)
		withCloudCollection(fragments = listOf(badFrag)) {
			val errors = parseInfoErrors(
				"test_var_frag_audio",
				"""
				{title: Bad Frag Audio}
				{variations: Band, Solo}
				{include: BadAudio, [[variation]]}
				Lyrics
				"""
			)
			assertTrue(
				errors.any { it.message.contains("${R.string.variation_placeholder_not_allowed_in_tag}") },
				"Expected variation_placeholder_not_allowed_in_tag error, got: $errors"
			)
		}
	}

	@Test
	fun testExplicitVariationVariableOverridesBuiltIn() {
		val songFile = tempSongFile(
			"test_var_override",
			"""
			{title: Override Variation Var}
			{variations: Band, Solo}
			{var: variation, Custom}
			Playing [[variation]]
			"""
		)
		val [song, errors] = TestUtils.parseSong(songFile, variation = "Solo")
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		assertEquals(
			listOf("Playing Custom"),
			song.lines.filterIsInstance<TextLine>().map { it.text }
		)
	}

	@Test
	fun testOptionalMidiDirectivesWithSymtitleAndVariation() {
		val aliases = createMidiAliasFile(
			"opt_midi_aliases",
			"""
			{midi_aliases: Rig}
			{midi_alias: MySong}
			{midi_send: 0xC0, 10}
			{midi_alias: MySong_Acoustic}
			{midi_send: 0xC0, 20}
			{midi_alias: ParamAlias}
			{midi_send: 0xB0, ?1, ?2}
			{midi_alias: RecursiveWithOptional}
			{MissingRecursiveSubAlias?}
			{MySong}
			"""
		)
		val songFile = tempSongFile(
			"test_optional_midi",
			"""
			{title: My Song}
			{variations: Band, Acoustic}
			{[[symtitle]]_[[variation]]?}
			{[[symtitle]]?}
			{NonExistentStartup?;+100}
			Line 1
			{NonExistentMidSong?}
			{ParamAlias?: 16, 127;+50}
			{ParamAlias?: 16}
			{RecursiveWithOptional}
			Line 2
			"""
		)
		withCloudCollection(aliasFiles = listOf(aliases)) {
			// Band: MySong_Band does NOT exist (silently skipped), MySong DOES exist
			val [bandSong, bandErrors] = TestUtils.parseSong(songFile, variation = "Band")
			assertTrue(bandErrors.isEmpty(), "Unexpected Band errors: $bandErrors")
			assertEquals(1, bandSong.initialMidiMessages.size)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 10), bandSong.initialMidiMessages.first().bytes)
			val bandMidEvents = collectMidiEvents(bandSong)
			// Only RecursiveWithOptional (offset 0) + ParamAlias (offset +50ms) should produce MidiEvents (no empty events)
			assertEquals(2, bandMidEvents.size)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 10), bandMidEvents[0].messages.first().bytes)
			assertContentEquals(byteArrayOf(0xB0.toByte(), 16, 127), bandMidEvents[1].messages.first().bytes)
			assertTrue(bandMidEvents[1].eventTime > bandMidEvents[0].eventTime)

			// Acoustic: BOTH MySong_Acoustic and MySong exist
			val [acousticSong, acousticErrors] = TestUtils.parseSong(songFile, variation = "Acoustic")
			assertTrue(acousticErrors.isEmpty(), "Unexpected Acoustic errors: $acousticErrors")
			assertEquals(2, acousticSong.initialMidiMessages.size)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 20), acousticSong.initialMidiMessages[0].bytes)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 10), acousticSong.initialMidiMessages[1].bytes)
		}
	}

	@Test
	fun testMidiAliasNameCannotEndWithQuestionMark() {
		val aliasFile = createMidiAliasFile(
			"bad_alias_name",
			"""
			{midi_aliases: BadSet}
			{midi_alias: InvalidName?}
			{midi_send: 0xC0, 1}
			"""
		)
		assertTrue(
			aliasFile.errors.any {
				it.message.contains("${R.string.midi_alias_name_cannot_end_with_question_mark}")
			},
			"Expected midi_alias_name_cannot_end_with_question_mark error, got: ${aliasFile.errors}"
		)
	}
}
