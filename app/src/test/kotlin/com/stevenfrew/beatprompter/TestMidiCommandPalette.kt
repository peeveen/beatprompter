package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.MidiCommandPaletteFile
import com.stevenfrew.beatprompter.cache.parse.InvalidBeatPrompterFileException
import com.stevenfrew.beatprompter.cache.parse.MidiAliasFileParser
import com.stevenfrew.beatprompter.cache.parse.MidiCommandPaletteFileParser
import com.stevenfrew.beatprompter.midi.alias.AliasSet
import com.stevenfrew.beatprompter.midi.palette.MidiCommandPalette
import com.stevenfrew.beatprompter.ui.MidiCommandPaletteLayout
import java.io.File
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TestMidiCommandPalette {
	init {
		TestUtils.init()
	}

	private fun parsePalette(content: String): MidiCommandPaletteFile {
		val tempFile = File.createTempFile("test_palette", ".txt").apply {
			deleteOnExit()
			writeText(content.trimIndent())
		}
		val cachedFile = CachedFile(
			tempFile,
			tempFile.path,
			tempFile.name,
			Date(tempFile.lastModified()),
			"hash",
			emptyList()
		)
		return MidiCommandPaletteFileParser(cachedFile).parse()
	}

	private fun parseAliasSet(content: String): AliasSet {
		val tempFile = File.createTempFile("test_aliases", ".txt").apply {
			deleteOnExit()
			writeText(content.trimIndent())
		}
		val cachedFile = CachedFile(
			tempFile,
			tempFile.path,
			tempFile.name,
			Date(tempFile.lastModified()),
			"aliasHash",
			emptyList()
		)
		val file = MidiAliasFileParser(cachedFile).parse()
		assertTrue(file.errors.isEmpty(), "Expected no alias errors, got: ${file.errors.map { it.message }}")
		return file.aliasSet
	}

	@Test
	fun testBasicPaletteAndButtonParameterRules() {
		val parsed = parsePalette(
			"""
			{midi_command_palette:Lighting, 2}
			{button:lights_blackout}
			{button:lights_warm, Warm Wash}
			{button:lights_strobe, #9B59B6}
			{button:lights_chase, Chase Mode, #E67E22}
			{button:lights_reset, , #224466}
			{button:lights_named, Named Color, red}
			{button:lights_alpha, Alpha Color, #80112233}
			"""
		)
		assertTrue(parsed.errors.isEmpty(), "Expected no errors, got: ${parsed.errors.map { it.message }}")
		assertEquals(1, parsed.palettes.size)
		val palette = parsed.palettes[0]
		assertEquals("Lighting", palette.name)
		assertEquals(2, palette.order)
		assertEquals(7, palette.buttons.size)

		val b0 = palette.buttons[0]
		assertEquals("lights_blackout", b0.commandName)
		assertNull(b0.label)
		assertNull(b0.color)

		val b1 = palette.buttons[1]
		assertEquals("lights_warm", b1.commandName)
		assertEquals("Warm Wash", b1.label)
		assertNull(b1.color)

		val b2 = palette.buttons[2]
		assertEquals("lights_strobe", b2.commandName)
		assertNull(b2.label)
		assertEquals(0xFF9B59B6.toInt(), b2.color)

		val b3 = palette.buttons[3]
		assertEquals("lights_chase", b3.commandName)
		assertEquals("Chase Mode", b3.label)
		assertEquals(0xFFE67E22.toInt(), b3.color)

		val b4 = palette.buttons[4]
		assertEquals("lights_reset", b4.commandName)
		assertNull(b4.label)
		assertEquals(0xFF224466.toInt(), b4.color)

		val b5 = palette.buttons[5]
		assertEquals("lights_named", b5.commandName)
		assertEquals("Named Color", b5.label)
		assertEquals(0xFFFF0000.toInt(), b5.color)

		val b6 = palette.buttons[6]
		assertEquals("lights_alpha", b6.commandName)
		assertEquals("Alpha Color", b6.label)
		assertEquals(0x80112233.toInt(), b6.color)
	}

	@Test
	fun testMultiplePalettesInOneFile() {
		val parsed = parsePalette(
			"""
			{midi_command_palette:Lighting, 1}
			{button:lights_blackout, Blackout, #222222}
			{button:lights_warm, Warm}

			{midi_command_palette:Stage FX, 2}
			{button:fx_smoke, Smoke, #336699}

			{midi_command_palette:EmptyBoard}
			"""
		)
		assertEquals(3, parsed.palettes.size)
		assertEquals("Lighting", parsed.palettes[0].name)
		assertEquals(1, parsed.palettes[0].order)
		assertEquals(2, parsed.palettes[0].buttons.size)

		assertEquals("Stage FX", parsed.palettes[1].name)
		assertEquals(2, parsed.palettes[1].order)
		assertEquals(1, parsed.palettes[1].buttons.size)

		assertEquals("EmptyBoard", parsed.palettes[2].name)
		assertNull(parsed.palettes[2].order)
		assertTrue(parsed.palettes[2].buttons.isEmpty())

		// Only the empty third palette should have a parse error
		assertEquals(1, parsed.errors.size)
		assertTrue(parsed.entries[0].getErrors(emptyList()).all { it.lineNumber <= 4 })
		assertEquals(0, parsed.errors.count { it.lineNumber in parsed.palettes[0].startLineNumber..parsed.palettes[0].endLineNumber })
		assertEquals(0, parsed.errors.count { it.lineNumber in parsed.palettes[1].startLineNumber..parsed.palettes[1].endLineNumber })
		assertEquals(1, parsed.errors.count { it.lineNumber in parsed.palettes[2].startLineNumber..parsed.palettes[2].endLineNumber })
	}

	@Test
	fun testNonUnderscoredSynonymsAndNegativeOrder() {
		val parsed = parsePalette(
			"""
			{midicommandpalette:Stage FX, -5}
			{button:fx_smoke, Smoke, #336699}
			"""
		)
		assertTrue(parsed.errors.isEmpty(), "Expected no errors, got: ${parsed.errors.map { it.message }}")
		val palette = parsed.palettes.single()
		assertEquals("Stage FX", palette.name)
		assertEquals(-5, palette.order)
		assertEquals(1, palette.buttons.size)
		assertEquals("fx_smoke", palette.buttons[0].commandName)
		assertEquals("Smoke", palette.buttons[0].label)
		assertEquals(0xFF336699.toInt(), palette.buttons[0].color)
	}

	@Test
	fun testMissingHeaderThrowsInvalidBeatPrompterFileException() {
		assertFailsWith<InvalidBeatPrompterFileException> {
			parsePalette("{button:lights_blackout}")
		}
	}

	@Test
	fun testHeaderValidationErrors() {
		val buttonBeforePalette = parsePalette(
			"""
			{button:orphan}
			{midi_command_palette:First}
			{button:cmd1}
			"""
		)
		assertEquals(1, buttonBeforePalette.errors.size)
		assertEquals(1, buttonBeforePalette.errors[0].lineNumber)
		assertEquals(1, buttonBeforePalette.palettes.size)
		assertEquals(1, buttonBeforePalette.palettes[0].buttons.size)

		assertFailsWith<InvalidBeatPrompterFileException> {
			parsePalette(
				"""
				{midi_command_palette:TooMany, 1, extra}
				{button:cmd1}
				"""
			)
		}

		assertFailsWith<InvalidBeatPrompterFileException> {
			parsePalette(
				"""
				{midi_command_palette:BadOrder, abc}
				{button:cmd1}
				"""
			)
		}
	}

	@Test
	fun testButtonValidationErrors() {
		val noButtons = parsePalette("{midi_command_palette:Empty}")
		assertEquals(1, noButtons.errors.size)

		val badColour = parsePalette(
			"""
			{midi_command_palette:BadColor}
			{button:cmd1, #ZZZZZZ}
			{button:cmd2, Label, notacolor}
			{button:, Label, #112233}
			{button:cmd3, Label, #112233, extra}
			"""
		)
		assertEquals(5, badColour.errors.size)
		assertTrue(badColour.palettes.single().buttons.isEmpty())

		val seventeenButtons = buildString {
			appendLine("{midi_command_palette:MaxTest}")
			for (i in 1..17)
				appendLine("{button:cmd$i}")
		}
		val tooMany = parsePalette(seventeenButtons)
		assertEquals(MidiCommandPalette.MAX_BUTTONS, tooMany.palettes.single().buttons.size)
		assertEquals(1, tooMany.errors.size)
	}

	@Test
	fun testPaletteOrdering() {
		val pUnorderedZ = MidiCommandPalette("Zebra", null, emptyList())
		val pUnorderedA = MidiCommandPalette("alpha", null, emptyList())
		val pOrder2 = MidiCommandPalette("Second", 2, emptyList())
		val pOrder1B = MidiCommandPalette("Beta", 1, emptyList())
		val pOrder1A = MidiCommandPalette("Alpha", 1, emptyList())
		val pOrderNeg = MidiCommandPalette("Negative", -1, emptyList())

		val sorted = listOf(pUnorderedZ, pOrder2, pUnorderedA, pOrder1B, pOrderNeg, pOrder1A).sorted()
		assertEquals(
			listOf("Negative", "Alpha", "Beta", "Second", "alpha", "Zebra"),
			sorted.map { it.name }
		)
	}

	@Test
	fun testAliasResolutionAndDynamicErrors() {
		val aliasSet = parseAliasSet(
			"""
			{midi_aliases:ShowAliases, true}
			{midi_channel:1}

			{midi_alias:lights_blackout, Blackout}
			{midi_send:0xC_, 1}

			{midi_alias:lights_wash}
			{midi_send:0xC_, 2}

			{midi_alias:pc_param}
			{midi_send:0xC_, ?1}
			"""
		)
		val secondaryAliasSet = parseAliasSet(
			"""
			{midi_aliases:ExtraAliases, true}
			{midi_channel:2}

			{midi_alias:fx_strobe, Strobe}
			{midi_send:0xC_, 5}
			"""
		)
		val aliasSets = listOf(aliasSet, secondaryAliasSet)
		val paletteFile = parsePalette(
			"""
			{midi_command_palette:CleanBoard}
			{button:lights_blackout}
			{button:Blackout}
			{button:LIGHTS_WASH}
			{button:fx_strobe}

			{midi_command_palette:BrokenBoard}
			{button:pc_param}
			{button:does_not_exist}
			"""
		)

		assertTrue(paletteFile.errors.isEmpty())
		assertEquals(2, paletteFile.entries.size)

		val byAliasName = MidiCommandPaletteFile.resolveAlias("lights_blackout", aliasSets)
		assertNotNull(byAliasName)
		assertEquals("lights_blackout", byAliasName.name)
		assertEquals("Blackout", byAliasName.commandName)

		val byDisplayName = MidiCommandPaletteFile.resolveAlias("Blackout", aliasSets)
		assertNotNull(byDisplayName)
		assertEquals("lights_blackout", byDisplayName.name)

		val caseInsensitive = MidiCommandPaletteFile.resolveAlias("LIGHTS_WASH", aliasSets)
		assertNotNull(caseInsensitive)
		assertEquals("lights_wash", caseInsensitive.name)

		val fromSecondSet = MidiCommandPaletteFile.resolveAlias("fx_strobe", aliasSets)
		assertNotNull(fromSecondSet)
		assertEquals("Strobe", fromSecondSet.commandName)

		assertNull(MidiCommandPaletteFile.resolveAlias("pc_param", aliasSets))
		assertNull(MidiCommandPaletteFile.resolveAlias("does_not_exist", aliasSets))

		// Clean board has 0 errors; broken board has the 2 resolution errors
		assertTrue(paletteFile.entries[0].getErrors(aliasSets).isEmpty())
		val brokenErrors = paletteFile.entries[1].getErrors(aliasSets)
		assertEquals(2, brokenErrors.size)
		assertEquals(8, brokenErrors[0].lineNumber)
		assertEquals(9, brokenErrors[1].lineNumber)

		assertEquals(2, paletteFile.getAllErrors(aliasSets).size)
	}

	@Test
	fun testLayoutRowSizesForAllCounts() {
		assertTrue(MidiCommandPaletteLayout.computeRowSizes(0, false).isEmpty())
		assertTrue(MidiCommandPaletteLayout.computeRowSizes(0, true).isEmpty())

		for (count in 1..MidiCommandPalette.MAX_BUTTONS) {
			for (landscape in listOf(false, true)) {
				val rows = MidiCommandPaletteLayout.computeRowSizes(count, landscape)
				assertEquals(count, rows.sum(), "Row sum mismatch for count=$count landscape=$landscape")
				assertTrue(rows.all { it > 0 }, "Empty row for count=$count landscape=$landscape")
				assertTrue(
					rows.max() - rows.min() <= 1,
					"Unbalanced rows $rows for count=$count landscape=$landscape"
				)
			}
		}

		// Spot check key layouts
		assertEquals(listOf(2, 2), MidiCommandPaletteLayout.computeRowSizes(4, false))
		assertEquals(listOf(2, 2), MidiCommandPaletteLayout.computeRowSizes(4, true))
		assertEquals(listOf(2, 2, 2), MidiCommandPaletteLayout.computeRowSizes(6, false))
		assertEquals(listOf(3, 3), MidiCommandPaletteLayout.computeRowSizes(6, true))
		assertEquals(listOf(4, 4, 4, 4), MidiCommandPaletteLayout.computeRowSizes(16, false))
		assertEquals(listOf(4, 4, 4, 4), MidiCommandPaletteLayout.computeRowSizes(16, true))
	}
}
