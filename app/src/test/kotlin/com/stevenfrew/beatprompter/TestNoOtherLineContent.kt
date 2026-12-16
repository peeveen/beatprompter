package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.Cache
import com.stevenfrew.beatprompter.cache.CachedCloudCollection
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.parse.FragmentFileParser
import com.stevenfrew.beatprompter.cache.parse.InlineIncludeException
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import java.io.File
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestNoOtherLineContent {
	init {
		TestUtils.init()
	}

	private fun tempSongFile(prefix: String, content: String): File =
		File.createTempFile(prefix, ".txt").apply {
			deleteOnExit()
			writeText(content.trimIndent())
		}

	@Test
	fun testConditionalSectionTagsRequireOwnLine() {
		val file = tempSongFile(
			"test_cond_own_line",
			"""
			{title: Conditional Own Line}
			{variations: Band, Solo}
			{varstart: Band}{bpm: 120}{varend}
			{varxstart: Solo}Hello{varxend}
			{with_midi_device: Helix}Midi line{end_with_midi_device}
			{without_midi_device: Helix}{capo: 2}{end_without_midi_device}
			{userstart: Steve}User line{userend}
			{userxstart: Steve}{key: G}{userxend}
			Normal line
			"""
		)

		val info = SongInfoParser(CachedFile(file, "c1", file.name, Date(), "ch1", emptyList())).parse()
		val ownLineErrors = info.errors.filter {
			it.message.contains("${R.string.tag_must_be_on_own_line}")
		}
		assertEquals(12, ownLineErrors.size, "Expected 12 own-line errors, got: ${info.errors}")

		// Also caught by SongInfoParser even when sharing a line with an ignored tag like {comment}
		val ignoredTagFile = tempSongFile(
			"test_cond_ignored_tag",
			"""
			{title: Ignored Tag Share}
			{userstart: Steve}{c: hello}
			{userend}
			Normal line
			"""
		)
		val ignoredInfo = SongInfoParser(CachedFile(ignoredTagFile, "nl1", ignoredTagFile.name, Date(), "h1", emptyList())).parse()
		assertTrue(
			ignoredInfo.errors.any { it.message.contains("${R.string.tag_must_be_on_own_line}") },
			"Expected own-line error in SongInfoParser for ignored tag on same line, got: ${ignoredInfo.errors}"
		)
	}

	@Test
	fun testVariationsTagRequiresOwnLine() {
		val file = tempSongFile(
			"test_variations_own_line",
			"""
			{title: Variations Own Line}
			{variations: Band, Solo}{bpm: 120}
			Normal line
			"""
		)

		val [_, errors] = TestUtils.parseSong(file, variation = "Band")
		assertTrue(
			errors.any { it.message.contains("${R.string.tag_must_be_on_own_line}") },
			"Expected own-line error for {variations}, got: $errors"
		)
	}

	@Test
	fun testInlineIncludeRejectedByParserAndCachedFile() {
		val fragFile = tempSongFile(
			"test_frag_inline",
			"""
			{fragment: SimpleFrag}
			Included line
			"""
		)
		val fragment = FragmentFileParser(
			CachedFile(fragFile, "f1", fragFile.name, Date(), "fh1", emptyList())
		).parse()
		Cache.cachedCloudItems = CachedCloudCollection().apply { add(fragment) }

		val file = tempSongFile(
			"test_inline_include",
			"""
			{title: Inline Include}
			Hello {include: SimpleFrag}
			Normal line
			"""
		)

		val [_, errors] = TestUtils.parseSong(file)
		assertTrue(
			errors.any { it.message.contains("${R.string.tag_must_be_on_own_line}") },
			"Expected own-line error for inline {include}, got: $errors"
		)

		val cachedFile = CachedFile(file, "s1", file.name, Date(), "sh1", emptyList())
		cachedFile.getSourceLines()
		assertTrue(
			cachedFile.includeErrors.any { it is InlineIncludeException },
			"Expected InlineIncludeException from CachedFile.getSourceLines(), got: ${cachedFile.includeErrors}"
		)
	}

	@Test
	fun testVisibleContentRestrictionOnImageAndStartOfTab() {
		val invalidFile = tempSongFile(
			"test_visible_content_err",
			"""
			{title: Visible Content Errors}
			{image: missing.png?}Some lyrics
			{image: missing.png?}[G]
			{sot}Some lyrics
			e|---0---|
			{eot}
			{sot}[C]
			e|---0---|
			{eot}
			{image: missing.png?}{sot}
			e|---0---|
			{eot}
			Normal line
			"""
		)

		val info = SongInfoParser(CachedFile(invalidFile, "v1", invalidFile.name, Date(), "vh1", emptyList())).parse()
		val visibleErrors = info.errors.filter {
			it.message.contains("${R.string.no_other_visible_content_on_line}")
		}
		assertEquals(6, visibleErrors.size, "Expected 6 visible-content errors, got: ${info.errors}")

		// Timing tags and comments ARE allowed on {image} and {sot} lines
		val validFile = tempSongFile(
			"test_visible_content_ok",
			"""
			{title: Visible Content Valid}
			,,{bpm: 120}{image: missing.png?}{c: intro}
			,{bars: 2}{sot}
			e|---0---|
			{eot}
			Normal line
			"""
		)
		val validInfo = SongInfoParser(CachedFile(validFile, "v2", validFile.name, Date(), "vh2", emptyList())).parse()
		assertTrue(validInfo.errors.isEmpty(), "Expected no errors, got: ${validInfo.errors}")
	}
}
