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
		val (songVar2, errors) = TestUtils.parseSong(songFile, ScrollingMode.Beat, variation = "Var2")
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