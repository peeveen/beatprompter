package com.stevenfrew.beatprompter

import com.stevenfrew.beatprompter.cache.Cache
import com.stevenfrew.beatprompter.cache.CachedCloudCollection
import com.stevenfrew.beatprompter.cache.CachedFile
import com.stevenfrew.beatprompter.cache.MidiAliasFile
import com.stevenfrew.beatprompter.cache.parse.ContentParsingError
import com.stevenfrew.beatprompter.cache.parse.MidiAliasFileParser
import com.stevenfrew.beatprompter.cache.parse.tag.MalformedTagException
import com.stevenfrew.beatprompter.cache.parse.tag.song.MidiEventTag
import com.stevenfrew.beatprompter.song.Song
import java.io.File
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TestMidiAliasExpressions {
	init {
		TestUtils.init()
	}

	private val defaultAliasFile: MidiAliasFile by lazy {
		val assetsFile = File("src/main/assets/default_midi_aliases.txt")
		val cachedFile = CachedFile(assetsFile, "default_aliases", assetsFile.name, Date(), "default_hash", emptyList())
		MidiAliasFileParser(cachedFile).parse().also {
			assertTrue(it.errors.isEmpty(), "Unexpected errors in default_midi_aliases.txt: ${it.errors}")
		}
	}

	private fun createMidiAliasFile(id: String, content: String): MidiAliasFile {
		val tempFile = File.createTempFile("test_expr_alias_$id", ".txt").apply {
			deleteOnExit()
			writeText(content.trimIndent())
		}
		val cachedFile = CachedFile(tempFile, id, tempFile.name, Date(), "hash_$id", emptyList())
		return MidiAliasFileParser(cachedFile).parse()
	}

	private fun resolveAllBytes(
		aliasFiles: List<MidiAliasFile>,
		name: String,
		value: String = ""
	): List<List<Byte>> =
		MidiEventTag.parseMIDIEvent(name, value, 1, (aliasFiles + defaultAliasFile).map { it.aliasSet })
			.first
			.flatMap { it.messages }
			.map { it.bytes.toList() }

	private fun parseSongWithAliases(
		aliasFiles: List<MidiAliasFile>,
		songText: String
	): Pair<Song, List<ContentParsingError>> {
		val previousCollection = Cache.cachedCloudItems
		return try {
			Cache.cachedCloudItems = CachedCloudCollection().apply {
				add(defaultAliasFile)
				aliasFiles.forEach { add(it) }
			}
			val songFile = File.createTempFile("test_expr_song", ".txt").apply {
				deleteOnExit()
				writeText(songText.trimIndent())
			}
			TestUtils.parseSong(songFile)
		} finally {
			Cache.cachedCloudItems = previousCollection
		}
	}

	@Test
	fun testTempoMsbLsbExample() {
		val aliases = createMidiAliasFile(
			"tempo",
			"""
			{midi_aliases: Tempo}
			{midi_alias: set_tempo}
			# Set tempo MSB (0=50-177, 1=178-300)
			{midi_control_change:30,(?1 - 50) >> 7}
			# Set tempo value within defined MSB range
			{midi_control_change:31,(?1 - 50) & 7Fh}
			"""
		)
		assertTrue(aliases.errors.isEmpty(), "Unexpected alias errors: ${aliases.errors}")
		assertEquals(1, aliases.aliasSet.aliases.single().parameterCount)

		// 50 BPM -> offset 0 -> MSB=0, LSB=0
		assertEquals(
			listOf(listOf(0xB0.toByte(), 30, 0), listOf(0xB0.toByte(), 31, 0)),
			resolveAllBytes(listOf(aliases), "set_tempo", "50")
		)
		// 160 BPM -> offset 110 -> MSB=0, LSB=110
		assertEquals(
			listOf(listOf(0xB0.toByte(), 30, 0), listOf(0xB0.toByte(), 31, 110)),
			resolveAllBytes(listOf(aliases), "set_tempo", "160")
		)
		// 177 BPM -> offset 127 -> MSB=0, LSB=127
		assertEquals(
			listOf(listOf(0xB0.toByte(), 30, 0), listOf(0xB0.toByte(), 31, 127)),
			resolveAllBytes(listOf(aliases), "set_tempo", "177")
		)
		// 178 BPM -> offset 128 -> MSB=1, LSB=0
		assertEquals(
			listOf(listOf(0xB0.toByte(), 30, 1), listOf(0xB0.toByte(), 31, 0)),
			resolveAllBytes(listOf(aliases), "set_tempo", "178")
		)
		// 300 BPM -> offset 250 -> MSB=1, LSB=122
		assertEquals(
			listOf(listOf(0xB0.toByte(), 30, 1), listOf(0xB0.toByte(), 31, 122)),
			resolveAllBytes(listOf(aliases), "set_tempo", "300")
		)
		// Explicit channel #3 (0-based 2 -> 0xB2)
		assertEquals(
			listOf(listOf(0xB2.toByte(), 30, 1), listOf(0xB2.toByte(), 31, 122)),
			resolveAllBytes(listOf(aliases), "set_tempo", "300, #3")
		)
	}

	@Test
	fun testOperatorsAndPrecedence() {
		val aliases = createMidiAliasFile(
			"ops",
			"""
			{midi_aliases: Ops}
			{midi_alias: prec}
			{midi_send: 0xB0, 1 + 2 * ?1, (1 + 2) * ?1}
			{midi_alias: divmod}
			{midi_send: 0xB0, ?1 / 10, ?1 % 10}
			{midi_alias: bitwise}
			{midi_send: 0xB0, (?1 << 2) | (?2 & 0x03), (?1 ^ 0x0F) & 7Fh}
			{midi_alias: unary}
			{midi_send: 0xB0, -?1 + 100, (~?1) & 0x7F}
			{midi_alias: unary_plus}
			{midi_send: 0xB0, +?1, 0}
			{midi_alias: shift_and_prec}
			{midi_send: 0xB0, ?1 + 4 >> 1, ?1 >> 1 & 0x0F}
			"""
		)
		assertTrue(aliases.errors.isEmpty(), "Unexpected alias errors: ${aliases.errors}")

		assertEquals(
			listOf(listOf(0xB0.toByte(), 11, 15)),
			resolveAllBytes(listOf(aliases), "prec", "5")
		)
		assertEquals(
			listOf(listOf(0xB0.toByte(), 12, 3)),
			resolveAllBytes(listOf(aliases), "divmod", "123")
		)
		assertEquals(
			listOf(listOf(0xB0.toByte(), ((10 shl 2) or 3).toByte(), (10 xor 0x0F).toByte())),
			resolveAllBytes(listOf(aliases), "bitwise", "10, 7")
		)
		// -20 + 100 = 80; (~20) & 0x7F = 107
		assertEquals(
			listOf(listOf(0xB0.toByte(), 80, 107)),
			resolveAllBytes(listOf(aliases), "unary", "20")
		)
		// Negative argument passed into alias: -(-15) + 100 = 115; (~(-15)) & 0x7F = 14
		assertEquals(
			listOf(listOf(0xB0.toByte(), 115, 14)),
			resolveAllBytes(listOf(aliases), "unary", "-15")
		)
		assertEquals(
			listOf(listOf(0xB0.toByte(), 42, 0)),
			resolveAllBytes(listOf(aliases), "unary_plus", "42")
		)
		// ?1=10: (10+4)>>1 = 7, (10>>1)&0x0F = 5
		assertEquals(
			listOf(listOf(0xB0.toByte(), 7, 5)),
			resolveAllBytes(listOf(aliases), "shift_and_prec", "10")
		)
	}

	@Test
	fun testHexLiteralsAndWideArguments() {
		val aliases = createMidiAliasFile(
			"hex",
			"""
			{midi_aliases: Hex}
			{midi_alias: split14}
			{midi_control_change: 1, (?1 & 3FFFh) >> 7}
			{midi_control_change: 33, ?1 & 0x7F}
			{midi_alias: mask_ffh}
			{midi_send: 0xB0, 1, (?1 & FFh) >> 1}
			"""
		)
		assertTrue(aliases.errors.isEmpty(), "Unexpected alias errors: ${aliases.errors}")

		// 0x3FFF = 16383 -> MSB=127, LSB=127
		assertEquals(
			listOf(listOf(0xB0.toByte(), 1, 127), listOf(0xB0.toByte(), 33, 127)),
			resolveAllBytes(listOf(aliases), "split14", "0x3FFF")
		)
		// 1234h = 4660 -> 4660 >> 7 = 36, 4660 & 0x7F = 52
		assertEquals(
			listOf(listOf(0xB0.toByte(), 1, 36), listOf(0xB0.toByte(), 33, 52)),
			resolveAllBytes(listOf(aliases), "split14", "1234h")
		)
		// FFh hex literal starting with hex letter A-F
		assertEquals(
			listOf(listOf(0xB0.toByte(), 1, 100)),
			resolveAllBytes(listOf(aliases), "mask_ffh", "200")
		)
	}

	@Test
	fun testNestedWideAliasesAndOverloadByParameterCount() {
		val aliases = createMidiAliasFile(
			"nested",
			"""
			{midi_aliases: Nested}
			{midi_alias: set_tempo}
			{midi_control_change:30,(?1 - 50) >> 7}
			{midi_control_change:31,(?1 - 50) & 7Fh}

			{midi_alias: set_double_tempo}
			{set_tempo: ?1 * 2}

			{midi_alias: fast_tempo}
			{set_tempo: 200}

			{midi_alias: calc}
			{midi_send: 0xB0, 1, ?1 + 1}

			{midi_alias: calc}
			{midi_send: 0xB0, ?1 + 1, ?2 + 2}
			"""
		)
		assertTrue(aliases.errors.isEmpty(), "Unexpected alias errors: ${aliases.errors}")

		// Nested expression passing wide int (200) to set_tempo: (200-50)=150 -> MSB=1, LSB=22
		assertEquals(
			listOf(listOf(0xB0.toByte(), 30, 1), listOf(0xB0.toByte(), 31, 22)),
			resolveAllBytes(listOf(aliases), "set_double_tempo", "100")
		)
		// Parameterless alias passing wide literal (200) to set_tempo
		assertEquals(
			listOf(listOf(0xB0.toByte(), 30, 1), listOf(0xB0.toByte(), 31, 22)),
			resolveAllBytes(listOf(aliases), "fast_tempo")
		)
		// Overload resolution picks 1-arg vs 2-arg alias based on expression maxArgumentIndex
		assertEquals(
			listOf(listOf(0xB0.toByte(), 1, 11)),
			resolveAllBytes(listOf(aliases), "calc", "10")
		)
		assertEquals(
			listOf(listOf(0xB0.toByte(), 11, 22)),
			resolveAllBytes(listOf(aliases), "calc", "10, 20")
		)
	}

	@Test
	fun testStatusByteExpressionAndSysEx() {
		val aliases = createMidiAliasFile(
			"raw",
			"""
			{midi_aliases: Raw}
			{midi_alias: cc_on_channel}
			{midi_send: 0xB0 | (?1 - 1), ?2, ?3}
			{midi_alias: sysex_param}
			{midi_send: 0xF0, 0x7E, (?1 >> 7) & 7Fh, ?1 & 7Fh, 0xF7}
			"""
		)
		assertTrue(aliases.errors.isEmpty(), "Unexpected alias errors: ${aliases.errors}")

		// Channel 4 (1-based) -> 0xB3
		assertEquals(
			listOf(listOf(0xB3.toByte(), 10, 64)),
			resolveAllBytes(listOf(aliases), "cc_on_channel", "4, 10, 64")
		)
		// SysEx with literal 0xF7 EOX and 14-bit parameter 300 (MSB=2, LSB=44)
		assertEquals(
			listOf(listOf(0xF0.toByte(), 0x7E, 2, 44, 0xF7.toByte())),
			resolveAllBytes(listOf(aliases), "sysex_param", "300")
		)
	}

	@Test
	fun testOutOfRangeValuesReportErrors() {
		val aliases = createMidiAliasFile(
			"range",
			"""
			{midi_aliases: Range}
			{midi_alias: set_tempo}
			{midi_control_change:30,(?1 - 50) >> 7}
			{midi_control_change:31,(?1 - 50) & 7Fh}
			{midi_alias: status_expr}
			{midi_send: ?1 + 10, 1}
			"""
		)
		assertTrue(aliases.errors.isEmpty(), "Unexpected alias errors: ${aliases.errors}")

		// 40 BPM -> (40 - 50) >> 7 = -1 (out of 0..127)
		assertFailsWith<MalformedTagException> {
			resolveAllBytes(listOf(aliases), "set_tempo", "40")
		}
		// 20000 BPM -> (20000 - 50) >> 7 = 155 (out of 0..127)
		assertFailsWith<MalformedTagException> {
			resolveAllBytes(listOf(aliases), "set_tempo", "20000")
		}
		// Direct CC with value 128 (out of 0..127)
		assertFailsWith<MalformedTagException> {
			resolveAllBytes(listOf(aliases), "midi_control_change", "30, 128")
		}
		// Status byte expression > 255
		assertFailsWith<MalformedTagException> {
			resolveAllBytes(listOf(aliases), "status_expr", "250")
		}
		// Direct midi_send with byte > 255
		assertFailsWith<MalformedTagException> {
			resolveAllBytes(listOf(aliases), "midi_send", "0xB0, 30, 300")
		}

		// Also verify song parser records an error (does not crash or silently truncate)
		val [_, errors] = parseSongWithAliases(
			listOf(aliases),
			"""
			{title: Out Of Range Song}
			{set_tempo:40}
			Line one
			"""
		)
		assertTrue(errors.isNotEmpty(), "Expected song parsing error for out-of-range tempo")
	}

	@Test
	fun testDivisionAndModuloByZeroReportErrors() {
		val aliases = createMidiAliasFile(
			"divzero",
			"""
			{midi_aliases: DivZero}
			{midi_alias: div_by}
			{midi_send: 0xB0, 1, 100 / ?1}
			{midi_alias: mod_by}
			{midi_send: 0xB0, 1, 100 % ?1}
			"""
		)
		assertTrue(aliases.errors.isEmpty(), "Unexpected alias errors: ${aliases.errors}")

		assertFailsWith<MalformedTagException> {
			resolveAllBytes(listOf(aliases), "div_by", "0")
		}
		assertFailsWith<MalformedTagException> {
			resolveAllBytes(listOf(aliases), "mod_by", "0")
		}
	}

	@Test
	fun testMalformedExpressionsReportAliasFileErrors() {
		val badExpressions = listOf(
			"(?1 + 1",
			"?1 + 1)",
			"?1 +",
			"* ?1",
			"?0 + 1",
			"?abc + 1",
			"?1a + 1",
			"?1 & 7F",
			"?1 & 0x",
			"?1 & 0xGG",
			"?1 < 2",
			"?1 > 2",
			"?1 2",
			"#?1"
		)
		for (expr in badExpressions) {
			val file = createMidiAliasFile(
				"bad",
				"""
				{midi_aliases: Bad}
				{midi_alias: broken}
				{midi_control_change: 30, $expr}
				"""
			)
			assertTrue(file.errors.isNotEmpty(), "Expected error for invalid expression: '$expr'")
		}
	}

	@Test
	fun testExpressionAliasCannotBeMidiCommandOrWithMidiStart() {
		val file = createMidiAliasFile(
			"cmd_err",
			"""
			{midi_aliases: CmdErr}
			{midi_alias: bad_cmd, Display Name}
			{with_midi_start}
			{midi_control_change: 30, (?1 - 50) >> 7}
			"""
		)
		assertEquals(2, file.errors.size, "Expected errors for command name and with_midi_start on parameterized expression alias, got: ${file.errors}")
	}

	@Test
	fun testExpressionWithVariablePlaceholderAndOffsetInSong() {
		val aliases = createMidiAliasFile(
			"song_var",
			"""
			{midi_aliases: SongVar}
			{midi_alias: set_tempo}
			{midi_control_change:30,(?1 - 50) >> 7}
			{midi_control_change:31,(?1 - 50) & 7Fh}
			"""
		)
		val [song, errors] = parseSongWithAliases(
			listOf(aliases),
			"""
			{title: Variable Tempo Test}
			{var: tempo, 180}
			{set_tempo: [[tempo]]}
			Line one
			"""
		)
		assertTrue(errors.isEmpty(), "Unexpected errors: $errors")
		// 180 - 50 = 130 -> MSB=1, LSB=2
		assertEquals(
			listOf(listOf(0xB0.toByte(), 30, 1), listOf(0xB0.toByte(), 31, 2)),
			song.initialMidiMessages.map { it.bytes.toList() }
		)
	}
}
