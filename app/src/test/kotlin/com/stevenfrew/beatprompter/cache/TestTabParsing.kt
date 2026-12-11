package com.stevenfrew.beatprompter.cache

import com.stevenfrew.beatprompter.TestUtils
import com.stevenfrew.beatprompter.cache.parse.tab.TabParser
import com.stevenfrew.beatprompter.cache.parse.tab.TabTechnique
import com.stevenfrew.beatprompter.cache.parse.tag.song.TabMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestTabParsing {
	init {
		TestUtils.toString()
	}

	@Test
	fun testTabParserBasic() {
		val rawLines = listOf(
			"e ---------------9-----------------------",
			"B ----------467---9----------------------",
			"G ---------------------------------------",
			"D ---4---4-------------------------------",
			"A -2---2-------------12 12 12 ------------",
			"E ---------------------------------------"
		)

		val tab = TabParser.parse(rawLines, TabMode.Static)
		assertEquals(TabMode.Static, tab.mode)
		assertEquals(6, tab.stringNames.size)
		assertTrue(tab.notes.isNotEmpty())

		val firstNote = tab.notes.minByOrNull { it.columnIndex }!!
		assertEquals(4, firstNote.stringIndex) // A string
		assertEquals(2, firstNote.fret)

		assertEquals(2, tab.minFret)
		assertEquals(12, tab.maxFret)
	}

	@Test
	fun testTabTechniques() {
		val rawLines = listOf(
			"e ------5h8p5--------",
			"B -----------12b14r12",
			"G -------------------",
			"D ------5/12---------",
			"A -------------------",
			"E -------------------"
		)

		val tab = TabParser.parse(rawLines, TabMode.Animated)
		assertEquals(TabMode.Animated, tab.mode)

		val slideNote = tab.notes.first { it.stringIndex == 3 }
		assertTrue(slideNote.technique is TabTechnique.Slide)
		val slide = slideNote.technique as TabTechnique.Slide
		assertEquals(12, slide.targetFret)

		val bendNote = tab.notes.first { it.stringIndex == 1 }
		assertTrue(bendNote.technique is TabTechnique.Bend)
		val bend = bendNote.technique as TabTechnique.Bend
		assertEquals(14, bend.targetFret)
		assertEquals(12, bend.releaseFret)
	}

	@Test
	fun testBendReleaseParsing() {
		val rawLines = listOf(
			"e --6br--6b7r--6b7r6--",
			"B --------------------"
		)

		val tab = TabParser.parse(rawLines, TabMode.Animated)
		val bend1 = tab.notes[0].technique as TabTechnique.Bend
		assertEquals(null, bend1.targetFret)
		assertEquals(6, bend1.releaseFret)

		val bend2 = tab.notes[1].technique as TabTechnique.Bend
		assertEquals(7, bend2.targetFret)
		assertEquals(6, bend2.releaseFret)

		val bend3 = tab.notes[2].technique as TabTechnique.Bend
		assertEquals(7, bend3.targetFret)
		assertEquals(6, bend3.releaseFret)
	}

	@Test
	fun testTabParsingInSong() {
		val songFile = java.io.File.createTempFile("test_song_tab", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Tab Test Song}
				{bpm: 120}{bpl: 2}
				{sot:animated}
				e ------5h8p5--------
				B -----------12b14---
				G -------------------
				D ------5/12---------
				A -------------------
				E -------------------
				{eot}
				Verse 1
				""".trimIndent()
			)
		}

		val parseResult = TestUtils.parseSong(songFile)
		val song = parseResult.first
		val errors = parseResult.second
		assertTrue(errors.isEmpty())
		val tabLine = song.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TabLine>().firstOrNull()
		assertTrue(tabLine != null)
		assertEquals(TabMode.Animated, tabLine.tab.mode)
	}

	@Test
	fun testDefaultStaticTabMode() {
		val songFile = java.io.File.createTempFile("test_song_tab_default", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Tab Default Test Song}
				{sot}
				e ------5h8p5--------
				B -----------12b14---
				G -------------------
				D ------5/12---------
				A -------------------
				E -------------------
				{eot}
				Verse 1
				""".trimIndent()
			)
		}

		val parseResult = TestUtils.parseSong(songFile)
		val song = parseResult.first
		val errors = parseResult.second
		assertTrue(errors.isEmpty())
		val tabLine = song.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TabLine>().firstOrNull()
		assertTrue(tabLine != null)
		assertEquals(TabMode.Static, tabLine.tab.mode)
	}

	@Test
	fun testAnimatedTabStepDelayParsing() {
		val songFile = java.io.File.createTempFile("test_song_tab_delay", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Tab Delay Test Song}
				{sot:animated, 300}
				e ------5h8p5--------
				B -----------12b14---
				G -------------------
				D ------5/12---------
				A -------------------
				E -------------------
				{eot}
				Verse 1
				""".trimIndent()
			)
		}

		val parseResult = TestUtils.parseSong(songFile)
		val song = parseResult.first
		val errors = parseResult.second
		assertTrue(errors.isEmpty())
		val tabLine = song.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TabLine>().firstOrNull()
		assertTrue(tabLine != null)
		assertEquals(TabMode.Animated, tabLine.tab.mode)
		assertEquals(300L, tabLine.tab.stepDelayMillis)
	}

	@Test
	fun testTrailingBarlineTabParsing() {
		val rawLines = listOf(
			"e|----------8-9-10/------------------------------------|",
			"B|------6-8---------12b14r12-14-14-14------------------|",
			"G|--5-7------------------------------------------------|"
		)

		val tab = TabParser.parse(rawLines, TabMode.Static)
		assertEquals(3, tab.stringNames.size)
		assertEquals("e", tab.stringNames[0])
		assertEquals("B", tab.stringNames[1])
		assertEquals("G", tab.stringNames[2])
		assertTrue(tab.notes.isNotEmpty())
	}

	@Test
	fun testOpenStringNoteParsing() {
		val rawLines = listOf(
			"e --0--5--7--8--",
			"B --------------",
			"G --------------"
		)

		val tab = TabParser.parse(rawLines, TabMode.Animated)
		val openNote = tab.notes.first { it.fret == 0 }
		assertEquals(0, openNote.fret)
		assertEquals(1, tab.minFret)
	}

	@Test
	fun testConsecutiveDigitsTabParsing() {
		val rawLines = listOf(
			"e --23579--",
			"B ---------",
			"G ---------"
		)

		val tab = TabParser.parse(rawLines, TabMode.Animated)
		val notesOnE = tab.notes.filter { it.stringIndex == 0 }
		assertEquals(5, notesOnE.size)
		assertEquals(2, notesOnE[0].fret)
		assertEquals(3, notesOnE[1].fret)
		assertEquals(5, notesOnE[2].fret)
		assertEquals(7, notesOnE[3].fret)
		assertEquals(9, notesOnE[4].fret)
	}

	@Test
	fun testUppercaseLetterFretParsing() {
		val rawLines = listOf(
			"e --A-B-C-CbE--",
			"B --------------",
			"G --------------"
		)

		val tab = TabParser.parse(rawLines, TabMode.Animated)
		val notesOnE = tab.notes.filter { it.stringIndex == 0 }
		assertEquals(4, notesOnE.size)
		assertEquals(10, notesOnE[0].fret) // A = 10
		assertEquals(11, notesOnE[1].fret) // B = 11
		assertEquals(12, notesOnE[2].fret) // C = 12
		assertEquals(12, notesOnE[3].fret) // C = 12
		assertTrue(notesOnE[3].technique is TabTechnique.Bend)
		val bend = notesOnE[3].technique as TabTechnique.Bend
		assertEquals(14, bend.targetFret) // E = 14
	}

	@Test
	fun testSingleStringAnimatedTabParsing() {
		val rawLines = listOf(
			"e ------5h8p5--------"
		)

		val tab = TabParser.parse(rawLines, TabMode.Animated)
		assertEquals(1, tab.stringNames.size)
		assertEquals("e", tab.stringNames[0])
		assertTrue(tab.notes.isNotEmpty())
	}

	@Test
	fun testOneBarTabDuration() {
		val songFileOneBar = java.io.File.createTempFile("test_song_tab_1bar", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: One Bar Tab Test Song}
				{bpm: 120}{bpb: 4}{bpl: 2}
				,{sot}
				e ------5h8p5--------
				B -----------12b14---
				G -------------------
				D ------5/12---------
				A -------------------
				E -------------------
				{eot}
				Verse 1
				""".trimIndent()
			)
		}

		val parseResultOneBar = TestUtils.parseSong(songFileOneBar)
		val songOneBar = parseResultOneBar.first
		val errorsOneBar = parseResultOneBar.second
		assertTrue(errorsOneBar.isEmpty())
		val tabLine = songOneBar.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TabLine>().firstOrNull()
		assertTrue(tabLine != null)

		val songFileTwoBars = java.io.File.createTempFile("test_song_tab_2bar", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Two Bar Tab Test Song}
				{bpm: 120}{bpb: 4}{bpl: 2}
				{sot}
				e ------5h8p5--------
				B -----------12b14---
				G -------------------
				D ------5/12---------
				A -------------------
				E -------------------
				{eot}
				Verse 1
				""".trimIndent()
			)
		}

		val parseResultTwoBars = TestUtils.parseSong(songFileTwoBars)
		val songTwoBars = parseResultTwoBars.first
		val tabLineTwoBars = songTwoBars.lines.filterIsInstance<com.stevenfrew.beatprompter.song.line.TabLine>().firstOrNull()
		assertTrue(tabLineTwoBars != null)

		assertEquals(tabLineTwoBars.lineDuration / 2, tabLine.lineDuration)
	}

	@Test
	fun testTabTimingOnStartTagValid() {
		val songFile = java.io.File.createTempFile("test_song_tab_timing_valid", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Tab Timing Valid Test Song}
				,,,{sot:animated}
				e ------5h8p5--------
				B -----------12b14---
				G -------------------
				D ------5/12---------
				A -------------------
				E -------------------
				{eot}
				Verse 1
				""".trimIndent()
			)
		}

		val parseResult = TestUtils.parseSong(songFile)
		val errors = parseResult.second
		assertTrue(errors.isEmpty())
	}

	@Test
	fun testTabTimingOnEndTagInvalid() {
		val songFileCommaEnd = java.io.File.createTempFile("test_song_tab_timing_err1", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Tab Timing Error Test Song}
				{sot:animated}
				e ------5h8p5--------
				B -----------12b14---
				,{eot}
				Verse 1
				""".trimIndent()
			)
		}

		val parseResult1 = TestUtils.parseSong(songFileCommaEnd)
		assertTrue(parseResult1.second.isNotEmpty())

		val songFileTagEnd = java.io.File.createTempFile("test_song_tab_timing_err2", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Tab Timing Error Test Song 2}
				{sot:animated}
				e ------5h8p5--------
				B -----------12b14---
				{eot}{bpm:120}
				Verse 1
				""".trimIndent()
			)
		}

		val parseResult2 = TestUtils.parseSong(songFileTagEnd)
		assertTrue(parseResult2.second.isNotEmpty())
	}

	@Test
	fun testInvalidTabDelayValues() {
		val songFileTooLow = java.io.File.createTempFile("test_song_tab_low", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Tab Low Test Song}
				{sot:animated, 10}
				e ------5h8p5--------
				{eot}
				Verse 1
				""".trimIndent()
			)
		}
		val parseResultLow = TestUtils.parseSong(songFileTooLow)
		assertTrue(parseResultLow.second.isNotEmpty())

		val songFileTooHigh = java.io.File.createTempFile("test_song_tab_high", ".txt").apply {
			deleteOnExit()
			writeText(
				"""
				{title: Tab High Test Song}
				{sot:animated, 10000}
				e ------5h8p5--------
				{eot}
				Verse 1
				""".trimIndent()
			)
		}
		val parseResultHigh = TestUtils.parseSong(songFileTooHigh)
		assertTrue(parseResultHigh.second.isNotEmpty())
	}
}
