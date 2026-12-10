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
		assertEquals(5, tab.minFret)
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
