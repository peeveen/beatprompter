package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.Cache
import com.stevenfrew.beatprompter.cache.CachedCloudCollection
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.FragmentFile
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import java.io.File
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestUnconditionalTags {
	init {
		TestUtils.init()
	}

	private fun parseErrors(
		songText: String,
		variation: String? = null,
		connectedMidiDevices: Set<String> = emptySet()
	): List<ContentParsingError> {
		val tempFile = File.createTempFile("test_unconditional", ".txt").apply {
			deleteOnExit()
			writeText(songText.trimIndent())
		}
		return TestUtils.parseSong(
			tempFile,
			variation = variation,
			connectedMidiDevices = connectedMidiDevices
		).second
	}

	@Test
	fun testUnconditionalTagsErrorInVariationSection() {
		val songText = """
			{title: Base Title}
			{variations: Full, Acoustic}
			{varstart: Acoustic}
			{artist: Some Artist}
			{year: 1999}
			{rating: 5}
			{icon: 🎸}
			{tag: Rock}
			{filter_only}
			{midi_song_select_trigger: 1}
			{midi_program_change_trigger: 1}
			{varend}
			Verse 1
		"""

		val errors = parseErrors(songText, variation = "Full")
		val conditionalErrors = errors.filter { it.message.contains("${R.string.tag_not_allowed_in_conditional_section}") }
		assertEquals(8, conditionalErrors.size, "Unexpected errors: $errors")
	}

	@Test
	fun testUnconditionalTagsErrorInVariationExclusionSection() {
		val songText = """
			{title: Base Title}
			{variations: Full, Acoustic}
			{varxstart: Acoustic}
			{artist: Conditional Artist}
			{varxend}
			Verse 1
		"""

		val errors = parseErrors(songText, variation = "Acoustic")
		val conditionalErrors = errors.filter { it.message.contains("${R.string.tag_not_allowed_in_conditional_section}") }
		assertEquals(1, conditionalErrors.size, "Unexpected errors: $errors")
	}

	@Test
	fun testUnconditionalTagsErrorInMidiDeviceSections() {
		val songText = """
			{title: MIDI Conditional Test}
			{with_midi_device: Helix}
			{artist: Conditional Artist}
			{variations: Full, Acoustic}
			{end_with_midi_device}
			{without_midi_device: Helix}
			{year: 2020}
			{rating: 4}
			{end_without_midi_device}
			Verse 1
		"""

		val errors = parseErrors(songText, connectedMidiDevices = emptySet()).distinct()
		val conditionalErrors = errors.filter { it.message.contains("${R.string.tag_not_allowed_in_conditional_section}") }
		assertEquals(4, conditionalErrors.size, "Unexpected errors: $errors")
	}

	@Test
	fun testConditionalTagsAllowedInConditionalSections() {
		val songText = """
			{title: Conditional Allowed Test}
			{variations: Band, Solo}
			{varstart: Band}
			{key: G}
			{capo: 2}
			{transpose: 2}
			{time: 3:00}
			{bpm: 120}
			{varend}
			{with_midi_device: Helix}
			{mute}
			{end_with_midi_device}
			[G]Verse 1
		"""

		val errors = parseErrors(songText, variation = "Band", connectedMidiDevices = setOf("Helix"))
		assertTrue(errors.isEmpty(), "Expected no errors, got: $errors")
	}

	@Test
	fun testUnconditionalTagInFragmentReportsFragmentSourceFile() {
		val previousCollection = Cache.cachedCloudItems
		try {
			val fragFile = File.createTempFile("test_uncond_frag", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{fragment: BadFrag}
					{with_midi_device: Helix}
					{year: 2001}
					{end_with_midi_device}
					""".trimIndent()
				)
			}
			val frag = FragmentFile(
				CachedFile(fragFile, "frag_uncond", fragFile.name, Date(), "hash", emptyList()),
				"BadFrag",
				emptyList()
			)
			Cache.cachedCloudItems = CachedCloudCollection().apply { add(frag) }

			val songFile = File.createTempFile("test_uncond_song", ".txt").apply {
				deleteOnExit()
				writeText(
					"""
					{title: Fragment Unconditional Test}
					{include: BadFrag}
					Verse 1
					""".trimIndent()
				)
			}
			val parsedSong = SongInfoParser(
				CachedFile(songFile, "song_uncond", songFile.name, Date(), "hash", emptyList())
			).parse()

			val err = parsedSong.errors.single()
			assertEquals("BadFrag", err.sourceFile)
			assertEquals(3, err.lineNumber)
			assertTrue(err.message.contains("${R.string.tag_not_allowed_in_conditional_section}"))
		} finally {
			Cache.cachedCloudItems = previousCollection
		}
	}
}
