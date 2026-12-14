package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.Cache
import com.stevenfrew.beatprompter.cache.CachedCloudCollection
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.MidiAliasFile
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.MidiAliasFileParser
import com.stevenfrew.beatprompter.song.Song
import com.stevenfrew.beatprompter.song.event.LinkedEvent
import com.stevenfrew.beatprompter.song.event.MidiEvent
import java.io.File
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TestMidiAliasActivation {
	init {
		TestUtils.init()
	}

	private fun createMidiAliasFile(id: String, content: String): MidiAliasFile {
		val tempFile = File.createTempFile("test_midi_alias_$id", ".txt").apply {
			deleteOnExit()
			writeText(content.trimIndent())
		}
		val cachedFile = CachedFile(tempFile, id, tempFile.name, Date(), "hash_$id", emptyList())
		return MidiAliasFileParser(cachedFile).parse()
	}

	private fun parseWithAliasSets(
		aliasFiles: List<MidiAliasFile>,
		songText: String
	): Pair<Song, List<ContentParsingError>> {
		val previousCollection = Cache.cachedCloudItems
		return try {
			Cache.cachedCloudItems = CachedCloudCollection().apply {
				aliasFiles.forEach { add(it) }
			}
			val songFile = File.createTempFile("test_midi_activation_song", ".txt").apply {
				deleteOnExit()
				writeText(songText.trimIndent())
			}
			TestUtils.parseSong(songFile)
		} finally {
			Cache.cachedCloudItems = previousCollection
		}
	}

	private fun collectMidiEvents(song: Song): List<MidiEvent> {
		val result = mutableListOf<MidiEvent>()
		var node: LinkedEvent? = song.currentEvent
		while (node != null) {
			if (node.event is MidiEvent)
				result.add(node.event)
			node = node.nextEvent
		}
		return result
	}

	@Test
	fun testDeactivateDefaultActiveAliasSet() {
		val setA = createMidiAliasFile(
			"setA",
			"""
			{midi_aliases: SetA}
			{midi_alias: TriggerA}
			{midi_send: 0xB0, 1, 127}
			"""
		)
		val [song, errors] = parseWithAliasSets(
			listOf(setA),
			"""
			{title: Deactivate Default Set Test}
			{TriggerA}
			Line 1
			{TriggerA}
			Line 2
			{deactivate_midi_aliases: SetA}
			{TriggerA}
			Line 3
			"""
		)
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		assertEquals(1, song.initialMidiMessages.size)
		assertEquals(1, collectMidiEvents(song).size)
		assertFalse(song.activeMidiAliasSets.any { it.name == "SetA" })
	}

	@Test
	fun testActivateDeactivateAndReactivateAcrossLines() {
		val setB = createMidiAliasFile(
			"setB",
			"""
			{midi_aliases: SetB, false}
			{midi_alias: TriggerB}
			{midi_send: 0xB0, 2, 127}
			"""
		)
		val [song, errors] = parseWithAliasSets(
			listOf(setB),
			"""
			{title: Toggle Alias Set Test}
			{TriggerB}
			Line 1
			{activate_midi_aliases: SetB}
			{TriggerB}
			Line 2
			{deactivatemidialiases: SetB}
			{TriggerB}
			Line 3
			{activatemidialiases: SetB}
			{TriggerB}
			Line 4
			"""
		)
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		assertTrue(song.initialMidiMessages.isEmpty())
		assertEquals(2, collectMidiEvents(song).size)
		assertTrue(song.activeMidiAliasSets.any { it.name == "SetB" })
	}

	@Test
	fun testSameLineActivateAndDeactivateOrder() {
		val setB = createMidiAliasFile(
			"setB_same",
			"""
			{midi_aliases: SetB, false}
			{midi_alias: TriggerB}
			{midi_send: 0xB0, 3, 127}
			"""
		)
		val [song, errors] = parseWithAliasSets(
			listOf(setB),
			"""
			{title: Same Line Toggle Test}
			Line 1
			{activate_midi_aliases: SetB}{TriggerB}{deactivate_midi_aliases: SetB}Line 2
			{TriggerB}Line 3
			"""
		)
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		assertEquals(1, collectMidiEvents(song).size)
		assertFalse(song.activeMidiAliasSets.any { it.name == "SetB" })
	}

	@Test
	fun testDeactivateMultipleCommaSeparatedSets() {
		val setA = createMidiAliasFile(
			"setA_multi",
			"""
			{midi_aliases: SetA}
			{midi_alias: TriggerA}
			{midi_send: 0xB0, 10, 127}
			"""
		)
		val setC = createMidiAliasFile(
			"setC_multi",
			"""
			{midi_aliases: SetC}
			{midi_alias: TriggerC}
			{midi_send: 0xB0, 11, 127}
			"""
		)
		val [song, errors] = parseWithAliasSets(
			listOf(setA, setC),
			"""
			{title: Deactivate Multiple Sets Test}
			Line 1
			{TriggerA}{TriggerC}Line 2
			{deactivate_midi_aliases: SetA, SetC}
			{TriggerA}{TriggerC}Line 3
			"""
		)
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		assertEquals(2, collectMidiEvents(song).size)
		assertFalse(song.activeMidiAliasSets.any { it.name == "SetA" || it.name == "SetC" })
	}

	@Test
	fun testUnknownAliasSetReportsError() {
		val [_, errors] = parseWithAliasSets(
			emptyList(),
			"""
			{title: Unknown Deactivate Set Test}
			{deactivate_midi_aliases: DoesNotExist}
			Line 1
			"""
		)
		assertEquals(1, errors.size)
	}
}
