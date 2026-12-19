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
	fun testVariationPlaceholderInAudioImageAndIncludeTags() {
		val bandIntro = createFragmentFile(
			"Band_intro",
			"""
			{fragment: Band_intro}
			{key: E}
			[E]Band intro
			"""
		)
		val soloIntro = createFragmentFile(
			"Solo_intro",
			"""
			{fragment: Solo_intro}
			{key: A}
			[A]Solo intro
			"""
		)
		val audioFrag = createFragmentFile(
			"VarAudio",
			"""
			{fragment: VarAudio}
			{audio: [[symtitle]]_[[%1]].mp3}
			"""
		)
		withCloudCollection(fragments = listOf(bandIntro, soloIntro, audioFrag)) {
			val file = tempSongFile(
				"test_var_everywhere",
				"""
				{title: Var Everywhere}
				{variations: Band, Solo}
				{include: VarAudio, [[variation]]}
				{include: [[variation]]_intro}
				{image: [[variation]].png?}
				Shared line
				"""
			)
			val info = SongInfoParser(CachedFile(file, "ve1", file.name, Date(), "hve1", emptyList())).parse()
			assertTrue(info.errors.isEmpty(), "Unexpected errors: ${info.errors}")
			assertEquals(listOf("vareverywhere_band.mp3"), info.getAudioFiles("Band"))
			assertEquals(listOf("vareverywhere_solo.mp3"), info.getAudioFiles("Solo"))
			assertEquals("E", info.getKey("Band"))
			assertEquals("A", info.getKey("Solo"))
			assertEquals(listOf("Band.png", "Solo.png"), info.imageFiles)
		}
	}

	@Test
	fun testVariationPlaceholderDisallowedWhenDefiningVariations() {
		val badVarErrors = parseInfoErrors(
			"test_var_in_variations",
			"""
			{title: Circular Variations}
			{variations: [[variation]], Solo}
			Lyrics
			"""
		)
		assertTrue(
			badVarErrors.any { it.message.contains("${R.string.variation_placeholder_not_allowed_in_tag}") },
			"Expected error for [[variation]] inside {variations}, got: $badVarErrors"
		)

		val badImplicitAudioErrors = parseInfoErrors(
			"test_var_in_implicit_audio",
			"""
			{title: Circular Implicit Audio}
			{audio: [[symtitle]]_[[variation]].mp3}
			Lyrics
			"""
		)
		assertTrue(
			badImplicitAudioErrors.any { it.message.contains("${R.string.variation_placeholder_not_allowed_in_tag}") },
			"Expected error for [[variation]] inside implicit {audio}, got: $badImplicitAudioErrors"
		)
	}

	@Test
	fun testVariablesScopedPerVariationInSongInfoParser() {
		val file = tempSongFile(
			"test_var_scoped_vars",
			"""
			{title: Per Variation Vars}
			{variations: VariationName1, VariationName2}
			{varstart: VariationName1}
			{var: Blah, Value1}
			{varend}
			{varstart: VariationName2}
			{var: Blah, Value2}
			{varend}
			{audio: [[Blah]].wav}
			{image: [[Blah]].png}
			Lyrics
			"""
		)
		val info = SongInfoParser(CachedFile(file, "vsv1", file.name, Date(), "hvsv1", emptyList())).parse()
		assertTrue(info.errors.isEmpty(), "Unexpected errors: ${info.errors}")
		assertEquals(listOf("value1.wav"), info.getAudioFiles("VariationName1"))
		assertEquals(listOf("value2.wav"), info.getAudioFiles("VariationName2"))
		assertEquals(listOf("Value1.png", "Value2.png"), info.imageFiles)
	}

	@Test
	fun testVariablesDefinedInMidiDeviceSectionsCollectAllDependencies() {
		val file = tempSongFile(
			"test_midi_device_var_deps",
			"""
			{title: MIDI Device Var Deps}
			{variations: Band, Solo}
			{varstart: Band}
			{var: Base, band}
			{varend}
			{varstart: Solo}
			{var: Base, solo}
			{varend}
			{var: Suffix, default}
			{with_midi_device: Synth}
			{var: Suffix, synth}
			{end_with_midi_device}
			{without_midi_device: Synth}
			{var: AltTrack, nosynth_[[Base]]}
			{end_without_midi_device}
			{with_midi_device: Synth}
			{var: AltTrack, withsynth_[[Base]]}
			{end_with_midi_device}
			{var: Chained, [[Base]]_[[Suffix]]}
			{audio: [[Chained]].wav}
			{audio: [[AltTrack]].wav}
			{image: [[Chained]].png}
			Lyrics
			"""
		)
		val info = SongInfoParser(CachedFile(file, "mdv1", file.name, Date(), "hmdv1", emptyList())).parse()
		assertTrue(info.errors.isEmpty(), "Unexpected errors: ${info.errors}")
		assertEquals(
			listOf("band_default.wav", "band_synth.wav", "nosynth_band.wav", "withsynth_band.wav"),
			info.getAudioFiles("Band")
		)
		assertEquals(
			listOf("solo_default.wav", "solo_synth.wav", "nosynth_solo.wav", "withsynth_solo.wav"),
			info.getAudioFiles("Solo")
		)
		assertEquals(
			listOf("band_default.png", "band_synth.png", "solo_default.png", "solo_synth.png"),
			info.imageFiles
		)
		// Image line (1) + Lyrics line (1) = 2 content lines * 4 default bpl = 8 bars (not double-counted for variants)
		assertEquals(8, info.getBars("Band"))
		assertEquals(8, info.getBars("Solo"))
	}

	@Test
	fun testMidiDeviceConditionalIncludeCollectsAllDependencies() {
		val synthFrag = createFragmentFile(
			"SynthFrag",
			"""
			{fragment: SynthFrag}
			{audio: synth_backing.wav}
			{var: Banner, synth_banner}
			"""
		)
		val plainFrag = createFragmentFile(
			"PlainFrag",
			"""
			{fragment: PlainFrag}
			{audio: plain_backing.wav}
			{var: Banner, plain_banner}
			"""
		)
		withCloudCollection(fragments = listOf(synthFrag, plainFrag)) {
			val file = tempSongFile(
				"test_midi_cond_include",
				"""
				{title: MIDI Cond Include}
				{variations: Main}
				{with_midi_device: Synth}
				{var: FragName, SynthFrag}
				{end_with_midi_device}
				{without_midi_device: Synth}
				{var: FragName, PlainFrag}
				{end_without_midi_device}
				{include: [[FragName]]}
				{image: [[Banner]].png}
				Lyrics
				"""
			)
			val info = SongInfoParser(CachedFile(file, "mci1", file.name, Date(), "hmci1", emptyList())).parse()
			assertTrue(info.errors.isEmpty(), "Unexpected errors: ${info.errors}")
			assertEquals(listOf("synth_backing.wav", "plain_backing.wav"), info.getAudioFiles("Main"))
			assertEquals(listOf("synth_banner.png", "plain_banner.png"), info.imageFiles)
		}
	}

	@Test
	fun testMidiDeviceAudioVariableWithoutExplicitVariations() {
		val file = tempSongFile(
			"test_midi_audio_no_vars",
			"""
			{title: MIDI Audio No Vars}
			{with_midi_device: ABC}
			{var: x, DEF}
			{end_with_midi_device}
			{with_midi_device: XYZ}
			{var: x, MNO}
			{end_with_midi_device}
			{audio: [[x]].mp3}
			Lyrics
			"""
		)
		val info = SongInfoParser(CachedFile(file, "manv1", file.name, Date(), "hmanv1", emptyList())).parse()
		assertTrue(info.errors.isEmpty(), "Unexpected SongInfo errors: ${info.errors}")
		assertEquals(listOf("def.mp3", "mno.mp3"), info.getAudioFiles(info.defaultVariation))

		// Playback with XYZ connected (where implicit variation name in SongParser is MNO.mp3 vs SongInfo's DEF.mp3)
		val [songXyz, errorsXyz] = TestUtils.parseSong(file, connectedMidiDevices = setOf("XYZ"))
		assertTrue(errorsXyz.isEmpty(), "Unexpected SongParser errors: $errorsXyz")
		assertEquals(1, songXyz.audioEvents.size)
		assertEquals("mno.mp3", songXyz.audioEvents.first().audioFile.name)
	}

	@Test
	fun testRedefiningVariationVariableProducesError() {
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
		assertTrue(errors.isNotEmpty(), "Expected error when redefining built-in 'variation' variable")
		assertEquals(
			listOf("Playing Solo"),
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
