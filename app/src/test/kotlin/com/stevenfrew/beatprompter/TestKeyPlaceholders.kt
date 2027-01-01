package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.Cache
import com.stevenfrew.beatprompter.cache.CachedCloudCollection
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.FragmentFile
import com.stevenfrew.beatprompter.cache.MidiAliasFile
import com.stevenfrew.beatprompter.cache.parse.FragmentFileParser
import com.stevenfrew.beatprompter.cache.parse.MidiAliasFileParser
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.mock.MockPreferences
import com.stevenfrew.beatprompter.song.Song
import com.stevenfrew.beatprompter.song.event.LinkedEvent
import com.stevenfrew.beatprompter.song.event.MidiEvent
import com.stevenfrew.beatprompter.song.line.TextLine
import java.io.File
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestKeyPlaceholders {
	init {
		TestUtils.init()
	}

	private fun tempSongFile(name: String, content: String): File =
		File.createTempFile(name, ".txt").apply {
			deleteOnExit()
			writeText(content.trimIndent())
		}

	private fun createMidiAliasFile(id: String, content: String): MidiAliasFile {
		val tempFile = tempSongFile("test_key_midi_alias_$id", content)
		val cachedFile = CachedFile(tempFile, id, tempFile.name, Date(), "hash_$id", emptyList())
		return MidiAliasFileParser(cachedFile).parse()
	}

	private fun createFragmentFile(name: String, content: String): FragmentFile {
		val tempFile = tempSongFile("test_key_fragment_$name", content)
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

	private fun parseTextLines(
		name: String,
		content: String,
		variation: String? = null,
		transposeShift: Int = 0,
		connectedMidiDevices: Set<String> = emptySet()
	): Pair<List<String>, List<String>> {
		val file = tempSongFile(name, content)
		val [song, errors] = TestUtils.parseSong(
			file,
			variation = variation,
			transposeShift = transposeShift,
			connectedMidiDevices = connectedMidiDevices
		)
		return song.lines.filterIsInstance<TextLine>().map { it.text } to errors.map { it.message }
	}

	@Test
	fun testExplicitKeyVariants() {
		// Default major with sharp (A#)
		val [aSharpLines, aSharpErrors] = parseTextLines(
			"key_a_sharp",
			"""
			{title: A Sharp Song}
			{key: A#}
			[[key]]|[[keyUnicode]]|[[keyTonic]]|[[keyTonicUnicode]]|[[keyMode]]|[[keyModeName]]
			"""
		)
		assertTrue(aSharpErrors.isEmpty(), "Unexpected errors: $aSharpErrors")
		assertEquals(listOf("A#|A♯|A#|A♯||Major"), aSharpLines)

		// Minor with flat (Ebm)
		val [ebmLines, ebmErrors] = parseTextLines(
			"key_ebm",
			"""
			{title: Ebm Song}
			{key: Ebm}
			[[key]]|[[keyUnicode]]|[[keyTonic]]|[[keyTonicUnicode]]|[[keyMode]]|[[keyModeName]]
			"""
		)
		assertTrue(ebmErrors.isEmpty(), "Unexpected errors: $ebmErrors")
		assertEquals(listOf("Ebm|E♭m|Eb|E♭|m|Minor"), ebmLines)

		// Unicode input in {key} still produces ASCII for key/keyTonic and Unicode for Unicode variants
		val [unicodeInputLines, unicodeInputErrors] = parseTextLines(
			"key_unicode_input",
			"""
			{title: Unicode Input}
			{key: E♭m}
			[[key]]|[[keyUnicode]]|[[keyTonic]]|[[keyTonicUnicode]]|[[keyMode]]|[[keyModeName]]
			"""
		)
		assertTrue(unicodeInputErrors.isEmpty(), "Unexpected errors: $unicodeInputErrors")
		assertEquals(listOf("Ebm|E♭m|Eb|E♭|m|Minor"), unicodeInputLines)

		// Explicit major ("M", "maj", "major")
		for (keyDef in listOf("F#M", "F#maj", "F#major")) {
			val [majLines, majErrors] = parseTextLines(
				"key_explicit_major_$keyDef",
				"""
				{title: Explicit Major}
				{key: $keyDef}
				[[key]]|[[keyUnicode]]|[[keyTonic]]|[[keyTonicUnicode]]|[[keyMode]]|[[keyModeName]]
				"""
			)
			assertTrue(majErrors.isEmpty(), "Unexpected errors for $keyDef: $majErrors")
			assertEquals(listOf("F#M|F♯M|F#|F♯|M|Major"), majLines, "Failed for {key: $keyDef}")
		}

		// Enharmonic sharp keys preserved verbatim without collapsing to flat equivalents
		for ([keyDef, expected] in listOf(
			"F#" to "F#|F♯|F#|F♯||Major",
			"C#" to "C#|C♯|C#|C♯||Major",
			"D#m" to "D#m|D♯m|D#|D♯|m|Minor",
			"A#m" to "A#m|A♯m|A#|A♯|m|Minor",
			"Cb" to "Cb|C♭|Cb|C♭||Major"
		)) {
			val [lines, errors] = parseTextLines(
				"key_enharmonic_$keyDef",
				"""
				{title: Enharmonic}
				{key: $keyDef}
				[[key]]|[[keyUnicode]]|[[keyTonic]]|[[keyTonicUnicode]]|[[keyMode]]|[[keyModeName]]
				"""
			)
			assertTrue(errors.isEmpty(), "Unexpected errors for $keyDef: $errors")
			assertEquals(listOf(expected), lines, "Failed for {key: $keyDef}")
		}
	}

	@Test
	fun testKeyIndependentOfChordDisplayPreferences() {
		val prevPrefs = BeatPrompter.preferences
		try {
			BeatPrompter.preferences = MockPreferences(
				alwaysDisplaySharpChords = true,
				displayUnicodeAccidentals = false
			)
			val [lines, errors] = parseTextLines(
				"key_pref_independence",
				"""
				{title: Flat Key With Sharp Pref}
				{key: Ebm}
				[[key]]|[[keyUnicode]]|[[keyTonic]]|[[keyTonicUnicode]]|[[keyMode]]
				"""
			)
			assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
			assertEquals(listOf("Ebm|E♭m|Eb|E♭|m"), lines)
		} finally {
			BeatPrompter.preferences = prevPrefs
		}
	}

	@Test
	fun testInferredKeyFromChordsAndCapoIncludingForwardReferences() {
		// Inferred minor key from first chord [Ebm7], referenced in audio/comment before chords
		val minorFile = tempSongFile(
			"key_inferred_minor",
			"""
			{title: Inferred Minor}
			{audio: track_[[key]].mp3}
			{c: Intro [[keyUnicode]] ([[keyTonic]] / [[keyMode]] / [[keyModeName]])}
			[Ebm7]Line in [[key]] / [[keyUnicode]] / [[keyTonic]] / [[keyTonicUnicode]] / [[keyMode]] / [[keyModeName]]
			"""
		)
		val [minorSong, minorErrors] = TestUtils.parseSong(minorFile) { songInfo ->
			assertTrue(songInfo.errors.isEmpty(), "Unexpected SongInfo errors: ${songInfo.errors}")
			assertEquals(listOf("track_ebm.mp3"), songInfo.getAudioFiles(songInfo.defaultVariation))
		}
		assertTrue(minorErrors.isEmpty(), "Unexpected errors: $minorErrors")
		assertTrue(minorSong.startScreenStrings.any { it.text == "Intro E♭m (Eb / m / Minor)" })
		assertEquals(
			listOf("Line in Ebm / E♭m / Eb / E♭ / m / Minor"),
			minorSong.lines.filterIsInstance<TextLine>().map { it.text }
		)

		// Inferred major key from [Cmaj7] uses default major mode "" (NOT "M"), while keyModeName is "Major"
		val [maj7Lines, maj7Errors] = parseTextLines(
			"key_inferred_maj7",
			"""
			{title: Inferred Maj7}
			[Cmaj7][[key]]|[[keyTonic]]|[[keyMode]]|[[keyModeName]]
			"""
		)
		assertTrue(maj7Errors.isEmpty(), "Unexpected errors: $maj7Errors")
		assertEquals(listOf("C|C||Major"), maj7Lines)

		// Inferred key with {capo: 2}
		val [capoLines, capoErrors] = parseTextLines(
			"key_inferred_capo",
			"""
			{title: Capo Inferred}
			{capo: 2}
			[G][[key]]|[[keyTonic]]|[[keyMode]]|[[keyModeName]]
			"""
		)
		assertTrue(capoErrors.isEmpty(), "Unexpected errors: $capoErrors")
		assertEquals(listOf("A|A||Major"), capoLines)

		// Inferred key with {capo: 2} + {transpose: -2} -> sounding key remains A
		val [capoTransposeLines, capoTransposeErrors] = parseTextLines(
			"key_inferred_capo_transpose",
			"""
			{title: Capo Plus Transpose}
			{capo: 2}
			{transpose: -2}
			[A][[key]]|[[keyTonic]]|[[keyMode]]|[[keyModeName]]
			"""
		)
		assertTrue(capoTransposeErrors.isEmpty(), "Unexpected errors: $capoTransposeErrors")
		assertEquals(listOf("A|A||Major"), capoTransposeLines)
	}

	@Test
	fun testTransposeTagsAndDialogTransposeShift() {
		// Header {transpose} + mid-song {transpose} + Play Song dialog transposeShift
		val content = """
			{title: Transpose Progression}
			{key: Ebm}
			[[key]]|[[keyUnicode]]|[[keyTonic]]|[[keyTonicUnicode]]|[[keyMode]]
			{transpose: +2}
			[Ebm]After header shift: [[key]]|[[keyUnicode]]|[[keyTonic]]|[[keyTonicUnicode]]|[[keyMode]]
			{transpose: +1}
			[Ebm]After mid-song shift: [[key]]|[[keyUnicode]]|[[keyTonic]]|[[keyTonicUnicode]]|[[keyMode]]
		"""
		val [noDialogLines, noDialogErrors] = parseTextLines("key_transpose_0", content, transposeShift = 0)
		assertTrue(noDialogErrors.isEmpty(), "Unexpected errors: $noDialogErrors")
		assertEquals(
			listOf(
				"Ebm|E♭m|Eb|E♭|m",
				"After header shift: Fm|Fm|F|F|m",
				"After mid-song shift: F#m|F♯m|F#|F♯|m"
			),
			noDialogLines
		)

		val [dialogLines, dialogErrors] = parseTextLines("key_transpose_2", content, transposeShift = 2)
		assertTrue(dialogErrors.isEmpty(), "Unexpected errors: $dialogErrors")
		assertEquals(
			listOf(
				"Fm|Fm|F|F|m",
				"After header shift: Gm|Gm|G|G|m",
				"After mid-song shift: G#m|G♯m|G#|G♯|m"
			),
			dialogLines
		)

		// Target-key {transpose} + Play Song dialog transposeShift
		val targetKeyContent = """
			{title: Target Key Transpose}
			{key: G}
			{transpose: D}
			[G]After target key: [[key]]|[[keyTonic]]|[[keyMode]]|[[keyModeName]]
			{transpose: AM}
			[G]After explicit major target: [[key]]|[[keyTonic]]|[[keyMode]]|[[keyModeName]]
		"""
		val [targetLines, targetErrors] = parseTextLines("key_target_2", targetKeyContent, transposeShift = 2)
		assertTrue(targetErrors.isEmpty(), "Unexpected errors: $targetErrors")
		assertEquals(
			listOf(
				"After target key: E|E||Major",
				"After explicit major target: BM|B|M|Major"
			),
			targetLines
		)

		// {transpose} before {key} still applies to the key
		val [transposeBeforeKeyLines, transposeBeforeKeyErrors] = parseTextLines(
			"key_transpose_before_key",
			"""
			{title: Transpose Before Key}
			{transpose: +2}
			{key: A#}
			[[key]]|[[keyUnicode]]|[[keyTonic]]|[[keyTonicUnicode]]|[[keyMode]]|[[keyModeName]]
			"""
		)
		assertTrue(transposeBeforeKeyErrors.isEmpty(), "Unexpected errors: $transposeBeforeKeyErrors")
		assertEquals(listOf("C|C|C|C||Major"), transposeBeforeKeyLines)
	}

	@Test
	fun testKeyPlaceholdersInMidiAliasesAndPerVariation() {
		val aliases = createMidiAliasFile(
			"key_harmonizer",
			"""
			{midi_aliases: Harmonizer}
			{midi_alias: SetKey_G_}
			{midi_send: 0xC0, 1}
			{midi_alias: SetKey_A_}
			{midi_send: 0xC0, 2}
			{midi_alias: SetKey_Eb_m}
			{midi_send: 0xC0, 3}
			{midi_alias: SetKey_F_m}
			{midi_send: 0xC0, 4}
			"""
		)
		val songFile = tempSongFile(
			"key_midi_variation",
			"""
			{title: Harmonizer Key Song}
			{variations: Band, Acoustic}
			{varstart: Band}
			{key: G}
			{varend}
			{varstart: Acoustic}
			{key: Ebm}
			{varend}
			{SetKey_[[keyTonic]]_[[keyMode]]}
			Verse 1 in [[key]]
			{transpose: +2}
			{SetKey_[[keyTonic]]_[[keyMode]]}
			Verse 2 in [[key]]
			"""
		)
		withCloudCollection(aliasFiles = listOf(aliases)) {
			val [bandSong, bandErrors] = TestUtils.parseSong(songFile, variation = "Band")
			assertTrue(bandErrors.isEmpty(), "Unexpected Band errors: $bandErrors")
			assertEquals(1, bandSong.initialMidiMessages.size)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 1), bandSong.initialMidiMessages.first().bytes)
			val bandMidiEvents = collectMidiEvents(bandSong)
			assertEquals(1, bandMidiEvents.size)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 2), bandMidiEvents.first().messages.first().bytes)

			val [acousticSong, acousticErrors] = TestUtils.parseSong(songFile, variation = "Acoustic")
			assertTrue(acousticErrors.isEmpty(), "Unexpected Acoustic errors: $acousticErrors")
			assertEquals(1, acousticSong.initialMidiMessages.size)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 3), acousticSong.initialMidiMessages.first().bytes)
			val acousticMidiEvents = collectMidiEvents(acousticSong)
			assertEquals(1, acousticMidiEvents.size)
			assertContentEquals(byteArrayOf(0xC0.toByte(), 4), acousticMidiEvents.first().messages.first().bytes)
		}
	}

	@Test
	fun testKeyPlaceholderWithMidiDeviceConditionalTranspose() {
		val songFile = tempSongFile(
			"key_midi_device_branch",
			"""
			{title: Midi Device Key Branch}
			{key: G}
			{with_midi_device: Synth}
			{transpose: +2}
			{end_with_midi_device}
			{audio: track_[[key]].mp3}
			[G]Playing in [[key]]
			"""
		)
		val cachedFile = CachedFile(songFile, "kmdb1", songFile.name, Date(), "h1", emptyList())
		val info = SongInfoParser(cachedFile).parse()
		assertTrue(info.errors.isEmpty(), "Unexpected SongInfo errors: ${info.errors}")
		assertEquals(listOf("track_g.mp3", "track_a.mp3"), info.getAudioFiles(info.defaultVariation))

		val [withSynthLines, withSynthErrors] = parseTextLines(
			"key_midi_with_synth",
			songFile.readText(),
			connectedMidiDevices = setOf("Synth")
		)
		assertTrue(withSynthErrors.isEmpty(), "Unexpected errors: $withSynthErrors")
		assertEquals(listOf("Playing in A"), withSynthLines)

		val [withoutSynthLines, withoutSynthErrors] = parseTextLines(
			"key_midi_without_synth",
			songFile.readText(),
			connectedMidiDevices = emptySet()
		)
		assertTrue(withoutSynthErrors.isEmpty(), "Unexpected errors: $withoutSynthErrors")
		assertEquals(listOf("Playing in G"), withoutSynthLines)
	}

	@Test
	fun testNoKeyOrChordsAndReservedVariableNames() {
		// Optional key placeholders resolve to empty string when song has no key or chords
		val [optLines, optErrors] = parseTextLines(
			"key_none_optional",
			"""
			{title: Lyrics Only Optional}
			[[key?]]|[[keyUnicode?]]|[[keyTonic?]]|[[keyTonicUnicode?]]|[[keyMode?]]|[[keyModeName?]]|[[relativeKey?]]|[[relativeKeyUnicode?]]|[[relativeKeyTonic?]]|[[relativeKeyTonicUnicode?]]|[[relativeKeyMode?]]|[[relativeKeyModeName?]]
			"""
		)
		assertTrue(optErrors.isEmpty(), "Unexpected errors: $optErrors")
		assertEquals(listOf("|||||||||||"), optLines)

		// Required key placeholder reports placeholder_not_yet_available when song has no key or chords
		val reqFile = tempSongFile(
			"key_none_required",
			"""
			{title: Lyrics Only Required}
			Key is [[key]]
			"""
		)
		val reqCached = CachedFile(reqFile, "knr1", reqFile.name, Date(), "h1", emptyList())
		val reqInfo = SongInfoParser(reqCached).parse()
		assertTrue(
			reqInfo.errors.any { it.message.contains("${R.string.placeholder_not_yet_available}") },
			"Expected placeholder_not_yet_available in SongInfoParser, got: ${reqInfo.errors}"
		)

		// Redefining any built-in key variable via {var:...} is rejected as reserved
		for (reserved in listOf(
			"key",
			"keyUnicode",
			"keyTonic",
			"keyTonicUnicode",
			"keyMode",
			"keyModeName",
			"relativeKey",
			"relativeKeyUnicode",
			"relativeKeyTonic",
			"relativeKeyTonicUnicode",
			"relativeKeyMode",
			"relativeKeyModeName"
		)) {
			val resFile = tempSongFile(
				"key_reserved_$reserved",
				"""
				{title: Reserved Test}
				{var: $reserved, foo}
				Hello
				"""
			)
			val resCached = CachedFile(resFile, "kr_$reserved", resFile.name, Date(), "h1", emptyList())
			val resInfo = SongInfoParser(resCached).parse()
			assertTrue(
				resInfo.errors.any { it.message.contains("${R.string.reserved_variable_name}") },
				"Expected reserved_variable_name for '$reserved', got: ${resInfo.errors}"
			)
		}
	}

	@Test
	fun testRelativeKeyPlaceholders() {
		// Major -> relative minor (standard, explicit major, enharmonic, and sharp-only keys)
		for ([keyDef, expected] in listOf(
			"C" to "Am|Am|A|A|m|Minor",
			"CM" to "Am|Am|A|A|m|Minor",
			"Cmaj" to "Am|Am|A|A|m|Minor",
			"Cmajor" to "Am|Am|A|A|m|Minor",
			"G" to "Em|Em|E|E|m|Minor",
			"D" to "Bm|Bm|B|B|m|Minor",
			"A" to "F#m|F♯m|F#|F♯|m|Minor",
			"E" to "C#m|C♯m|C#|C♯|m|Minor",
			"B" to "G#m|G♯m|G#|G♯|m|Minor",
			"F#" to "D#m|D♯m|D#|D♯|m|Minor",
			"C#" to "A#m|A♯m|A#|A♯|m|Minor",
			"F" to "Dm|Dm|D|D|m|Minor",
			"Bb" to "Gm|Gm|G|G|m|Minor",
			"Eb" to "Cm|Cm|C|C|m|Minor",
			"Ab" to "Fm|Fm|F|F|m|Minor",
			"Db" to "Bbm|B♭m|Bb|B♭|m|Minor",
			"Gb" to "Ebm|E♭m|Eb|E♭|m|Minor",
			"Cb" to "Abm|A♭m|Ab|A♭|m|Minor",
			"D#" to "Cm|Cm|C|C|m|Minor",
			"G#" to "Fm|Fm|F|F|m|Minor",
			"A#" to "Gm|Gm|G|G|m|Minor"
		)) {
			val [lines, errors] = parseTextLines(
				"rel_major_$keyDef",
				"""
				{title: Relative Minor of $keyDef}
				{key: $keyDef}
				[[relativeKey]]|[[relativeKeyUnicode]]|[[relativeKeyTonic]]|[[relativeKeyTonicUnicode]]|[[relativeKeyMode]]|[[relativeKeyModeName]]
				"""
			)
			assertTrue(errors.isEmpty(), "Unexpected errors for $keyDef: $errors")
			assertEquals(listOf(expected), lines, "Failed for {key: $keyDef}")
		}

		// Minor -> relative major (ASCII and Unicode input)
		for ([keyDef, expected] in listOf(
			"Am" to "C|C|C|C||Major",
			"Em" to "G|G|G|G||Major",
			"F#m" to "A|A|A|A||Major",
			"C#m" to "E|E|E|E||Major",
			"G#m" to "B|B|B|B||Major",
			"D#m" to "F#|F♯|F#|F♯||Major",
			"A#m" to "C#|C♯|C#|C♯||Major",
			"Dm" to "F|F|F|F||Major",
			"Gm" to "Bb|B♭|Bb|B♭||Major",
			"Cm" to "Eb|E♭|Eb|E♭||Major",
			"Fm" to "Ab|A♭|Ab|A♭||Major",
			"Bbm" to "Db|D♭|Db|D♭||Major",
			"Ebm" to "Gb|G♭|Gb|G♭||Major",
			"E♭m" to "Gb|G♭|Gb|G♭||Major",
			"Abm" to "Cb|C♭|Cb|C♭||Major"
		)) {
			val [lines, errors] = parseTextLines(
				"rel_minor_$keyDef",
				"""
				{title: Relative Major of $keyDef}
				{key: $keyDef}
				[[relativeKey]]|[[relativeKeyUnicode]]|[[relativeKeyTonic]]|[[relativeKeyTonicUnicode]]|[[relativeKeyMode]]|[[relativeKeyModeName]]
				"""
			)
			assertTrue(errors.isEmpty(), "Unexpected errors for $keyDef: $errors")
			assertEquals(listOf(expected), lines, "Failed for {key: $keyDef}")
		}

		// Transposes update relative key variables alongside key variables
		val [transposeLines, transposeErrors] = parseTextLines(
			"rel_transpose",
			"""
			{title: Relative Key Transpose}
			{key: Ebm}
			[[key]]->[[relativeKey]]|[[relativeKeyUnicode]]|[[relativeKeyModeName]]
			{transpose: +2}
			[Ebm][[key]]->[[relativeKey]]|[[relativeKeyUnicode]]|[[relativeKeyModeName]]
			{transpose: +1}
			[Ebm][[key]]->[[relativeKey]]|[[relativeKeyUnicode]]|[[relativeKeyModeName]]
			""",
			transposeShift = 0
		)
		assertTrue(transposeErrors.isEmpty(), "Unexpected errors: $transposeErrors")
		assertEquals(
			listOf(
				"Ebm->Gb|G♭|Major",
				"Fm->Ab|A♭|Major",
				"F#m->A|A|Major"
			),
			transposeLines
		)

		// Forward reference before inferred chord resolves relative key variables
		val inferredFile = tempSongFile(
			"rel_inferred_forward",
			"""
			{title: Relative Inferred}
			{audio: track_[[relativeKey]].mp3}
			{c: Relative [[relativeKeyUnicode]] ([[relativeKeyModeName]])}
			[Ebm7]Key [[key]] / Relative [[relativeKey]]
			"""
		)
		val [inferredSong, inferredErrors] = TestUtils.parseSong(inferredFile) { songInfo ->
			assertTrue(songInfo.errors.isEmpty(), "Unexpected SongInfo errors: ${songInfo.errors}")
			assertEquals(listOf("track_gb.mp3"), songInfo.getAudioFiles(songInfo.defaultVariation))
		}
		assertTrue(inferredErrors.isEmpty(), "Unexpected errors: $inferredErrors")
		assertTrue(inferredSong.startScreenStrings.any { it.text == "Relative G♭ (Major)" })
		assertEquals(
			listOf("Key Ebm / Relative Gb"),
			inferredSong.lines.filterIsInstance<TextLine>().map { it.text }
		)
	}

	@Test
	fun testKeyPlaceholderInFragmentIncludeAndDependencyDiscovery() {
		val fragEb = createFragmentFile(
			"KeyFrag_Eb_Minor_Gb_Major",
			"""
			{fragment: KeyFrag_Eb_Minor_Gb_Major}
			Fragment for [[keyUnicode]] ([[keyModeName]]) / [[relativeKeyUnicode]] ([[relativeKeyModeName]])
			"""
		)
		val songFile = tempSongFile(
			"key_frag_song",
			"""
			{title: Key Fragment Song}
			{key: Ebm}
			{include: KeyFrag_[[keyTonic]]_[[keyModeName]]_[[relativeKeyTonic]]_[[relativeKeyModeName]]}
			[Ebm]Main line
			"""
		)
		withCloudCollection(fragments = listOf(fragEb)) {
			val cachedFile = CachedFile(songFile, "kfs1", songFile.name, Date(), "h1", emptyList())
			val parsedInfo = SongInfoParser(cachedFile).parse()
			assertTrue(parsedInfo.errors.isEmpty(), "Unexpected SongInfo errors: ${parsedInfo.errors}")
			val referenced = Cache.cachedCloudItems.getReferencedFragmentFiles(parsedInfo)
			assertTrue(referenced.any { it.id == fragEb.id }, "Expected KeyFrag_Eb_Minor_Gb_Major in referenced fragments")

			val [song, errors] = TestUtils.parseSong(songFile)
			assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
			assertEquals(
				listOf("Fragment for E♭m (Minor) / G♭ (Major)", "Main line"),
				song.lines.filterIsInstance<TextLine>().map { it.text }
			)
		}
	}
}
