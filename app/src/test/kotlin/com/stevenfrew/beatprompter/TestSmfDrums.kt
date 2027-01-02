package com.stevenfrew.beatprompter

import android.content.res.Configuration.ORIENTATION_LANDSCAPE
import com.stevenfrew.beatprompter.cache.AudioFile
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.DrumKitFile
import com.stevenfrew.beatprompter.cache.DrumPatternFile
import com.stevenfrew.beatprompter.cache.ImageFile
import com.stevenfrew.beatprompter.cache.MidiFile
import com.stevenfrew.beatprompter.cache.parse.DrumKitFileParser
import com.stevenfrew.beatprompter.cache.parse.DrumPatternFileParser
import com.stevenfrew.beatprompter.cache.parse.InvalidBeatPrompterFileException
import com.stevenfrew.beatprompter.cache.parse.MidiFileParser
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.cache.parse.SongParser
import com.stevenfrew.beatprompter.cache.parse.SupportFileResolver
import com.stevenfrew.beatprompter.drums.audio.DrumSampleLoader
import com.stevenfrew.beatprompter.drums.audio.DrumSequencer
import com.stevenfrew.beatprompter.drums.audio.DrumTimelineCompiler
import com.stevenfrew.beatprompter.drums.audio.LiveDrumCommand
import com.stevenfrew.beatprompter.drums.audio.LoadedDrumKit
import com.stevenfrew.beatprompter.drums.audio.LoadedDrumPiece
import com.stevenfrew.beatprompter.drums.audio.ScheduledDrumAction
import com.stevenfrew.beatprompter.drums.midi.SmfParser
import com.stevenfrew.beatprompter.graphics.DisplaySettings
import com.stevenfrew.beatprompter.graphics.Rect
import com.stevenfrew.beatprompter.song.ScrollingMode
import com.stevenfrew.beatprompter.song.load.SongLoadInfo
import com.stevenfrew.beatprompter.util.normalize
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit tests covering Standard MIDI File (`.mid` / `.smf`) parsing, kit MIDI note mapping,
 * MIDI drum pattern sections, and end-to-end compilation/playback.
 */
class TestSmfDrums {
	init {
		TestUtils.init()
	}

	private val testDisplaySettings =
		DisplaySettings(ORIENTATION_LANDSCAPE, 8.0f, 80.0f, Rect(0, 0, 2000, 1000))

	private fun writeVlq(out: ByteArrayOutputStream, value: Int) {
		val buffer = value and 0x7F
		var remaining = value ushr 7
		val bytes = mutableListOf(buffer)
		while (remaining > 0) {
			bytes.add((remaining and 0x7F) or 0x80)
			remaining = remaining ushr 7
		}
		for (i in bytes.indices.reversed())
			out.write(bytes[i])
	}

	private fun writeUInt16(out: ByteArrayOutputStream, value: Int) {
		out.write((value ushr 8) and 0xFF)
		out.write(value and 0xFF)
	}

	private fun writeUInt32(out: ByteArrayOutputStream, value: Int) {
		out.write((value ushr 24) and 0xFF)
		out.write((value ushr 16) and 0xFF)
		out.write((value ushr 8) and 0xFF)
		out.write(value and 0xFF)
	}

	private fun buildTrack(build: (ByteArrayOutputStream) -> Unit): ByteArray {
		val body = ByteArrayOutputStream()
		build(body)
		val bytes = body.toByteArray()
		val chunk = ByteArrayOutputStream()
		chunk.write("MTrk".toByteArray(Charsets.US_ASCII))
		writeUInt32(chunk, bytes.size)
		chunk.write(bytes)
		return chunk.toByteArray()
	}

	private fun buildSmf(format: Int = 0, ppqn: Int = 480, vararg tracks: ByteArray): ByteArray {
		val out = ByteArrayOutputStream()
		out.write("MThd".toByteArray(Charsets.US_ASCII))
		writeUInt32(out, 6)
		writeUInt16(out, format)
		writeUInt16(out, tracks.size)
		writeUInt16(out, ppqn)
		tracks.forEach { out.write(it) }
		return out.toByteArray()
	}

	private fun writeTempoMeta(out: ByteArrayOutputStream, delta: Int, bpm: Double) {
		val usPerQuarter = (60_000_000.0 / bpm).toInt()
		writeVlq(out, delta)
		out.write(0xFF)
		out.write(0x51)
		out.write(3)
		out.write((usPerQuarter ushr 16) and 0xFF)
		out.write((usPerQuarter ushr 8) and 0xFF)
		out.write(usPerQuarter and 0xFF)
	}

	private fun writeTimeSigMeta(out: ByteArrayOutputStream, delta: Int, num: Int, denPow: Int) {
		writeVlq(out, delta)
		out.write(0xFF)
		out.write(0x58)
		out.write(4)
		out.write(num)
		out.write(denPow)
		out.write(24)
		out.write(8)
	}

	private fun writeEndOfTrack(out: ByteArrayOutputStream, delta: Int) {
		writeVlq(out, delta)
		out.write(0xFF)
		out.write(0x2F)
		out.write(0x00)
	}

	private fun writeNoteOn(out: ByteArrayOutputStream, delta: Int, channel: Int, note: Int, velocity: Int) {
		writeVlq(out, delta)
		out.write(0x90 or (channel and 0x0F))
		out.write(note and 0x7F)
		out.write(velocity and 0x7F)
	}

	private fun tempTextFile(prefix: String, content: String): CachedFile {
		val file = File.createTempFile(prefix, ".txt").apply {
			deleteOnExit()
			writeText(content.trimIndent())
		}
		return CachedFile(file, file.path, file.name, Date(file.lastModified()), "hash", emptyList())
	}

	private fun tempMidiFile(name: String, bytes: ByteArray): MidiFile {
		val file = File.createTempFile("test_midi_", ".mid").apply {
			deleteOnExit()
			writeBytes(bytes)
		}
		val cached = CachedFile(file, file.path, name, Date(file.lastModified()), "midiHash", emptyList())
		return MidiFileParser(cached).parse()
	}

	private fun createResolver(
		kits: List<DrumKitFile>,
		patterns: List<DrumPatternFile>,
		midiFiles: List<MidiFile> = emptyList()
	): SupportFileResolver {
		val dummyAudio = File.createTempFile("dummy_sample", ".wav").apply { deleteOnExit() }
		return object : SupportFileResolver {
			override fun getMappedAudioFiles(filename: String): List<AudioFile> =
				listOf(AudioFile(CachedFile(dummyAudio, filename, filename, Date(), "audioHash", emptyList()), 1000L))

			override fun getMappedImageFiles(filename: String): List<ImageFile> = emptyList()

			override fun getMappedMidiFiles(filename: String): List<MidiFile> =
				midiFiles.filter { it.normalizedName == filename.normalize() }

			override fun getDrumKitFile(name: String): DrumKitFile? =
				kits.firstOrNull { it.kit.normalizedName == name.normalize() }

			override fun getDrumPatternFile(name: String): DrumPatternFile? =
				patterns.firstOrNull { it.program.normalizedName == name.normalize() }
		}
	}

	@Test
	fun testSmfParserFormat0WithRunningStatusTempoAndMicroTiming() {
		// 4-beat groove at 128 BPM, PPQN=480:
		// Kick (36) at beat 0.0 (vel 127), Snare (38) slightly humanized at tick 492 (1.025 beats, vel 100),
		// Running-status Note-On velocity 0 (Note-Off), Kick (36) at beat 2.0, Snare (38) at beat 3.0.
		val track = buildTrack { out ->
			writeTempoMeta(out, 0, 128.0)
			writeTimeSigMeta(out, 0, 4, 2) // 4/4
			writeNoteOn(out, 0, 9, 36, 127)
			// Running status Note-On vel=0 (Note-Off) 60 ticks later
			writeVlq(out, 60); out.write(36); out.write(0)
			// Humanized snare at tick 492 (delta 432 from tick 60) via running status
			writeVlq(out, 432); out.write(38); out.write(100)
			// Kick at beat 2.0 (tick 960, delta 468)
			writeNoteOn(out, 468, 9, 36, 110)
			// Snare at beat 3.0 (tick 1440, delta 480)
			writeNoteOn(out, 480, 9, 38, 90)
			// End of track at beat 4.0 (tick 1920, delta 480)
			writeEndOfTrack(out, 480)
		}
		val smf = SmfParser.parse(buildSmf(0, 480, track))

		assertEquals(480, smf.ppqn)
		assertEquals(128.0, smf.tempoBpm, 0.05)
		assertEquals(4.0, smf.lengthInBeats, 1e-6)
		assertEquals(4, smf.notes.size)
		assertEquals(36, smf.notes[0].note)
		assertEquals(0.0, smf.notes[0].beatOffset, 1e-6)
		assertEquals(1.0f, smf.notes[0].velocity, 1e-5f)
		assertEquals(38, smf.notes[1].note)
		assertEquals(492.0 / 480.0, smf.notes[1].beatOffset, 1e-6)
		assertEquals(100f / 127f, smf.notes[1].velocity, 1e-5f)
	}

	@Test
	fun testSmfParserFormat1PrefersDrumChannel10AndHandlesLengthEdgeCases() {
		// Format 1: Track 0 has tempo + piano on ch 0; Track 1 has drums on ch 9 (channel 10).
		// Track 1 ends with a tiny note-off overhang at 4.02 beats (1930 ticks) — must snap to 4.0!
		val tempoAndPianoTrack = buildTrack { out ->
			writeTempoMeta(out, 0, 110.0)
			writeNoteOn(out, 0, 0, 60, 100) // Piano C4 on ch 0 (should be ignored)
			writeEndOfTrack(out, 1920)
		}
		val drumTrack = buildTrack { out ->
			writeNoteOn(out, 0, 9, 36, 120)
			writeNoteOn(out, 960, 9, 38, 100)
			writeNoteOn(out, 720, 9, 42, 80) // beat 3.5 (tick 1680)
			writeEndOfTrack(out, 250) // tick 1930 = 4.0208 beats
		}
		val smf = SmfParser.parse(buildSmf(1, 480, tempoAndPianoTrack, drumTrack))

		assertEquals(110.0, smf.tempoBpm, 0.05)
		assertEquals(3, smf.notes.size)
		assertTrue(smf.notes.all { it.channel == 9 })
		assertEquals(4.0, smf.lengthInBeats, 1e-6)

		// 2-beat fill ending cleanly at beat 2.0 in a 4/4 file stays 2.0 beats
		val fillTrack = buildTrack { out ->
			writeTimeSigMeta(out, 0, 4, 2)
			writeNoteOn(out, 0, 0, 38, 90) // ch 0 single-track DAW export
			writeNoteOn(out, 480, 0, 38, 110)
			writeEndOfTrack(out, 480) // beat 2.0
		}
		val fillSmf = SmfParser.parse(buildSmf(0, 480, fillTrack))
		assertEquals(2.0, fillSmf.lengthInBeats, 1e-6)
		assertEquals(2, fillSmf.notes.size)

		// 4/4 groove whose EOT is right on last note-off at beat 3.75 rounds up to 4.0 beats
		val shortEotTrack = buildTrack { out ->
			writeTimeSigMeta(out, 0, 4, 2)
			writeNoteOn(out, 0, 9, 36, 120)
			writeNoteOn(out, 1680, 9, 38, 100) // beat 3.5
			writeEndOfTrack(out, 120) // beat 3.75
		}
		val shortEotSmf = SmfParser.parse(buildSmf(0, 480, shortEotTrack))
		assertEquals(4.0, shortEotSmf.lengthInBeats, 1e-6)
	}

	@Test
	fun testMidiFileParserRejectsNonSmfAndInvalidFiles() {
		assertFailsWith<IllegalArgumentException> {
			SmfParser.parse("not a midi file".toByteArray())
		}
		val textFile = tempTextFile("not_midi", "{title:Hello}\nSome lyrics")
		assertFalse(SmfParser.hasSmfHeader(textFile.file))
		assertFailsWith<InvalidBeatPrompterFileException> {
			MidiFileParser(textFile).parse()
		}
	}

	@Test
	fun testKitExplicitMidiNotesAndGmFallback() {
		val kitFile = DrumKitFileParser(
			tempTextFile(
				"midi_kit",
				"""
				{drum_kit:MidiRock}
				{piece:kick, kick.wav, notes=35,36, volume=100}
				{piece:snare, snare.wav, note=38, volume=95}
				{piece:hh_closed, hh_closed.wav, choke=hihat}
				{piece:hh_open, hh_open.wav, choke=hihat}
				{piece:custom_perc, perc.wav, midi=70/71}
				"""
			)
		).parse()

		assertTrue(kitFile.errors.isEmpty(), "Unexpected kit errors: ${kitFile.errors.map { it.message }}")
		val kit = kitFile.kit
		assertEquals(setOf(35, 36), kit.getPiece("kick")?.midiNotes)
		assertEquals(setOf(38), kit.getPiece("snare")?.midiNotes)
		assertEquals(setOf(70, 71), kit.getPiece("custom_perc")?.midiNotes)

		// Explicit notes win
		assertEquals("kick", kit.getPieceForMidiNote(35)?.normalizedName)
		assertEquals("kick", kit.getPieceForMidiNote(36)?.normalizedName)
		assertEquals("snare", kit.getPieceForMidiNote(38)?.normalizedName)
		// Snare has explicit note=38, so GM fallback note 40 must NOT map to snare
		assertNull(kit.getPieceForMidiNote(40))
		// Pieces without explicit notes fall back to GM defaults
		assertEquals("hh_closed", kit.getPieceForMidiNote(42)?.normalizedName)
		assertEquals("hh_open", kit.getPieceForMidiNote(46)?.normalizedName)
		// Custom notes work
		assertEquals("custom_perc", kit.getPieceForMidiNote(70)?.normalizedName)
		assertEquals("custom_perc", kit.getPieceForMidiNote(71)?.normalizedName)
		// Unmapped note returns null
		assertNull(kit.getPieceForMidiNote(99))

		// Invalid note number (> 127) produces error
		val badKit = DrumKitFileParser(
			tempTextFile(
				"bad_midi_kit",
				"""
				{drum_kit:BadKit}
				{piece:kick, kick.wav, note=200}
				"""
			)
		).parse()
		assertTrue(badKit.errors.isNotEmpty())
	}

	@Test
	fun testEndToEndMidiDrumSectionsInSongParserCompilerAndSequencer() {
		val kitFile = DrumKitFileParser(
			tempTextFile(
				"rock_kit",
				"""
				{drum_kit:MidiKit}
				{piece:kick, kick.wav, notes=35,36}
				{piece:snare, snare.wav, notes=38,40}
				{piece:hh_closed, hh_closed.wav, note=42, choke=hihat}
				"""
			)
		).parse()

		// 4-beat verse groove at 132 BPM with kick at 0.0, humanized snare at 1.05, unmapped note 80 at 1.5
		val verseTrack = buildTrack { out ->
			writeTempoMeta(out, 0, 132.0)
			writeTimeSigMeta(out, 0, 4, 2)
			writeNoteOn(out, 0, 9, 36, 127)
			writeNoteOn(out, 504, 9, 38, 100) // beat 1.05
			writeNoteOn(out, 216, 9, 80, 90) // unmapped note (ignored cleanly)
			writeNoteOn(out, 240, 9, 42, 80) // beat 2.0
			writeEndOfTrack(out, 960) // beat 4.0
		}
		val verseMidi = tempMidiFile("rock_verse.mid", buildSmf(0, 480, verseTrack))

		// 4-beat fill MIDI file explicitly trimmed to beats=2 via section tag
		val fillTrack = buildTrack { out ->
			writeTimeSigMeta(out, 0, 4, 2)
			writeNoteOn(out, 0, 9, 38, 100) // beat 0.0 (kept)
			writeNoteOn(out, 480, 9, 38, 127) // beat 1.0 (kept)
			writeNoteOn(out, 720, 9, 36, 127) // beat 2.5 (clipped by beats=2!)
			writeEndOfTrack(out, 240)
		}
		val fillMidi = tempMidiFile("rock_fill.smf", buildSmf(0, 480, fillTrack))

		// Pattern file mixes MIDI sections AND an ASCII outro!
		val patternFile = DrumPatternFileParser(
			tempTextFile(
				"midi_pattern",
				"""
				{drum_file:MidiGroove}
				{kit:MidiKit}

				{pattern:1, midi=rock_verse.mid, fills=1}
				{fill:1, smf=rock_fill.smf, beats=2}

				{outro:subdivision=4}
				kick: X... | ....
				"""
			)
		).parse()
		assertTrue(patternFile.errors.isEmpty(), "Pattern errors: ${patternFile.errors.map { it.message }}")

		val resolver = createResolver(listOf(kitFile), listOf(patternFile), listOf(verseMidi, fillMidi))

		// 1. Beat-mode song: verify micro-timed hits, explicit beats=2 end-aligned fill, and audio rendering
		val beatSongFile = SongInfoParser(
			tempTextFile(
				"midi_song",
				"""
				{title:Midi Song}
				{bpm:120}
				{bpb:4}
				{bpl:1}
				{drums:MidiGroove}
				{drum_pattern:1}Line 1
				{drum_fill}Line 2
				{drum_end}Line 3
				"""
			)
		).parse()
		val beatParser = SongParser(
			SongLoadInfo(beatSongFile, beatSongFile.variations.first(), ScrollingMode.Beat, testDisplaySettings, testDisplaySettings),
			resolver
		)
		val song = beatParser.parse()
		assertTrue(beatParser.errors.isEmpty(), "Song errors: ${beatParser.errors.map { it.message }}")
		val config = assertNotNull(song.drumTrackConfig)

		val p1 = assertNotNull(config.program.getPattern("1"))
		assertEquals(4.0, p1.lengthInBeats, 1e-6)
		assertEquals(3, p1.hits.size) // kick, snare, hh_closed (unmapped note 80 skipped)
		assertEquals(1.05, p1.hitBeatOffset(p1.hits[1]), 1e-6)

		val fill1 = assertNotNull(config.program.getFill("1"))
		assertEquals(2.0, fill1.lengthInBeats, 1e-6)
		assertEquals(2, fill1.hits.size) // hit at beat 2.5 clipped by beats=2!

		// Compile and verify exact sample timing at 48kHz, 120 BPM (24,000 samples/beat)
		val sampleRate = 48_000
		val pieces = arrayOf(
			LoadedDrumPiece("kick", FloatArray(1000) { 0.5f }, 0.7f, 0.7f, DrumSampleLoader.NO_CHOKE_GROUP),
			LoadedDrumPiece("snare", FloatArray(1000) { 0.4f }, 0.7f, 0.7f, DrumSampleLoader.NO_CHOKE_GROUP),
			LoadedDrumPiece("hh_closed", FloatArray(1000) { 0.3f }, 0.7f, 0.7f, 0)
		)
		val loadedKit = LoadedDrumKit(sampleRate, pieces.indices.associateBy { pieces[it].name }, pieces)
		val timeline = DrumTimelineCompiler.compile(config, loadedKit)

		// Humanized snare at beat 1.05 -> sample 25,200!
		assertTrue(
			timeline.events.any { it.sampleIndex == 25_200L && (it.action as? ScheduledDrumAction.Hit)?.pieceIndex == 1 },
			"Expected humanized snare hit at sample 25,200, got: ${timeline.events.take(8)}"
		)
		// End-aligned 2-beat MIDI fill on line 2 (beats 4..8) plays on beats 6.0 and 7.0 -> samples 144,000 and 168,000!
		assertTrue(
			timeline.events.any { it.sampleIndex == 144_000L && (it.action as? ScheduledDrumAction.Hit)?.pieceIndex == 1 },
			"Expected MIDI fill hit at beat 6.0 (sample 144,000)"
		)
		assertTrue(
			timeline.events.any { it.sampleIndex == 168_000L && (it.action as? ScheduledDrumAction.Hit)?.pieceIndex == 1 },
			"Expected MIDI fill hit at beat 7.0 (sample 168,000)"
		)

		// Verify DrumSequencer renders non-zero audio from compiled MIDI hits
		val sequencer = DrumSequencer(config, loadedKit)
		val outBuf = FloatArray(512 * 2)
		sequencer.enqueue(LiveDrumCommand.Start(0L))
		sequencer.renderBlock(outBuf, 512, 1.0f)
		assertTrue(outBuf.any { it != 0f }, "MIDI drum pattern should render audible kick at beat 0")

		// 2. Manual-mode song with no song {bpm} and no drum-file {bpm} falls back to SMF's 132 BPM!
		val manualSongFile = SongInfoParser(
			tempTextFile(
				"manual_midi_song",
				"""
				{title:Manual Midi Song}
				{drums:MidiGroove}
				{drum_pattern:1}Just lyrics
				"""
			)
		).parse()
		val manualParser = SongParser(
			SongLoadInfo(manualSongFile, manualSongFile.variations.first(), ScrollingMode.Manual, testDisplaySettings, testDisplaySettings),
			resolver
		)
		val manualSong = manualParser.parse()
		assertEquals(132.0, assertNotNull(manualSong.drumTrackConfig).fallbackBpm, 0.05)
	}

	@Test
	fun testMidiSectionValidationErrors() {
		// ASCII grid lines inside a midi= section report an error
		val mixedSection = DrumPatternFileParser(
			tempTextFile(
				"mixed_err",
				"""
				{drum_file:BadMix}
				{kit:MidiKit}
				{pattern:1, midi=rock_verse.mid}
				kick: X... | ....
				"""
			)
		).parse()
		assertEquals(1, mixedSection.errors.size)
		assertEquals(4, mixedSection.errors.first().lineNumber)

		// Missing MIDI file reports a clear error during song parsing
		val kitFile = DrumKitFileParser(
			tempTextFile(
				"kit_only",
				"""
				{drum_kit:MidiKit}
				{piece:kick, kick.wav, note=36}
				"""
			)
		).parse()
		val patternFile = DrumPatternFileParser(
			tempTextFile(
				"missing_midi_pat",
				"""
				{drum_file:MissingMidi}
				{kit:MidiKit}
				{pattern:1, midi=does_not_exist.mid}
				"""
			)
		).parse()
		val resolver = createResolver(listOf(kitFile), listOf(patternFile), emptyList())
		val songFile = SongInfoParser(
			tempTextFile(
				"missing_midi_song",
				"""
				{title:Missing Midi}
				{bpm:120}
				{bpb:4}
				{drums:MissingMidi}
				{drum_pattern:1}Line 1
				"""
			)
		).parse()
		val songParser = SongParser(
			SongLoadInfo(songFile, songFile.variations.first(), ScrollingMode.Beat, testDisplaySettings, testDisplaySettings),
			resolver
		)
		songParser.parse()
		assertEquals(1, songParser.errors.size)
		assertEquals(4, songParser.errors.first().lineNumber)
	}
}
