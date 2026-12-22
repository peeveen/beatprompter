package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.SongFile
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.midi.TapTempoCalculator
import com.stevenfrew.beatprompter.mock.MockPreferences
import com.stevenfrew.beatprompter.song.ScrollingMode
import com.stevenfrew.beatprompter.song.Song
import java.io.File
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TestPlayDialogMidiClock {
	init {
		TestUtils.init()
	}

	private fun createTempSongFile(songText: String): File =
		File.createTempFile("test_midi_clock", ".txt").apply {
			deleteOnExit()
			writeText(songText.trimIndent())
		}

	private fun createSongFile(songText: String): SongFile {
		val tempFile = createTempSongFile(songText)
		val cachedFile = CachedFile(
			tempFile,
			tempFile.path,
			tempFile.name,
			Date(tempFile.lastModified()),
			"testContentHash",
			listOf(tempFile.parent ?: "")
		)
		return SongInfoParser(cachedFile).parse()
	}

	private fun parseSong(
		songText: String,
		scrollingMode: ScrollingMode = ScrollingMode.Beat,
		variation: String? = null,
		prefSendMidiClock: Boolean = false,
		sendMidiClockOverride: Boolean? = null,
		manualClockBpm: Double = 0.0
	): Song {
		val previousPreferences = BeatPrompter.preferences
		BeatPrompter.preferences = MockPreferences(sendMIDIClock = prefSendMidiClock)
		return try {
			TestUtils.parseSong(
				createTempSongFile(songText),
				scrollingMode = scrollingMode,
				variation = variation,
				sendMidiClockOverride = sendMidiClockOverride,
				manualClockBpm = manualClockBpm
			).first
		} finally {
			BeatPrompter.preferences = previousPreferences
		}
	}

	@Test
	fun testTapTempoConsistentAndAveragedTaps() {
		val calc = TapTempoCalculator()
		assertNull(calc.tap(1000L))
		assertEquals(120, calc.tap(1500L))
		assertEquals(120, calc.tap(2000L))
		// Intervals: 500, 500, 700 -> avg 566.67ms -> 106 BPM
		assertEquals(106, calc.tap(2700L))
	}

	@Test
	fun testTapTempoClampsToValidRange() {
		val calc = TapTempoCalculator()
		assertNull(calc.tap(0L))
		// 1500ms = 40 BPM -> clamped to MIN_BPM (50)
		assertEquals(TapTempoCalculator.MIN_BPM, calc.tap(1500L))

		calc.reset()
		assertNull(calc.tap(0L))
		// 200ms = 300 BPM -> clamped to MAX_BPM (240)
		assertEquals(TapTempoCalculator.MAX_BPM, calc.tap(200L))
	}

	@Test
	fun testTapTempoResetsAfterTimeoutAndRollingWindow() {
		val calc = TapTempoCalculator()
		assertNull(calc.tap(0L))
		assertEquals(120, calc.tap(500L))
		// Gap > 2000ms resets history
		assertNull(calc.tap(3000L))
		// Next tap at 3600ms -> 600ms interval -> 100 BPM (old 500ms interval is gone)
		assertEquals(100, calc.tap(3600L))

		// Fill beyond MAX_INTERVALS (6) with 400ms taps (150 BPM) to verify rolling average converges
		var t = 3600L
		repeat(TapTempoCalculator.MAX_INTERVALS) {
			t += 400L
			calc.tap(t)
		}
		assertEquals(150, calc.tap(t + 400L))
	}

	@Test
	fun testTapTempoHandlesResetAndNonMonotonicTimestamp() {
		val calc = TapTempoCalculator()
		assertNull(calc.tap(1000L))
		assertEquals(120, calc.tap(1500L))
		calc.reset()
		assertNull(calc.tap(2000L))
		// Same or earlier timestamp resets
		assertNull(calc.tap(2000L))
		assertEquals(100, calc.tap(2600L))
	}

	@Test
	fun testSongInfoParserTracksSendMidiClockPerVariation() {
		val songFile = createSongFile(
			"""
			{title: Variation Clock Test}
			{variations: Live, Acoustic, Default}
			{bpm: 120}
			{bpb: 4}
			{bpl: 1}
			{start_of_variation: Live}
			{send_midi_clock}
			{end_of_variation}
			{start_of_variation: Acoustic}
			{send_midi_clock: false}
			{end_of_variation}
			Line one
			"""
		)
		assertTrue(songFile.errors.isEmpty(), "Expected no errors, got: ${songFile.errors.map { it.message }}")
		assertEquals(true, songFile.getSendMidiClock("Live"))
		assertEquals(false, songFile.getSendMidiClock("Acoustic"))
		assertNull(songFile.getSendMidiClock("Default"))

		val plainSongFile = createSongFile(
			"""
			{title: Plain Info Test}
			Line one
			"""
		)
		assertNull(plainSongFile.getSendMidiClock(plainSongFile.defaultVariation))
	}

	@Test
	fun testSendMidiClockTagBooleanValuesAndInvalidValue() {
		val trueSong = """
			{title: Explicit True}
			{bpm: 120}
			{bpb: 4}
			{bpl: 1}
			{send_midi_clock: true}
			Line one
		"""
		val falseSong = """
			{title: Explicit False}
			{bpm: 120}
			{bpb: 4}
			{bpl: 1}
			{send_midi_clock: False}
			Line one
		"""
		val invalidSong = createSongFile(
			"""
			{title: Invalid Clock Value}
			{bpm: 120}
			{bpb: 4}
			{bpl: 1}
			{send_midi_clock: maybe}
			Line one
			"""
		)

		// {send_midi_clock: true} overrides global false
		assertTrue(parseSong(trueSong, prefSendMidiClock = false, sendMidiClockOverride = null).sendMidiClock)
		// {send_midi_clock: false} overrides global true
		assertFalse(parseSong(falseSong, prefSendMidiClock = true, sendMidiClockOverride = null).sendMidiClock)
		// Play dialog override still takes precedence over {send_midi_clock: false}
		assertTrue(parseSong(falseSong, prefSendMidiClock = false, sendMidiClockOverride = true).sendMidiClock)
		// Invalid value produces a parse error
		assertTrue(invalidSong.errors.isNotEmpty())
	}

	@Test
	fun testSendMidiClockOverrideAndPreferenceFallback() {
		val plainSong = """
			{title: Plain Song}
			{bpm: 120}
			{bpb: 4}
			{bpl: 1}
			Line one
		"""
		val taggedSong = """
			{title: Tagged Song}
			{bpm: 120}
			{bpb: 4}
			{bpl: 1}
			{send_midi_clock}
			Line one
		"""

		// No override: follows directive ?: preference
		assertFalse(parseSong(plainSong, prefSendMidiClock = false, sendMidiClockOverride = null).sendMidiClock)
		assertTrue(parseSong(plainSong, prefSendMidiClock = true, sendMidiClockOverride = null).sendMidiClock)
		assertTrue(parseSong(taggedSong, prefSendMidiClock = false, sendMidiClockOverride = null).sendMidiClock)

		// Override true enables even when preference and directive are false
		assertTrue(parseSong(plainSong, prefSendMidiClock = false, sendMidiClockOverride = true).sendMidiClock)

		// Override false disables even when preference and directive are true
		assertFalse(parseSong(taggedSong, prefSendMidiClock = true, sendMidiClockOverride = false).sendMidiClock)
	}

	@Test
	fun testSmoothModeNeverSendsMidiClock() {
		val taggedSong = """
			{title: Smooth Clock Test}
			{time: 180}
			{send_midi_clock}
			Line one
			Line two
		"""
		val song = parseSong(
			taggedSong,
			scrollingMode = ScrollingMode.Smooth,
			prefSendMidiClock = true,
			sendMidiClockOverride = true
		)
		assertFalse(song.sendMidiClock)
	}

	@Test
	fun testManualModeClockBpmWithAndWithoutSongBpm() {
		val noBpmSong = """
			{title: Manual Only Song}
			Line one
			Line two
		"""
		val manualWithCustomBpm = parseSong(
			noBpmSong,
			scrollingMode = ScrollingMode.Manual,
			sendMidiClockOverride = true,
			manualClockBpm = 135.0
		)
		assertTrue(manualWithCustomBpm.manualMode)
		assertTrue(manualWithCustomBpm.sendMidiClock)
		assertEquals(0.0, manualWithCustomBpm.bpm)
		assertEquals(135.0, manualWithCustomBpm.manualClockBpm)
		assertEquals(135.0, manualWithCustomBpm.effectiveManualClockBpm)

		val songWithBpm = """
			{title: Manual Song With BPM}
			{bpm: 112}
			Line one
			Line two
		"""
		val manualWithSongBpm = parseSong(
			songWithBpm,
			scrollingMode = ScrollingMode.Manual,
			sendMidiClockOverride = true,
			manualClockBpm = 0.0
		)
		assertTrue(manualWithSongBpm.manualMode)
		assertTrue(manualWithSongBpm.sendMidiClock)
		assertEquals(112.0, manualWithSongBpm.bpm)
		assertEquals(0.0, manualWithSongBpm.manualClockBpm)
		assertEquals(112.0, manualWithSongBpm.effectiveManualClockBpm)
	}
}
