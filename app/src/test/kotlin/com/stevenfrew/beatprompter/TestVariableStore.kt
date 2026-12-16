package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.parse.ConditionalVariableStore
import com.stevenfrew.beatprompter.cache.parse.OverwritingVariableStore
import com.stevenfrew.beatprompter.cache.parse.SongInfoParser
import com.stevenfrew.beatprompter.cache.parse.tag.song.StartOfUserInclusionTag
import com.stevenfrew.beatprompter.cache.parse.tag.song.WithMidiDeviceTag
import com.stevenfrew.beatprompter.mock.MockPreferences
import java.io.File
import java.util.Date
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TestVariableStore {
	init {
		TestUtils.init()
	}

	@Test
	fun testOverwritingVariableStoreAlwaysOverwritesCaseInsensitively() {
		val store = OverwritingVariableStore()
		val midiTag = WithMidiDeviceTag("with_midi_device", 1, 0, "ABC")
		assertNull(store.getVariableValues("x"))

		store.setVariableValue("Track", "a.mp3")
		store.setVariableValue("track", "b.mp3", listOf(midiTag), isConditionalBranch = true)
		assertEquals(listOf("b.mp3"), store.getVariableValues("TRACK"))
	}

	@Test
	fun testConditionalVariableStoreBranchingAndOverwriting() {
		val store = ConditionalVariableStore()
		val midiA = WithMidiDeviceTag("with_midi_device", 1, 0, "ABC")
		val midiB = WithMidiDeviceTag("with_midi_device", 5, 0, "XYZ")
		val userTag = StartOfUserInclusionTag("user", 2, 0, "Steve")

		// Unconditional default, overwritten by evaluated user section
		store.setVariableValue("x", "default")
		store.setVariableValue("x", "userVal", listOf(userTag))
		assertEquals(listOf("userVal"), store.getVariableValues("x"))

		// Overwrite within the same MIDI device block replaces only that block's value
		store.setVariableValue("x", "oldA", listOf(midiA))
		store.setVariableValue("x", "newA", listOf(midiA))
		store.setVariableValue("x", "valB", listOf(midiB))
		assertEquals(listOf("userVal", "newA", "valB"), store.getVariableValues("x"))

		// Conditional branch adds without clobbering existing branch value
		store.setVariableValue("x", "branchExtra", listOf(midiB), isConditionalBranch = true)
		assertEquals(listOf("userVal", "newA", "valB", "branchExtra"), store.getVariableValues("x"))

		// Subsequent unconditional assignment clears all previous branches
		store.setVariableValue("x", "final")
		assertEquals(listOf("final"), store.getVariableValues("x"))
	}

	@Test
	fun testSongInfoParserOverwritesWithinSameMidiBlockAndTracksAcrossBlocks() {
		val tempDir = createTempDirectory("var_store_song_test").toFile()
		val prevPrefs = BeatPrompter.preferences
		try {
			BeatPrompter.preferences = MockPreferences(userName = "Steve")
			val songFile = File(tempDir, "midi_vars.txt").apply {
				writeText(
					"""
					{title:MIDI Var Song}
					{artist:Tester}
					{variations:Main}
					{var:track,default.mp3}
					{userstart:Steve}
					{var:track,steve.mp3}
					{userend}
					{with_midi_device:ABC}
					{var:track,dead.mp3}
					{var:track,abc.mp3}
					{end_with_midi_device}
					{with_midi_device:XYZ}
					{var:track,xyz.mp3}
					{end_with_midi_device}
					{audio:[[track]]}
					Hello
					""".trimIndent()
				)
			}
			val cachedFile = CachedFile(songFile, "vs_1", songFile.name, Date(), "h1", emptyList())
			val parsed = SongInfoParser(cachedFile).parse()
			assertTrue(parsed.errors.isEmpty(), "Unexpected errors: ${parsed.errors}")
			assertEquals(
				listOf("steve.mp3", "abc.mp3", "xyz.mp3"),
				parsed.getAudioFiles("Main")
			)
		} finally {
			BeatPrompter.preferences = prevPrefs
			tempDir.deleteRecursively()
		}
	}
}
