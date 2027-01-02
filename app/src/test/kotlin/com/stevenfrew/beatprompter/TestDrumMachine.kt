package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.audio.tempo.AudioPcmDecoder
import com.stevenfrew.beatprompter.audio.tempo.PcmChunkConsumer
import com.stevenfrew.beatprompter.cache.AudioFile
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.DrumKitFile
import com.stevenfrew.beatprompter.cache.DrumPatternFile
import com.stevenfrew.beatprompter.cache.ImageFile
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.DrumKitFileParser
import com.stevenfrew.beatprompter.cache.parse.DrumPatternFileParser
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.cache.parse.SongParser
import com.stevenfrew.beatprompter.cache.parse.SupportFileResolver
import com.stevenfrew.beatprompter.drums.DrumBeatPoint
import com.stevenfrew.beatprompter.drums.DrumBreakBehavior
import com.stevenfrew.beatprompter.drums.DrumFillBehavior
import com.stevenfrew.beatprompter.drums.DrumKit
import com.stevenfrew.beatprompter.drums.DrumKitPiece
import com.stevenfrew.beatprompter.drums.DrumTrackConfig
import com.stevenfrew.beatprompter.drums.audio.DrumMixer
import com.stevenfrew.beatprompter.drums.audio.DrumSampleLoader
import com.stevenfrew.beatprompter.drums.audio.DrumSequencer
import com.stevenfrew.beatprompter.drums.audio.DrumTimelineCompiler
import com.stevenfrew.beatprompter.drums.audio.LiveDrumCommand
import com.stevenfrew.beatprompter.drums.audio.LoadedDrumKit
import com.stevenfrew.beatprompter.drums.audio.LoadedDrumPiece
import android.content.res.Configuration.ORIENTATION_LANDSCAPE
import com.stevenfrew.beatprompter.drums.audio.ScheduledDrumAction
import com.stevenfrew.beatprompter.graphics.DisplaySettings
import com.stevenfrew.beatprompter.graphics.Rect
import com.stevenfrew.beatprompter.song.ScrollingMode
import com.stevenfrew.beatprompter.song.Song
import com.stevenfrew.beatprompter.song.event.DrumEvent
import com.stevenfrew.beatprompter.song.event.DrumEventAction
import com.stevenfrew.beatprompter.song.load.SongLoadInfo
import com.stevenfrew.beatprompter.util.normalize
import java.io.File
import java.util.Date
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit tests covering drum kit/pattern parsing, song tag integration, timeline compilation,
 * sample loading/panning, polyphonic choke mixing, and live MIDI sequencer control.
 */
class TestDrumMachine {
	init {
		TestUtils.init()
	}

	private fun tempCachedFile(prefix: String, content: String): CachedFile {
		val file = File.createTempFile(prefix, ".txt").apply {
			deleteOnExit()
			writeText(content.trimIndent())
		}
		return CachedFile(file, file.path, file.name, Date(file.lastModified()), "hash", emptyList())
	}

	private fun parseKit(content: String): DrumKitFile =
		DrumKitFileParser(tempCachedFile("test_drumkit", content)).parse()

	private fun parsePatternFile(content: String): DrumPatternFile =
		DrumPatternFileParser(tempCachedFile("test_drumpattern", content)).parse()

	private fun sampleKitFile(): DrumKitFile = parseKit(
		"""
		{drum_kit:StandardRock}
		{piece:kick, kick.wav, volume=100}
		{piece:snare, snare.wav, volume=95}
		{piece:hh_closed, hh_closed.wav, choke=hihat, volume=80, pan=-25}
		{piece:hh_open, hh_open.wav, choke=hihat, volume=80, pan=-25}
		{piece:crash, crash.wav, choke=crash, volume=85, pan=30}
		{piece:tom1, tom1.wav, pan=-10}
		"""
	)

	private fun samplePatternFile(): DrumPatternFile = parsePatternFile(
		"""
		{drum_file:RockGroove}
		{kit:StandardRock}
		{fill_behavior:cycle}
		{break_behavior:ring}

		{intro:subdivision=4}
		hh_closed: x... | x...

		{pattern:1, subdivision=4, fills=1,2, transitions=1}
		hh_closed: x.x. | x.x. | x.x. | x.x.
		snare:     .... | X... | .... | X...
		kick:      X... | ..x. | X... | ....

		{pattern:2, subdivision=4, fills=2, transitions=1}
		crash:     X... | .... | .... | ....
		hh_open:   ..x. | x.x. | x.x. | x.x.
		snare:     .... | X... | .... | X...
		kick:      X..x | ..x. | X..x | ....

		{fill:1, subdivision=4}
		snare:     xxxx | XXXX

		{fill:2, subdivision=4}
		tom1:      xxxx | ....
		snare:     .... | XXXX

		{transition:1, subdivision=4}
		snare:     x.x. | xxxx

		{outro:subdivision=4}
		crash:     X... | ....
		kick:      X... | ....
		"""
	).also {
		assertTrue(it.errors.isEmpty(), "Sample pattern file errors: ${it.errors.map { e -> e.message }}")
	}

	private fun createResolver(
		kits: List<DrumKitFile> = listOf(sampleKitFile()),
		patterns: List<DrumPatternFile> = listOf(samplePatternFile())
	): SupportFileResolver {
		val dummyAudio = File.createTempFile("dummy_sample", ".wav").apply { deleteOnExit() }
		return object : SupportFileResolver {
			override fun getMappedAudioFiles(filename: String): List<AudioFile> =
				listOf(
					AudioFile(
						CachedFile(dummyAudio, filename, filename, Date(), "audioHash", emptyList()),
						1000L
					)
				)

			override fun getMappedImageFiles(filename: String): List<ImageFile> = emptyList()

			override fun getDrumKitFile(name: String): DrumKitFile? =
				kits.firstOrNull { it.kit.normalizedName == name.normalize() }

			override fun getDrumPatternFile(name: String): DrumPatternFile? =
				patterns.firstOrNull { it.program.normalizedName == name.normalize() }
		}
	}

	private val testDisplaySettings =
		DisplaySettings(ORIENTATION_LANDSCAPE, 8.0f, 80.0f, Rect(0, 0, 2000, 1000))

	private fun parseSongText(
		songText: String,
		resolver: SupportFileResolver = createResolver(),
		scrollingMode: ScrollingMode = ScrollingMode.Beat
	): Pair<Song, List<ContentParsingError>> {
		val cachedFile = tempCachedFile("test_drum_song", songText)
		val songFile = SongInfoParser(cachedFile).parse()
		val loadInfo = SongLoadInfo(
			songFile,
			songFile.variations.first(),
			scrollingMode,
			testDisplaySettings,
			testDisplaySettings
		)
		val parser = SongParser(loadInfo, resolver)
		return parser.parse() to parser.errors
	}

	private fun syntheticLoadedKit(
		sampleRate: Int = 48_000,
		sampleLength: Int = 4800
	): LoadedDrumKit {
		fun makePiece(name: String, value: Float, chokeId: Int = DrumSampleLoader.NO_CHOKE_GROUP, gainL: Float = 0.7071f, gainR: Float = 0.7071f) =
			LoadedDrumPiece(name, FloatArray(sampleLength) { value }, gainL, gainR, chokeId)

		val pieces = arrayOf(
			makePiece("kick", 0.5f),
			makePiece("snare", 0.4f),
			makePiece("hh_closed", 0.3f, chokeId = 0),
			makePiece("hh_open", 0.6f, chokeId = 0),
			makePiece("crash", 0.7f, chokeId = 1),
			makePiece("tom1", 0.35f)
		)
		val indexByName = pieces.indices.associateBy { pieces[it].name.normalize() }
		return LoadedDrumKit(sampleRate, indexByName, pieces)
	}

	private fun makeBeatTimeline(beatCount: Int, bpm: Double = 120.0): List<DrumBeatPoint> {
		val nanosPerBeat = (60_000_000_000.0 / bpm).toLong()
		return (0 until beatCount).map { i -> DrumBeatPoint(i * nanosPerBeat, bpm) }
	}

	// ---- DrumKitFileParser tests ----

	@Test
	fun testDrumKitParserValid() {
		val kitFile = sampleKitFile()
		assertTrue(kitFile.errors.isEmpty(), "Unexpected errors: ${kitFile.errors.map { it.message }}")
		val kit = kitFile.kit
		assertEquals("StandardRock", kit.name)
		assertEquals(6, kit.pieces.size)

		val hhClosed = assertNotNull(kit.getPiece("HH_CLOSED"))
		assertEquals("hh_closed.wav", hhClosed.audioFilename)
		assertEquals("hihat", hhClosed.chokeGroup)
		assertEquals(0.8f, hhClosed.volume, 0.001f)
		assertEquals(-0.25f, hhClosed.pan, 0.001f)

		val kick = assertNotNull(kit.getPiece("kick"))
		assertNull(kick.chokeGroup)
		assertEquals(1.0f, kick.volume, 0.001f)
		assertEquals(0.0f, kick.pan, 0.001f)
	}

	@Test
	fun testDrumKitParserReportsDuplicateAndEmptyErrors() {
		val duplicate = parseKit(
			"""
			{drum_kit:DupKit}
			{piece:kick, kick1.wav}
			{piece:kick, kick2.wav}
			"""
		)
		assertTrue(duplicate.errors.isNotEmpty())

		val empty = parseKit("{drum_kit:EmptyKit}")
		assertTrue(empty.errors.isNotEmpty())
	}

	// ---- DrumPatternFileParser tests ----

	@Test
	fun testDrumPatternParserSectionsAndOptionalBars() {
		val patternFile = parsePatternFile(
			"""
			{drum_file:SwingBeat}
			{kit:StandardRock}
			{fill_behavior:random}
			{break_behavior:cut}

			{pattern:1, subdivision=4, swing=60, fills=1}
			hh_closed: x.x.x.x.
			snare:     ..g.X...
			kick:      9---..5.

			{fill:1, subdivision=2}
			snare: xX | XX
			"""
		)
		assertTrue(patternFile.errors.isEmpty(), "Unexpected errors: ${patternFile.errors.map { it.message }}")
		val program = patternFile.program
		assertEquals("SwingBeat", program.name)
		assertEquals("StandardRock", program.kitName)
		assertEquals(DrumFillBehavior.Random, program.defaultFillBehavior)
		assertEquals(DrumBreakBehavior.Cut, program.defaultBreakBehavior)

		val p1 = assertNotNull(program.getPattern("1"))
		assertEquals(8, p1.totalSteps)
		assertEquals(2.0, p1.lengthInBeats, 1e-6)
		assertEquals(0.6f, p1.swing, 0.001f)
		// Odd step 1 should be swung later than 0.25
		assertTrue(p1.stepBeatOffset(1) > 0.25)
		assertEquals(0.5, p1.stepBeatOffset(2), 1e-6)

		val kickHits = p1.hits.filter { it.normalizedPieceName == "kick" }
		assertEquals(2, kickHits.size)
		assertEquals(1.0f, kickHits[0].velocity, 0.001f) // '9' -> 9/9
		assertEquals(5f / 9f, kickHits[1].velocity, 0.001f) // '5' -> 5/9
		val ghostSnare = p1.hits.first { it.normalizedPieceName == "snare" && it.stepIndex == 2 }
		assertEquals(0.35f, ghostSnare.velocity, 0.001f)
	}

	@Test
	fun testDrumPatternParserReportsInvalidGridAndRefs() {
		val mismatched = parsePatternFile(
			"""
			{drum_file:BadSteps}
			{kit:StandardRock}
			{pattern:1, subdivision=4}
			kick:  x... | x...
			snare: .... | x... | ....
			"""
		)
		assertTrue(mismatched.errors.isNotEmpty())

		val badRef = parsePatternFile(
			"""
			{drum_file:BadRef}
			{kit:StandardRock}
			{pattern:1, subdivision=4, fills=99, transitions=88}
			kick: x... | x...
			"""
		)
		assertEquals(2, badRef.errors.size)
	}

	// ---- SongParser integration tests ----

	@Test
	fun testSongParserDrumsIntegrationAndOffsets() {
		val altKit = parseKit(
			"""
			{drum_kit:AltRock}
			{piece:kick, kick.wav}
			{piece:snare, snare.wav}
			{piece:hh_closed, hh_closed.wav, choke=hihat}
			{piece:hh_open, hh_open.wav, choke=hihat}
			{piece:crash, crash.wav, choke=crash}
			{piece:tom1, tom1.wav}
			"""
		)
		val [song, errors] = parseSongText(
			"""
			{title:Drum Song}
			{bpm:120}
			{bpb:4}
			{bpl:1}
			{drums:RockGroove, AltRock}
			{drum_fill_behavior:random}
			{drum_break_behavior:cut}
			{drum_pattern:1}Line one
			Line two
			{drum_fill;<}Line three
			{drum_fill:1;>}Line three b
			Line three c
			{drum_break;<<<}Line four
			{drum_break:true}Line four b
			{drum_pattern:2}Line five
			{drum_end}Line six
			""",
			resolver = createResolver(kits = listOf(sampleKitFile(), altKit))
		)
		assertTrue(errors.isEmpty(), "Unexpected errors: ${errors.map { it.message }}")
		val config = assertNotNull(song.drumTrackConfig)
		assertEquals("AltRock", config.kit.name)
		assertEquals(DrumFillBehavior.Random, config.fillBehavior)
		assertEquals(DrumBreakBehavior.Cut, config.breakBehavior)
		assertEquals(7, config.drumEvents.size)
		assertEquals(DrumEventAction.SelectPattern("1"), config.drumEvents[0].action)
		assertEquals(DrumEventAction.Fill(null), config.drumEvents[1].action)
		assertEquals(DrumEventAction.Fill("1"), config.drumEvents[2].action)
		assertEquals(DrumEventAction.Break(null), config.drumEvents[3].action)
		assertEquals(DrumEventAction.Break(true), config.drumEvents[4].action)
		assertEquals(DrumEventAction.SelectPattern("2"), config.drumEvents[5].action)
		assertEquals(DrumEventAction.End, config.drumEvents[6].action)
		assertTrue(config.beatTimeline.isNotEmpty())
	}

	@Test
	fun testSongParserFillEndAlignedToLineEnd() {
		// 120 BPM, bpb=4, bpl=1 -> each line is 1 bar = 4 beats (2.0s = 2_000_000_000 ns)
		val [song, errors] = parseSongText(
			"""
			{title:Fill Alignment}
			{bpm:120}
			{bpb:4}
			{bpl:1}
			{drums:RockGroove}
			{drum_pattern:1}Line 1
			{drum_fill:1}Line 2
			{drum_fill:2;<}Line 3
			{drum_fill:2}Line 4
			{drum_pattern:2}Line 5
			"""
		)
		assertTrue(errors.isEmpty(), "Unexpected errors: ${errors.map { it.message }}")
		val config = assertNotNull(song.drumTrackConfig)
		val nanosPerBeat = 500_000_000L
		// Line 1 [0..4), Line 2 [4..8) -> fill:1 ends at beat 8
		// Line 3 [8..12) with '<' -> fill:2 ends at beat 11
		// Line 4 [12..16) -> fill:2 ends at beat 16, right before pattern:2 at beat 16
		assertEquals(5, config.drumEvents.size)
		assertEquals(0L, config.drumEvents[0].eventTime)
		assertEquals(8L * nanosPerBeat, config.drumEvents[1].eventTime)
		assertEquals(11L * nanosPerBeat, config.drumEvents[2].eventTime)
		assertEquals(16L * nanosPerBeat, config.drumEvents[3].eventTime)
		assertEquals(16L * nanosPerBeat, config.drumEvents[4].eventTime)

		// Verify compiled audio hits: 2-beat fill:1 plays on beats 6..8 (last 2 beats of Line 2),
		// leaving beats 4..6 as Pattern 1!
		val loadedKit = syntheticLoadedKit(sampleRate = 48_000)
		val compiled = DrumTimelineCompiler.compile(config.copy(program = config.program.copy(intro = null)), loadedKit)
		val kickIdx = loadedKit.pieceIndex("kick")
		val snareIdx = loadedKit.pieceIndex("snare")
		val tom1Idx = loadedKit.pieceIndex("tom1")
		val crashIdx = loadedKit.pieceIndex("crash")
		// Beat 4.0 (start of Line 2): Pattern 1 kick is still present
		assertTrue(compiled.events.any { abs(it.sampleIndex - 4L * 24_000L) <= 2 && (it.action as? ScheduledDrumAction.Hit)?.pieceIndex == kickIdx })
		// Beat 6.25 (inside beats 6..8): fill:1 snare 16th plays
		assertTrue(compiled.events.any { abs(it.sampleIndex - (6.25 * 24_000).toLong()) <= 2 && (it.action as? ScheduledDrumAction.Hit)?.pieceIndex == snareIdx })
		// Beat 8.0 (start of Line 3): Pattern 1 resumes in phase with kick
		assertTrue(compiled.events.any { abs(it.sampleIndex - 8L * 24_000L) <= 2 && (it.action as? ScheduledDrumAction.Hit)?.pieceIndex == kickIdx })
		// Beat 9.25 (inside beats 9..11 due to '<'): fill:2 tom1 16th plays
		assertTrue(compiled.events.any { abs(it.sampleIndex - (9.25 * 24_000).toLong()) <= 2 && (it.action as? ScheduledDrumAction.Hit)?.pieceIndex == tom1Idx })
		// Beat 14.25 (inside beats 14..16): explicit fill:2 tom1 plays instead of auto-transition snare,
		// and Pattern 2 crash lands right on beat 16.0!
		assertTrue(compiled.events.any { abs(it.sampleIndex - (14.25 * 24_000).toLong()) <= 2 && (it.action as? ScheduledDrumAction.Hit)?.pieceIndex == tom1Idx })
		assertTrue(compiled.events.any { abs(it.sampleIndex - 16L * 24_000L) <= 2 && (it.action as? ScheduledDrumAction.Hit)?.pieceIndex == crashIdx })
	}

	@Test
	fun testSongParserMutualExclusionWithAudio() {
		val [song, errors] = parseSongText(
			"""
			{title:Conflict Song}
			{bpm:120}
			{bpb:4}
			{audio:backing.mp3}
			{drums:RockGroove}
			{drum_pattern:1}Line one,
			"""
		)
		assertNull(song.drumTrackConfig)
		assertTrue(errors.isNotEmpty(), "Expected mutual exclusion error between {audio} and {drums}")
	}

	@Test
	fun testSongParserDrumsWithoutFileAndUnknownRefs() {
		val [noFileSong, noFileErrors] = parseSongText(
			"""
			{title:Missing File}
			{bpm:120}
			{bpb:4}
			{drum_pattern:1}Line one,
			"""
		)
		assertNull(noFileSong.drumTrackConfig)
		assertTrue(noFileErrors.isNotEmpty())

		val [_, unknownRefErrors] = parseSongText(
			"""
			{title:Bad Pattern}
			{bpm:120}
			{bpb:4}
			{drums:RockGroove}
			{drum_pattern:99}Line one,
			{drum_fill:88}Line two,
			"""
		)
		assertEquals(2, unknownRefErrors.size)
	}

	@Test
	fun testSongParserManualModeDrumsSilentUntilMidi() {
		val [song, errors] = parseSongText(
			"""
			{title:Manual Jam}
			{bpm:110}
			{drums:RockGroove}
			Verse line 1
			{drum_fill}Verse line 2
			{drum_pattern:2}Verse line 3
			""",
			scrollingMode = ScrollingMode.Manual
		)
		assertTrue(errors.isEmpty(), "Unexpected errors: ${errors.map { it.message }}")
		val config = assertNotNull(song.drumTrackConfig)
		assertTrue(config.drumEvents.isEmpty())
		assertEquals(110.0, config.fallbackBpm, 0.001)

		// Drum pattern file's {bpm} is used as fallback when the song has no {bpm},
		// and overridden when the song does specify {bpm}
		val tempoPatternFile = parsePatternFile(
			"""
			{drum_file:SlowBlues}
			{kit:StandardRock}
			{bpm:84.5}
			{pattern:1, subdivision=4}
			kick: X... | .... | X... | ....
			"""
		)
		assertTrue(tempoPatternFile.errors.isEmpty())
		assertEquals(84.5, tempoPatternFile.program.defaultBpm, 0.001)
		val resolver = createResolver(patterns = listOf(tempoPatternFile))

		val [noBpmSong, noBpmErrors] = parseSongText(
			"""
			{title:No Song BPM}
			{drums:SlowBlues}
			Verse line 1
			""",
			resolver = resolver,
			scrollingMode = ScrollingMode.Manual
		)
		assertTrue(noBpmErrors.isEmpty())
		assertEquals(84.5, assertNotNull(noBpmSong.drumTrackConfig).fallbackBpm, 0.001)

		val [withBpmSong, withBpmErrors] = parseSongText(
			"""
			{title:Song Overrides BPM}
			{bpm:96}
			{drums:SlowBlues}
			Verse line 1
			""",
			resolver = resolver,
			scrollingMode = ScrollingMode.Manual
		)
		assertTrue(withBpmErrors.isEmpty())
		assertEquals(96.0, assertNotNull(withBpmSong.drumTrackConfig).fallbackBpm, 0.001)
	}

	@Test
	fun testSongParserNonBeatLinesIgnoreNonInitialDrumTags() {
		// Manual mode with initial {drum_pattern:1} keeps only the initial pattern at t=0
		val [manualSong, manualErrors] = parseSongText(
			"""
			{title:Manual With Initial Pattern}
			{bpm:110}
			{drums:RockGroove}
			{drum_pattern:1}
			Verse line 1
			{drum_fill}Verse line 2
			{drum_break}Verse line 3
			{drum_pattern:2}Verse line 4
			{drum_end}Verse line 5
			""",
			scrollingMode = ScrollingMode.Manual
		)
		assertTrue(manualErrors.isEmpty(), "Unexpected manual errors: ${manualErrors.map { it.message }}")
		val manualConfig = assertNotNull(manualSong.drumTrackConfig)
		assertEquals(1, manualConfig.drumEvents.size)
		assertEquals(0L, manualConfig.drumEvents[0].eventTime)
		assertEquals(DrumEventAction.SelectPattern("1"), manualConfig.drumEvents[0].action)

		// Smooth mode with initial {drum_pattern:2} on line 1 keeps only the initial pattern
		val [smoothSong, smoothErrors] = parseSongText(
			"""
			{title:Smooth With Initial Pattern}
			{time:01:00}
			{bpm:100}
			{drums:RockGroove}
			{drum_pattern:2}Line 1
			{drum_fill}Line 2
			{drum_pattern:1}Line 3
			{drum_end}Line 4
			""",
			scrollingMode = ScrollingMode.Smooth
		)
		assertTrue(smoothErrors.isEmpty(), "Unexpected smooth errors: ${smoothErrors.map { it.message }}")
		val smoothConfig = assertNotNull(smoothSong.drumTrackConfig)
		assertEquals(1, smoothConfig.drumEvents.size)
		assertEquals(0L, smoothConfig.drumEvents[0].eventTime)
		assertEquals(DrumEventAction.SelectPattern("2"), smoothConfig.drumEvents[0].action)

		// Mixed-mode song ignores drum tags on manual lines, keeps drum tags inside {beat_start}..{beat_stop}
		val [mixedSong, mixedErrors] = parseSongText(
			"""
			{title:Mixed Mode Drums}
			{bpm:120}
			{bpb:4}
			{drums:RockGroove}
			Manual intro line 1
			{drum_fill}Manual intro line 2
			{beat_start}
			{drum_pattern:1}Beat line 1,
			{drum_pattern:2}Beat line 2,
			{beat_stop}
			{drum_fill}Manual outro line 1
			{drum_end}Manual outro line 2
			"""
		)
		assertTrue(mixedErrors.isEmpty(), "Unexpected mixed errors: ${mixedErrors.map { it.message }}")
		val mixedConfig = assertNotNull(mixedSong.drumTrackConfig)
		assertEquals(
			listOf(
				DrumEventAction.SelectPattern("1"),
				DrumEventAction.SelectPattern("2")
			),
			mixedConfig.drumEvents.map { it.action }
		)
	}

	@Test
	fun testSongParserRejectsDisallowedDrumOffsets() {
		// Millisecond offsets on {drum_fill} and {drum_break} are rejected (beat-only >/< allowed)
		val [_, msErrors] = parseSongText(
			"""
			{title:Bad Offsets}
			{bpm:120}
			{bpb:4}
			{drums:RockGroove}
			{drum_pattern:1}Line one,
			{drum_fill;500}Line two,
			{drum_break;250}Line three,
			"""
		)
		assertEquals(2, msErrors.size)

		// Offsets on {drum_pattern} are rejected
		val [_, patternOffsetErrors] = parseSongText(
			"""
			{title:Bad Pattern Offset}
			{bpm:120}
			{bpb:4}
			{drums:RockGroove}
			{drum_pattern:1;>>}Line one,
			"""
		)
		assertEquals(1, patternOffsetErrors.size)
	}

	// ---- DrumTimelineCompiler tests ----

	@Test
	fun testTimelineCompilerIntroAndLeadInTransition() {
		val kitFile = sampleKitFile()
		val program = samplePatternFile().program
		val loadedKit = syntheticLoadedKit(sampleRate = 48_000)
		// 120 BPM => 0.5s/beat => 24,000 samples/beat
		val nanosPerBeat = 500_000_000L
		val config = DrumTrackConfig(
			program = program,
			kit = kitFile.kit,
			sampleFiles = emptyMap(),
			fillBehavior = DrumFillBehavior.Cycle,
			breakBehavior = DrumBreakBehavior.Ring,
			drumEvents = listOf(
				// First pattern at beat 0 -> plays 2-beat intro [0..2), then pattern 1 starts at beat 2
				DrumEvent(0L, DrumEventAction.SelectPattern("1")),
				// Switch to pattern 2 at beat 10 -> 2-beat transition 1 leads into beat 10 over [8..10)
				DrumEvent(10L * nanosPerBeat, DrumEventAction.SelectPattern("2")),
				// End at beat 14 -> plays 2-beat outro over [14..16)
				DrumEvent(14L * nanosPerBeat, DrumEventAction.End)
			),
			beatTimeline = makeBeatTimeline(20, 120.0),
			fallbackBpm = 120.0
		)

		val compiled = DrumTimelineCompiler.compile(config, loadedKit)
		val hhClosedIdx = loadedKit.pieceIndex("hh_closed")
		val kickIdx = loadedKit.pieceIndex("kick")
		val snareIdx = loadedKit.pieceIndex("snare")
		val crashIdx = loadedKit.pieceIndex("crash")

		fun hitsAtBeat(beat: Double): List<Int> {
			val targetSample = (beat * 24_000.0).toLong()
			return compiled.events
				.filter { abs(it.sampleIndex - targetSample) <= 2L }
				.mapNotNull { (it.action as? ScheduledDrumAction.Hit)?.pieceIndex }
		}

		// Intro [0, 2): hh_closed on beat 0 and beat 1, NO kick yet!
		assertEquals(listOf(hhClosedIdx), hitsAtBeat(0.0))
		assertEquals(listOf(hhClosedIdx), hitsAtBeat(1.0))

		// Pattern 1 begins right after intro at beat 2: hh_closed + kick!
		assertTrue(kickIdx in hitsAtBeat(2.0))
		assertTrue(hhClosedIdx in hitsAtBeat(2.0))

		// Lead-in transition [8, 10): transition:1 has snare at offset 0 (beat 8.0), 0.5 (beat 8.5),
		// and 16ths on beat 9 (9.0, 9.25, 9.5, 9.75), with NO pattern 1 kick at beat 8.0!
		assertEquals(listOf(snareIdx), hitsAtBeat(8.0))
		assertEquals(listOf(snareIdx), hitsAtBeat(9.25))
		assertEquals(listOf(snareIdx), hitsAtBeat(9.75))

		// Pattern 2 lands right on beat 10 with crash + kick!
		val beat10Hits = hitsAtBeat(10.0)
		assertTrue(crashIdx in beat10Hits)
		assertTrue(kickIdx in beat10Hits)

		// Outro at beat 14: crash + kick, and nothing after beat 16!
		val beat14Hits = hitsAtBeat(14.0)
		assertTrue(crashIdx in beat14Hits)
		assertTrue(kickIdx in beat14Hits)
		assertTrue(compiled.events.none { it.sampleIndex >= 16L * 24_000L })
	}

	@Test
	fun testDrumPatternSkipIntroAndTransition() {
		// Parse {drum_pattern:1, false} and {drum_pattern:2, false} in song text
		val [song, errors] = parseSongText(
			"""
			{title:No Transition Switch}
			{bpm:120}
			{bpb:4}
			{bpl:1}
			{drums:RockGroove}
			{drum_pattern:1, false}Line 1
			{drum_pattern:2, false}Line 2
			{drum_pattern:1, true}Line 3
			"""
		)
		assertTrue(errors.isEmpty(), "Unexpected errors: ${errors.map { it.message }}")
		val config = assertNotNull(song.drumTrackConfig)
		assertEquals(
			listOf(
				DrumEventAction.SelectPattern("1", playTransition = false),
				DrumEventAction.SelectPattern("2", playTransition = false),
				DrumEventAction.SelectPattern("1", playTransition = true)
			),
			config.drumEvents.map { it.action }
		)

		val loadedKit = syntheticLoadedKit(sampleRate = 48_000)
		val compiled = DrumTimelineCompiler.compile(config, loadedKit)
		val kickIdx = loadedKit.pieceIndex("kick")
		val snareIdx = loadedKit.pieceIndex("snare")
		val crashIdx = loadedKit.pieceIndex("crash")

		fun hitsAtBeat(beat: Double): List<Int> {
			val targetSample = (beat * 24_000.0).toLong()
			return compiled.events
				.filter { abs(it.sampleIndex - targetSample) <= 2L }
				.mapNotNull { (it.action as? ScheduledDrumAction.Hit)?.pieceIndex }
		}

		// First pattern has playTransition = false -> skips 2-beat intro, Pattern 1 kick hits right at beat 0.0!
		assertTrue(kickIdx in hitsAtBeat(0.0))

		// Switch to Pattern 2 at beat 4 has playTransition = false -> skips 2-beat transition (snare 16ths on beat 3.25),
		// keeps Pattern 1 kick at beat 2.0, and lands Pattern 2 crash+kick right on beat 4.0!
		assertTrue(kickIdx in hitsAtBeat(2.0))
		assertTrue(snareIdx !in hitsAtBeat(3.25))
		assertTrue(crashIdx in hitsAtBeat(4.0))
		assertTrue(kickIdx in hitsAtBeat(4.0))

		// Switch back to Pattern 1 at beat 8 has playTransition = true -> transition snare 16ths DO play on beat 7.25!
		assertTrue(snareIdx in hitsAtBeat(7.25))

		// Invalid second parameter reports a parse error
		val [_, badParamErrors] = parseSongText(
			"""
			{title:Bad Pattern Param}
			{bpm:120}
			{bpb:4}
			{drums:RockGroove}
			{drum_pattern:1, maybe}Line 1
			"""
		)
		assertEquals(1, badParamErrors.size)
	}

	@Test
	fun testTimelineCompilerFillCyclingAndBreakRingVsCut() {
		val kitFile = sampleKitFile()
		val program = samplePatternFile().program.copy(intro = null)
		val loadedKit = syntheticLoadedKit(sampleRate = 48_000)
		val nanosPerBeat = 500_000_000L

		fun compileWithBreak(breakBehavior: DrumBreakBehavior, overrideCut: Boolean?) =
			DrumTimelineCompiler.compile(
				DrumTrackConfig(
					program = program,
					kit = kitFile.kit,
					sampleFiles = emptyMap(),
					fillBehavior = DrumFillBehavior.Cycle,
					breakBehavior = breakBehavior,
					drumEvents = listOf(
						DrumEvent(0L, DrumEventAction.SelectPattern("1")),
						// First fill end-aligned at beat 4 (2 beats -> [2..4)): picks fill 1 (snare 16ths)
						DrumEvent(4L * nanosPerBeat, DrumEventAction.Fill(null)),
						// Second fill end-aligned at beat 8 (2 beats -> [6..8)): cycles to fill 2 (tom1 16ths)
						DrumEvent(8L * nanosPerBeat, DrumEventAction.Fill(null)),
						// Break at beat 9 (mid-bar of loop [8..12)) -> silent [9..12), resumes beat 12!
						DrumEvent(9L * nanosPerBeat, DrumEventAction.Break(overrideCut)),
						DrumEvent(16L * nanosPerBeat, DrumEventAction.End)
					),
					beatTimeline = makeBeatTimeline(20, 120.0),
					fallbackBpm = 120.0
				),
				loadedKit,
				Random(42)
			)

		val ringCompiled = compileWithBreak(DrumBreakBehavior.Ring, null)
		val cutCompiled = compileWithBreak(DrumBreakBehavior.Ring, true)
		val defaultCutCompiled = compileWithBreak(DrumBreakBehavior.Cut, null)

		val snareIdx = loadedKit.pieceIndex("snare")
		val tom1Idx = loadedKit.pieceIndex("tom1")
		val kickIdx = loadedKit.pieceIndex("kick")

		// First fill at beat 2.25 -> fill 1 (snare)
		assertTrue(
			ringCompiled.events.any {
				abs(it.sampleIndex - (2.25 * 24_000).toLong()) <= 2 &&
					(it.action as? ScheduledDrumAction.Hit)?.pieceIndex == snareIdx
			}
		)
		// Second fill at beat 6.25 -> cycled to fill 2 (tom1)
		assertTrue(
			ringCompiled.events.any {
				abs(it.sampleIndex - (6.25 * 24_000).toLong()) <= 2 &&
					(it.action as? ScheduledDrumAction.Hit)?.pieceIndex == tom1Idx
			}
		)

		// Break at beat 9: NO hits in [9..12), resumes kick on beat 12!
		assertTrue(
			ringCompiled.events.none {
				it.sampleIndex in (9L * 24_000L) until (12L * 24_000L) &&
					it.action is ScheduledDrumAction.Hit
			}
		)
		assertTrue(
			ringCompiled.events.any {
				abs(it.sampleIndex - 12L * 24_000L) <= 2 &&
					(it.action as? ScheduledDrumAction.Hit)?.pieceIndex == kickIdx
			}
		)

		// Ring break does NOT emit CutAll; explicit true override and Cut default DO emit CutAll at beat 9!
		assertFalse(ringCompiled.events.any { it.action is ScheduledDrumAction.CutAll })
		assertTrue(cutCompiled.events.any { it.action is ScheduledDrumAction.CutAll && abs(it.sampleIndex - 9L * 24_000L) <= 2 })
		assertTrue(defaultCutCompiled.events.any { it.action is ScheduledDrumAction.CutAll && abs(it.sampleIndex - 9L * 24_000L) <= 2 })
	}

	// ---- DrumSampleLoader & DrumMixer tests ----

	@Test
	fun testSampleLoaderResamplingAndStereoPanning() {
		val fakeDecoder = object : AudioPcmDecoder {
			override fun decode(
				file: File,
				isCancelled: () -> Boolean,
				onFormat: (sampleRate: Int) -> Unit,
				consumer: PcmChunkConsumer
			) {
				onFormat(24_000)
				consumer.onSamples(FloatArray(100) { 0.5f }, 100)
			}
		}
		val dummyFile = File.createTempFile("pan_test", ".wav").apply { deleteOnExit() }
		val kit = DrumKit(
			name = "PanKit",
			pieces = mapOf(
				"left" to DrumKitPiece("left", "a.wav", volume = 1.0f, pan = -1.0f),
				"right" to DrumKitPiece("right", "a.wav", volume = 1.0f, pan = 1.0f)
			)
		)
		val config = DrumTrackConfig(
			program = samplePatternFile().program,
			kit = kit,
			sampleFiles = mapOf("left" to dummyFile, "right" to dummyFile),
			fillBehavior = DrumFillBehavior.Cycle,
			breakBehavior = DrumBreakBehavior.Ring,
			drumEvents = emptyList(),
			beatTimeline = emptyList(),
			fallbackBpm = 120.0
		)

		val loaded = DrumSampleLoader(fakeDecoder).load(config, targetSampleRate = 48_000)
		val leftPiece = loaded.pieces[loaded.pieceIndex("left")]
		val rightPiece = loaded.pieces[loaded.pieceIndex("right")]

		// Resampled 24k -> 48k doubles length from 100 to 200
		assertEquals(200, leftPiece.samples.size)
		// Full left pan: gainL ~= 1.0, gainR ~= 0.0
		assertTrue(leftPiece.gainLeft > 0.99f && leftPiece.gainRight < 0.01f)
		// Full right pan: gainL ~= 0.0, gainR ~= 1.0
		assertTrue(rightPiece.gainLeft < 0.01f && rightPiece.gainRight > 0.99f)
	}

	@Test
	fun testMixerChokeGroupAndCutAllAndSoftClip() {
		// 48 kHz -> 20 ms choke fade = 960 samples; open hi-hat sample is 24,000 samples long
		val loadedKit = syntheticLoadedKit(sampleRate = 48_000, sampleLength = 24_000)
		val mixer = DrumMixer(loadedKit)
		val hhOpenIdx = loadedKit.pieceIndex("hh_open")
		val hhClosedIdx = loadedKit.pieceIndex("hh_closed")

		// Trigger open hi-hat
		mixer.trigger(hhOpenIdx, 1.0f)
		assertEquals(1, mixer.activeVoiceCount)

		// Render 256 frames -> open hi-hat ringing steadily
		val buf = FloatArray(256 * 2)
		mixer.render(buf, 0, 256, 1.0f)
		assertTrue(buf.any { abs(it) > 0.1f })

		// Trigger closed hi-hat (same choke group) with tiny 100-sample closed piece? Here both are 24k,
		// so after 1000 frames (>20ms), the open hi-hat voice must have finished fading out!
		mixer.trigger(hhClosedIdx, 1.0f)
		assertEquals(2, mixer.activeVoiceCount)
		val chokeBuf = FloatArray(1024 * 2)
		mixer.render(chokeBuf, 0, 1024, 1.0f)
		assertEquals(1, mixer.activeVoiceCount, "Open hi-hat should have been choked within 20ms")

		// cutAll fades out all remaining voices within ~10ms (480 samples)
		mixer.cutAll(fadeMs = 10f)
		val cutBuf = FloatArray(600 * 2)
		mixer.render(cutBuf, 0, 600, 1.0f)
		assertEquals(0, mixer.activeVoiceCount)

		// Polyphony stress + soft clipping stays strictly in [-1, 1]
		repeat(32) { mixer.trigger(hhOpenIdx, 1.0f) }
		assertEquals(DrumMixer.DEFAULT_MAX_VOICES, mixer.activeVoiceCount)
		mixer.render(buf, 0, 256, 1.0f)
		assertTrue(buf.all { it in -1.0f..1.0f })
	}

	// ---- DrumSequencer live MIDI & scripted mode tests ----

	@Test
	fun testSequencerManualModeSilentUntilMidiStartAndLiveControl() {
		val kitFile = sampleKitFile()
		val program = samplePatternFile().program
		val loadedKit = syntheticLoadedKit(sampleRate = 48_000, sampleLength = 2400)
		val config = DrumTrackConfig(
			program = program,
			kit = kitFile.kit,
			sampleFiles = emptyMap(),
			fillBehavior = DrumFillBehavior.Cycle,
			breakBehavior = DrumBreakBehavior.Cut,
			drumEvents = emptyList(), // Manual mode: no scripted tags!
			beatTimeline = emptyList(),
			fallbackBpm = 120.0 // 24,000 samples/beat
		)

		val sequencer = DrumSequencer(config, loadedKit)
		val block = FloatArray(256 * 2)

		// Starts in manual mode -> completely silent until MIDI triggers it
		sequencer.enqueue(LiveDrumCommand.Start(0L))
		repeat(10) {
			sequencer.renderBlock(block, 256, 1.0f)
			assertTrue(block.all { it == 0f }, "Manual-mode drum machine must stay silent until MIDI trigger")
		}
		assertNull(sequencer.activePatternId)

		// MIDI NextPattern starts Intro -> Pattern 1 immediately
		sequencer.enqueue(LiveDrumCommand.NextPattern)
		sequencer.renderBlock(block, 256, 1.0f)
		assertEquals("1", sequencer.activePatternId)
		assertTrue(block.any { it != 0f }, "Intro hit should trigger immediately on MIDI start")

		// Advance 3 beats (72,000 samples) -> intro (2 beats) finishes, now in Pattern 1
		repeat(300) { sequencer.renderBlock(block, 256, 1.0f) }
		assertEquals("1", sequencer.activePatternId)

		// MIDI Break (cut mode) -> cuts ringing voices cleanly
		sequencer.enqueue(LiveDrumCommand.Break())
		repeat(3) { sequencer.renderBlock(block, 256, 1.0f) } // > 10 ms fade
		assertFalse(sequencer.hasActiveVoices, "Cut break should silence active voices within 10ms")

		// MIDI SelectPatternNumber(2) -> waits for next beat boundary + plays 2-beat transition -> Pattern 2
		sequencer.enqueue(LiveDrumCommand.SelectPatternNumber(2))
		repeat(350) { sequencer.renderBlock(block, 256, 1.0f) }
		assertEquals("2", sequencer.activePatternId)

		// MIDI End -> waits for next beat boundary + plays 2-beat outro -> stops
		sequencer.enqueue(LiveDrumCommand.End)
		repeat(350) { sequencer.renderBlock(block, 256, 1.0f) }
		assertNull(sequencer.activePatternId)
		assertFalse(sequencer.isActivelyPlaying)
	}

	@Test
	fun testDrumResolutionErrorsAppearOnStartScreen() {
		val songText = """
			{title: Missing Drums Song}
			{bpm: 120}
			{bpb: 4}
			{bpl: 1}
			{drums: DoesNotExist}
			{drum_pattern: 1}[G]Hello world
		"""
		val [song, errors] = parseSongText(songText)
		assertNull(song.drumTrackConfig)
		assertTrue(errors.isNotEmpty(), "Expected missing drum file error")
		val startScreenText = song.startScreenStrings.joinToString("\n") { it.text }
		assertTrue(
			startScreenText.contains("DoesNotExist"),
			"Expected drum resolution error to appear on the start screen, got:\n$startScreenText"
		)
	}

	@Test
	fun testSampleLoaderSkipsUnusedKitPiecesWithMissingSamples() {
		val bigKit = parseKit(
			"""
			{drum_kit: BigKit}
			{piece: kick, kick.wav}
			{piece: snare, snare.wav}
			{piece: unused_perc, missing_perc.wav}
			"""
		)
		val simplePattern = parsePatternFile(
			"""
			{drum_file: SimpleBeat}
			{kit: BigKit}
			{pattern: 1, subdivision=4}
			kick:  X... | ....
			snare: .... | X...
			"""
		)
		val dummyWav = File.createTempFile("present_sample", ".wav").apply { deleteOnExit() }
		val resolver = object : SupportFileResolver {
			override fun getMappedAudioFiles(filename: String): List<AudioFile> =
				if (filename.equals("missing_perc.wav", ignoreCase = true))
					emptyList()
				else
					listOf(AudioFile(CachedFile(dummyWav, filename, filename, Date(), "h", emptyList()), 1000L))

			override fun getMappedImageFiles(filename: String): List<ImageFile> = emptyList()
			override fun getDrumKitFile(name: String): DrumKitFile? =
				if (bigKit.normalizedKitName == name.normalize()) bigKit else null
			override fun getDrumPatternFile(name: String): DrumPatternFile? =
				if (simplePattern.normalizedDrumFileName == name.normalize()) simplePattern else null
		}

		val songText = """
			{title: Unused Piece Test}
			{bpm: 130}
			{bpb: 4}
			{bpl: 1}
			{drums: SimpleBeat}
			{drum_pattern: 1}[G]Test line
		"""
		val [song, errors] = parseSongText(songText, resolver = resolver)
		assertTrue(errors.isEmpty(), "Missing unused piece should not report an error: ${errors.map { it.message }}")
		val config = assertNotNull(song.drumTrackConfig)
		assertEquals(setOf("kick", "snare"), config.sampleFiles.keys)

		val fakeDecoder = object : AudioPcmDecoder {
			override fun decode(
				file: File,
				isCancelled: () -> Boolean,
				onFormat: (sampleRate: Int) -> Unit,
				consumer: PcmChunkConsumer
			) {
				onFormat(48_000)
				consumer.onSamples(FloatArray(128) { 0.5f }, 128)
			}
		}
		val loaded = DrumSampleLoader(fakeDecoder).load(config, targetSampleRate = 48_000)
		assertTrue(loaded.pieceIndex("kick") >= 0)
		assertTrue(loaded.pieceIndex("snare") >= 0)
		assertEquals(-1, loaded.pieceIndex("unused_perc"))

		val sequencer = DrumSequencer(config, loaded)
		sequencer.enqueue(LiveDrumCommand.Start(0L))
		val block = FloatArray(256 * 2)
		sequencer.renderBlock(block, 256, 1.0f)
		assertTrue(block.any { it != 0f }, "Kick hit at beat 0 should render audible output")
	}

	@Test
	fun testWavReadDurationNanos() {
		val sampleRate = 48_000
		val frames = 24_000 // exactly 0.5 seconds
		val dataBytes = frames * 2 // 16-bit mono
		val wavFile = File.createTempFile("dur_test", ".wav").apply { deleteOnExit() }
		java.io.DataOutputStream(wavFile.outputStream().buffered()).use { out ->
			fun writeLeInt(v: Int) {
				out.write(v and 0xFF)
				out.write((v ushr 8) and 0xFF)
				out.write((v ushr 16) and 0xFF)
				out.write((v ushr 24) and 0xFF)
			}
			fun writeLeShort(v: Int) {
				out.write(v and 0xFF)
				out.write((v ushr 8) and 0xFF)
			}
			out.writeBytes("RIFF")
			writeLeInt(36 + dataBytes)
			out.writeBytes("WAVE")
			out.writeBytes("fmt ")
			writeLeInt(16)
			writeLeShort(1) // PCM
			writeLeShort(1) // mono
			writeLeInt(sampleRate)
			writeLeInt(sampleRate * 2)
			writeLeShort(2)
			writeLeShort(16)
			out.writeBytes("data")
			writeLeInt(dataBytes)
			out.write(ByteArray(dataBytes))
		}

		val durationNanos = com.stevenfrew.beatprompter.audio.tempo.WavPcmDecoder.readDurationNanos(wavFile)
		assertEquals(500_000_000L, durationNanos)

		val nonWav = File.createTempFile("not_wav", ".txt").apply {
			deleteOnExit()
			writeText("{title: Not A Wav}")
		}
		assertNull(com.stevenfrew.beatprompter.audio.tempo.WavPcmDecoder.readDurationNanos(nonWav))
	}

	@Test
	fun testNamedSectionTransitionsWithAsciiAndUnicodeArrow() {
		val patternFile = parsePatternFile(
			"""
			{drum_file: NamedGroove}
			{kit: TestKit}

			{pattern: Verse, subdivision=4, transitions=Verse→Chorus}
			kick:  X... | .... | X... | ....

			{pattern: Chorus, subdivision=4}
			kick:  X... | X... | X... | X...

			{pattern: Verse 1, subdivision=4}
			kick:  X... | .... | X... | ....

			{pattern: Big Chorus, subdivision=4}
			kick:  X... | X... | X... | X...

			{transition: Verse → Chorus, subdivision=4}
			snare: .... | xXXX

			{transition: Verse 1 → Big Chorus, subdivision=4}
			snare: X... | xXXX

			{transition: Big Chorus -> Verse 1, subdivision=4}
			tom_low: .... | xxxx

			{transition: Big Chorus→Big Chorus, subdivision=4}
			crash: X... | ....
			"""
		)
		assertTrue(
			patternFile.errors.isEmpty(),
			"Unexpected pattern errors: ${patternFile.errors.map { it.message }}"
		)
		val program = patternFile.program

		val simpleArrow = assertNotNull(program.getTransition("Verse", "Chorus"))
		assertEquals("Verse → Chorus", simpleArrow.id)
		assertEquals("verse->chorus", simpleArrow.normalizedId)

		val verseToChorus = assertNotNull(program.getTransition("Verse 1", "Big Chorus"))
		assertEquals("Verse 1 → Big Chorus", verseToChorus.id)
		assertEquals("verse 1->big chorus", verseToChorus.normalizedId)

		val chorusToVerse = assertNotNull(program.getTransition("Big Chorus", "Verse 1"))
		assertEquals("Big Chorus -> Verse 1", chorusToVerse.id)
		assertEquals("big chorus->verse 1", chorusToVerse.normalizedId)

		val chorusToSelf = assertNotNull(program.getDirectTransition("Big Chorus", "Big Chorus"))
		assertEquals("Big Chorus→Big Chorus", chorusToSelf.id)
	}
}
