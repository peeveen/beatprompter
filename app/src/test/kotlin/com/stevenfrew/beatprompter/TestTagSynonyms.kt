package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.parse.IgnoreTags
import com.stevenfrew.beatprompter.cache.parse.MidiAliasFileParser
import com.stevenfrew.beatprompter.cache.parse.MidiCommandPaletteFileParser
import com.stevenfrew.beatprompter.cache.parse.ParseTags
import com.stevenfrew.beatprompter.cache.parse.SetListFileParser
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.cache.parse.SongParser
import com.stevenfrew.beatprompter.cache.parse.tag.Tag
import com.stevenfrew.beatprompter.cache.parse.tag.TagName
import com.stevenfrew.beatprompter.cache.parse.tag.song.LegacyTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.MidiEventTag
import com.stevenfrew.beatprompter.song.line.TextLine
import java.io.File
import java.util.Date
import kotlin.reflect.KClass
import kotlin.reflect.full.findAnnotations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestTagSynonyms {
	init {
		TestUtils.init()
	}

	@Test
	fun testAllUnderscoredTagNamesHaveNonUnderscoredSynonyms() {
		val parsers = listOf(
			SongParser::class,
			SongInfoParser::class,
			MidiAliasFileParser::class,
			MidiCommandPaletteFileParser::class,
			SetListFileParser::class
		)

		val allTagClasses: Set<KClass<out Tag>> = parsers.flatMap { parserClass ->
			val parsed = parserClass.findAnnotations<ParseTags>().flatMap { it.tagClasses.toList() }
			val ignored = parserClass.findAnnotations<IgnoreTags>().flatMap { it.tagClasses.toList() }
			parsed + ignored
		}.toSet() - LegacyTag::class

		assertTrue(allTagClasses.isNotEmpty(), "Expected to find tag classes via parser annotations")

		for (tagClass in allTagClasses) {
			val names = tagClass.findAnnotations<TagName>().flatMap { it.names.toList() }
			assertEquals(
				names.size,
				names.toSet().size,
				"Duplicate @TagName entries found on ${tagClass.simpleName}: $names"
			)

			val nameSet = names.toSet()
			for (name in names) {
				if (name.contains('_')) {
					val nonUnderscored = name.replace("_", "")
					assertTrue(
						nameSet.contains(nonUnderscored),
						"${tagClass.simpleName} defines underscored tag '$name' without non-underscored synonym '$nonUnderscored'"
					)
				}
			}
		}
	}

	@Test
	fun testSongTagUnderscoredAndNonUnderscoredSynonymsParseWithoutErrors() {
		val songText = """
			{title: Tag Synonym Test}
			{manualtranspose: 2}
			{beats_per_minute: 120}
			{beats_per_bar: 4}
			{bars_per_line: 2}
			{count_in: 1}
			{scroll_beat: 2}
			{variations: Main, Alt}
			{music_path: none}{music_path: none}
			{commentbox: Box comment}
			{commentitalic: Italic comment}
			{commentbox@Alice: Alice box comment}
			{commentitalic@Bob: Bob italic comment}
			{beat_start}First line
			{var_start: Main}
			Main only line
			{var_end}
			{varx_start: Alt}
			Not alt line
			{varx_end}
			{varx_start: Alt}
			Not alt stop line
			{varx_stop}
			{varex_start: Alt}
			Also not alt line
			{varex_end}
			{varex_start: Alt}
			Also not alt stop line
			{varex_stop}
			{var_start: Main}
			Main stop line
			{var_stop}
			{startoftab}
			e|---0---|
			B|---1---|
			G|---0---|
			D|---2---|
			A|---3---|
			E|-------|
			{endoftab}
			{beat_stop}Manual line
		"""
		val tempFile = File.createTempFile("test_song_synonyms", ".txt").apply {
			deleteOnExit()
			writeText(songText.trimIndent())
		}

		var parsedCapo = -1
		val [song, errors] = TestUtils.parseSong(
			tempFile,
			variation = "Main",
			songFileValidator = { songFile ->
				parsedCapo = songFile.capo
			}
		)

		assertTrue(errors.isEmpty(), "Expected no parsing errors, got: ${errors.map { it.message }}")
		assertEquals(2, parsedCapo)
		assertTrue(song.mixedMode, "Expected mixed mode from beat_start and beat_stop")

		val textLines = song.lines.filterIsInstance<TextLine>().map { it.text }
		assertTrue(textLines.contains("First line"))
		assertTrue(textLines.contains("Main only line"))
		assertTrue(textLines.contains("Not alt line"))
		assertTrue(textLines.contains("Also not alt line"))
		assertTrue(textLines.contains("Main stop line"))
		assertTrue(textLines.contains("Manual line"))

		val startScreenTexts = song.startScreenStrings.map { it.text }
		assertTrue(startScreenTexts.contains("Box comment"))
		assertTrue(startScreenTexts.contains("Italic comment"))
	}

	@Test
	fun testScrollBeatSbSynonymMatchesScrollBeat() {
		fun parseWithTag(tag: String) = TestUtils.parseSong(
			File.createTempFile("test_sb_$tag", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{title: ScrollBeat Synonym Test}
					{bpm: 120}
					{bpb: 4}
					{bpl: 1}
					{$tag: 2}Line one
					Line two
					""".trimIndent()
				)
			}
		)

		val [expectedSong, expectedErrors] = parseWithTag("scrollbeat")
		val [sbSong, sbErrors] = parseWithTag("sb")
		assertTrue(expectedErrors.isEmpty(), "Expected no errors, got: ${expectedErrors.map { it.message }}")
		assertTrue(sbErrors.isEmpty(), "Expected no errors for {sb}, got: ${sbErrors.map { it.message }}")
		assertEquals(
			expectedSong.lines.map { it.lineTime },
			sbSong.lines.map { it.lineTime }
		)
	}

	@Test
	fun testMidiAliasFileNonUnderscoredTagsParseWithoutErrors() {
		val aliasFileContent = """
			{midialiases: TestAliases, true}
			{midichannel: 3}

			{midialias: start_cmd, Start Command}
			{withmidistart}
			{withmidicontinue}
			{withmidistop}
			{midiinit: 5}
			{midisend: 0xC_, 10}
		"""
		val tempFile = File.createTempFile("test_midi_alias_synonyms", ".txt").apply {
			deleteOnExit()
			writeText(aliasFileContent.trimIndent())
		}
		val cachedFile = CachedFile(
			tempFile,
			tempFile.path,
			tempFile.name,
			Date(tempFile.lastModified()),
			"testHash",
			listOf(tempFile.parent ?: "")
		)
		val parser = MidiAliasFileParser(cachedFile)
		val midiAliasFile = parser.parse()

		assertTrue(
			midiAliasFile.errors.isEmpty(),
			"Expected no parsing errors, got: ${midiAliasFile.errors.map { it.message }}"
		)
		assertEquals("TestAliases", midiAliasFile.aliasSet.name)
		assertEquals(1, midiAliasFile.aliasSet.aliases.size)

		val alias = midiAliasFile.aliasSet.aliases.first()
		assertEquals("start_cmd", alias.name)
		assertEquals("Start Command", alias.commandName)
		assertTrue(alias.withMidiStart)
		assertTrue(alias.withMidiContinue)
		assertTrue(alias.withMidiStop)
		assertTrue(alias.withSongLoad)
		assertEquals(5, alias.withSongLoadOrder)
	}

	@Test
	fun testDefaultMidiAliasesUnderscoredAndNonUnderscoredResolveIdentically() {
		val assetsFile = File("src/main/assets/default_midi_aliases.txt")
		assertTrue(assetsFile.exists(), "Expected default_midi_aliases.txt at ${assetsFile.absolutePath}")

		val cachedFile = CachedFile(
			assetsFile,
			assetsFile.path,
			assetsFile.name,
			Date(assetsFile.lastModified()),
			"defaultMidiAliasesHash",
			listOf(assetsFile.parent ?: "")
		)
		val parsedDefaults = MidiAliasFileParser(cachedFile).parse()
		assertTrue(
			parsedDefaults.errors.isEmpty(),
			"Expected no errors in default_midi_aliases.txt, got: ${parsedDefaults.errors.map { it.message }}"
		)
		val aliasSets = listOf(parsedDefaults.aliasSet)

		val pairsToVerify = listOf(
			Triple("midi_start", "midistart", ""),
			Triple("midi_continue", "midicontinue", ""),
			Triple("midi_stop", "midistop", ""),
			Triple("midi_song_select", "midisongselect", "5"),
			Triple("midi_control_change", "midicontrolchange", "16, 127, #3"),
			Triple("midi_msb_bank_select", "midimsbbankselect", "2, #4"),
			Triple("midi_lsb_bank_select", "midilsbbankselect", "7, #4"),
			Triple("midi_program_change", "midiprogramchange", "12, #2"),
			Triple("midi_program_change", "midiprogramchange", "12, 1, #2"),
			Triple("midi_program_change", "midiprogramchange", "12, 1, 3, #2")
		)

		for ([underscored, nonUnderscored, value] in pairsToVerify) {
			val expected = MidiEventTag.parseMIDIEvent(underscored, value, 1, aliasSets).first.flatMap { it.messages }
			val actual = MidiEventTag.parseMIDIEvent(nonUnderscored, value, 1, aliasSets).first.flatMap { it.messages }
			assertEquals(
				expected.map { it.bytes.toList() },
				actual.map { it.bytes.toList() },
				"Expected '$nonUnderscored:$value' to match '$underscored:$value'"
			)
		}

		assertTrue(MidiEventTag.isMidiSendTag("midi_send"))
		assertTrue(MidiEventTag.isMidiSendTag("midisend"))
		assertTrue(MidiEventTag.isMidiSendTag("MIDISEND"))
	}
}
