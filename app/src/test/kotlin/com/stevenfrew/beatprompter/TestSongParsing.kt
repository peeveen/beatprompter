package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.parse.InvalidBeatPrompterFileException
import com.stevenfrew.beatprompter.song.ScrollingMode
import org.junit.jupiter.api.assertThrows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestSongParsing {
	init {
		TestUtils
	}

	@Test
	fun testNoLines() {
		val songFile = TestUtils.getTestFile("songs", "001-NoLines.txt")
		val exception = assertThrows<InvalidBeatPrompterFileException> { TestUtils.parseSong(songFile) }
		assertEquals(R.string.no_lines_in_song_file.toString(), exception.message)
	}

	@Test
	fun testBarsAndCommasOnSameLine() {
		TestUtils.testSongFileEvents("002-BarsAndCommasSameLine.txt")
	}

	@Test
	fun testTimingTrickery() {
		TestUtils.testSongFileEvents("003-TimingTrickery.txt")
	}

	@Test
	fun testScrollbeatWithBPBChange() {
		TestUtils.testSongFileEvents("004-Scrollbeat&BPBChange.txt")
	}

	@Test
	fun testBPBChange1() {
		TestUtils.testSongFileEvents("005-BPBChange1.txt")
	}

	@Test
	fun testBPBChange2() {
		TestUtils.testSongFileEvents("006-BPBChange2.txt")
	}

	@Test
	fun testScrollbeat() {
		TestUtils.testSongFileEvents("007-Scrollbeat.txt")
	}

	@Test
	fun testBPBReductionWithScrollbeatAdjustments() {
		TestUtils.testSongFileEvents("008-BPBReductionWithScrollbeatAdjustments.txt")
	}

	@Test
	fun testNoTitle() {
		val songFile = TestUtils.getTestFile("songs", "009-NoTitle.txt")
		val exception = assertThrows<InvalidBeatPrompterFileException> { TestUtils.parseSong(songFile) }
		assertEquals("${R.string.noTitleFound} 009-NoTitle.txt", exception.message)
	}

	@Test
	fun testSmoothScrolling() {
		TestUtils.testSongFileEvents("010-SmoothScrolling.txt", ScrollingMode.Smooth) {
			assertTrue(it.isSmoothScrollable)
		}
	}

	@Test
	fun testCustomTimeSmoothScrolling() {
		val songFile = TestUtils.getTestFile("songs", "002-BarsAndCommasSameLine.txt")
		val customTimeNano = com.stevenfrew.beatprompter.util.Utils.milliToNano(120000L)
		val parseResult = TestUtils.parseSong(
			songFile,
			ScrollingMode.Smooth,
			customTime = customTimeNano
		)
		val song = parseResult.first
		val errors = parseResult.second
		assertTrue(errors.isEmpty())
		assertTrue(song.smoothMode)
	}

	@Test
	fun testSymbolicTitleTag() {
		val titleTag = com.stevenfrew.beatprompter.cache.parse.tag.song.TitleTag(
			"title",
			1,
			0,
			"Song Title, with a comma"
		)
		assertEquals("Song Title, with a comma", titleTag.title)

		val symTitleTag = com.stevenfrew.beatprompter.cache.parse.tag.song.SymbolicTitleTag(
			"symtitle",
			2,
			0,
			"Symbolic Title"
		)
		assertEquals("Symbolic Title", symTitleTag.symbolicTitle)
	}

	@Test
	fun testPlaceholderPreprocessing() {
		val tempFile = java.io.File.createTempFile("test_placeholders", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: My Main Title}
				{symtitle: My Sym Title}
				Line 1: [[title]]
				Line 2: [[symtitle]]
				Line 3: [[TITLE]] and [[SYMTITLE]]
				""".trimIndent()
			)
		}
		val parseResult = TestUtils.parseSong(tempFile)
		val song = parseResult.first
		val errors = parseResult.second
		assertTrue(errors.isEmpty())
		assertEquals("My Main Title", song.songInfo.title)
		assertEquals("My Sym Title", song.songInfo.symbolicTitle)

		val errorTempFile = java.io.File.createTempFile("test_placeholders_error", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				Line 1: [[title]]
				{title: Late Title}
				""".trimIndent()
			)
		}
		val errorParseResult = TestUtils.parseSong(errorTempFile)
		val errorList = errorParseResult.second
		assertTrue(errorList.isNotEmpty())
	}

	@Test
	fun testAudioLatencyTag() {
		val tempFile = java.io.File.createTempFile("test_audio_latency", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Test Audio Latency}
				{audiolatency: 250}
				Some song text
				""".trimIndent()
			)
		}
		val parseResult = TestUtils.parseSong(tempFile)
		val song = parseResult.first
		val errors = parseResult.second
		assertTrue(errors.isEmpty())
		assertEquals(250, song.audioLatency)

		val badFile = java.io.File.createTempFile("test_audio_latency_bad", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Test Audio Latency Bad}
				{audiolatency: invalid}
				Some song text
				""".trimIndent()
			)
		}
		val badParseResult = TestUtils.parseSong(badFile)
		assertTrue(badParseResult.second.isNotEmpty())
	}

	@Test
	fun testTimeTrack() {
		TestUtils.testSongFileEvents("011-TimeTrack.txt", ScrollingMode.Smooth) {
			assertTrue(it.isSmoothScrollable)
		}
	}

	@Test
	fun testBeatStartStopScrollBeat() {
		TestUtils.testSongFileEvents("012-BeatStartStopScrollBeat.txt")
	}

	@Test
	fun testAudioNone() {
		val songFile = TestUtils.getTestFile("songs", "013-AudioNone.txt")
		val parseResult = TestUtils.parseSong(songFile, ScrollingMode.Beat, variation = "Var2")
		val songVar2 = parseResult.first
		val errors = parseResult.second
		assertTrue(errors.isEmpty())
		assertEquals(listOf("mock_audio.mp3"), songVar2.songInfo.audioFiles["Var1"])
		assertEquals(listOf("none"), songVar2.songInfo.audioFiles["Var2"])
		assertEquals(listOf("mock_audio.mp3"), songVar2.songInfo.audioFiles["Var3"])
		assertTrue(songVar2.audioEvents.isEmpty())
	}

	@Test
	fun testBeatStartOwnLine() {
		TestUtils.testSongFileEvents("014-BeatStartOwnLine.txt")
	}

	@Test
	fun testBeatStopOwnLine() {
		TestUtils.testSongFileEvents("015-BeatStopOwnLine.txt")
	}
}
