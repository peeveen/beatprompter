package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.midi.MidiControlAction
import com.stevenfrew.beatprompter.midi.MidiControlMapping
import com.stevenfrew.beatprompter.midi.MidiControlMappings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TestMidiControlMapping {
	@Test
	fun parseAndSerializeRoundTrip() {
		val exact = MidiControlMapping(controller = 20, value = 127, channel = 0)
		assertEquals("0,20,127", exact.serialize())
		assertEquals(exact, MidiControlMapping.parse("0,20,127"))

		val anyChannelAndValue = MidiControlMapping(controller = 7, value = null, channel = null)
		assertEquals("*,7,*", anyChannelAndValue.serialize())
		assertEquals(anyChannelAndValue, MidiControlMapping.parse("*,7,*"))

		val anyValueOnly = MidiControlMapping(controller = 64, value = null, channel = 15)
		assertEquals("15,64,*", anyValueOnly.serialize())
		assertEquals(anyValueOnly, MidiControlMapping.parse("15,64,*"))
	}

	@Test
	fun parseRejectsInvalidAndBankSelectControllers() {
		assertNull(MidiControlMapping.parse(null))
		assertNull(MidiControlMapping.parse(""))
		assertNull(MidiControlMapping.parse("bad"))
		assertNull(MidiControlMapping.parse("*,0,127"))   // Bank Select MSB
		assertNull(MidiControlMapping.parse("*,32,0"))    // Bank Select LSB
		assertNull(MidiControlMapping.parse("16,20,127")) // Channel out of range (0..15)
		assertNull(MidiControlMapping.parse("0,128,127")) // CC out of range
		assertNull(MidiControlMapping.parse("0,20,128"))  // Value out of range
	}

	@Test
	fun matchesDiscreteAndContinuousMappings() {
		val exact = MidiControlMapping(controller = 20, value = 127, channel = 2)
		assertTrue(exact.matches(20, 127, 2))
		assertFalse(exact.matches(20, 0, 2))
		assertFalse(exact.matches(20, 127, 3))
		assertFalse(exact.matches(21, 127, 2))

		val anyValue = MidiControlMapping(controller = 20, value = null, channel = null)
		assertTrue(anyValue.matches(20, 0, 0))
		assertTrue(anyValue.matches(20, 127, 15))
		assertFalse(anyValue.matches(21, 127, 0))

		val continuous = MidiControlMapping(controller = 7, value = 64, channel = 0)
		assertTrue(continuous.matches(7, 0, 0, ignoreValue = true))
		assertTrue(continuous.matches(7, 127, 0, ignoreValue = true))
		assertFalse(continuous.matches(7, 127, 1, ignoreValue = true))
	}

	@Test
	fun convertsCcValueToVolumePercent() {
		assertEquals(0, MidiControlMapping.ccValueToVolumePercent(0))
		assertEquals(50, MidiControlMapping.ccValueToVolumePercent(64))
		assertEquals(100, MidiControlMapping.ccValueToVolumePercent(127))
	}

	@Test
	fun matchingActionsDispatchesAllConfiguredControls() {
		val mappings = MidiControlMappings(
			pageDown = MidiControlMapping(20, 127, 0),
			pageUp = MidiControlMapping(21, null, 0),
			lineDown = MidiControlMapping(22, 127, null),
			lineUp = MidiControlMapping(23, 127, null),
			left = MidiControlMapping(24, 127, null),
			right = MidiControlMapping(25, 127, null),
			volume = MidiControlMapping(7, null, 0),
			drumNextPattern = MidiControlMapping(30, 127, 0),
			drumPreviousPattern = MidiControlMapping(31, 127, 0),
			drumSelectPattern = MidiControlMapping(33, null, 0),
			drumFill = MidiControlMapping(34, 127, null),
			drumBreak = MidiControlMapping(35, 127, null),
			drumEnd = MidiControlMapping(36, 127, null)
		)

		assertEquals(listOf(MidiControlAction.PageDown), mappings.matchingActions(20, 127, 0))
		assertEquals(emptyList(), mappings.matchingActions(20, 0, 0))
		assertEquals(listOf(MidiControlAction.PageUp), mappings.matchingActions(21, 0, 0))
		assertEquals(listOf(MidiControlAction.LineDown), mappings.matchingActions(22, 127, 9))
		assertEquals(listOf(MidiControlAction.LineUp), mappings.matchingActions(23, 127, 3))
		assertEquals(listOf(MidiControlAction.Left), mappings.matchingActions(24, 127, 1))
		assertEquals(listOf(MidiControlAction.Right), mappings.matchingActions(25, 127, 1))
		assertEquals(listOf(MidiControlAction.Volume), mappings.matchingActions(7, 90, 0))
		assertEquals(emptyList(), mappings.matchingActions(7, 90, 1))
		assertEquals(listOf(MidiControlAction.DrumNextPattern), mappings.matchingActions(30, 127, 0))
		assertEquals(listOf(MidiControlAction.DrumPreviousPattern), mappings.matchingActions(31, 127, 0))
		assertEquals(listOf(MidiControlAction.DrumSelectPattern), mappings.matchingActions(33, 3, 0))
		assertEquals(emptyList(), mappings.matchingActions(33, 3, 1))
		assertEquals(listOf(MidiControlAction.DrumFill), mappings.matchingActions(34, 127, 4))
		assertEquals(listOf(MidiControlAction.DrumBreak), mappings.matchingActions(35, 127, 4))
		assertEquals(listOf(MidiControlAction.DrumEnd), mappings.matchingActions(36, 127, 4))
	}

	@Test
	fun formatsDisplayStringsCleanly() {
		assertEquals(
			"Ch 1 · CC 20 = 127",
			MidiControlMapping(20, 127, 0).formatDisplay("Any channel", "Any", includeValue = true)
		)
		assertEquals(
			"Any channel · CC 20 = Any",
			MidiControlMapping(20, null, null).formatDisplay("Any channel", "Any", includeValue = true)
		)
		assertEquals(
			"Ch 2 · CC 7",
			MidiControlMapping(7, null, 1).formatDisplay("Any channel", "Any", includeValue = false)
		)
	}
}
